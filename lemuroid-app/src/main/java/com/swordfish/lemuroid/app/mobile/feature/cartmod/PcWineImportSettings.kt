package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.library.pc.PcWineCartridges
import com.swordfish.lemuroid.lib.library.pc.PcWineExecution
import com.swordfish.lemuroid.lib.library.pc.PcWineFolderBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal data class CreatedPcCartridge(
    val cartridgeId: String,
    val title: String,
    val executable: String,
    val fileCount: Int,
)

internal data class PcFolderExecutableChoice(
    val selectedExe: String?,
    val autoSelected: Boolean,
)

internal sealed interface PcOperationProgress {
    data object Idle : PcOperationProgress

    data class Scanning(
        val scannedFiles: Int,
        val discoveredExes: Int,
        val currentFolder: String,
    ) : PcOperationProgress

    data class Copying(
        val copiedFiles: Int,
        val totalFiles: Int,
        val copiedBytes: Long,
    ) : PcOperationProgress

    data object ImportingSingleExe : PcOperationProgress
}

internal data class PcFeedbackMessage(
    val text: String,
    val isError: Boolean,
)

/**
 * Pure helper for PC-FINAL folder-first PC game setup:
 * prefers verified 32-bit Windows (PE32) gameplay executables over setup/uninstall utilities
 * or incompatible architectures, while always allowing manual override.
 */
internal fun choosePreferredPcExecutable(
    folderTitle: String,
    exePaths: List<String>,
    exeCandidates: List<PcWineFolderTree.ExecutableCandidate> = emptyList(),
): PcFolderExecutableChoice {
    val compatiblePaths =
        if (exeCandidates.isNotEmpty()) {
            val supported = exeCandidates.filter { it.supportedForWine }.map { it.path }
            if (supported.isNotEmpty()) supported else exePaths
        } else {
            exePaths
        }
    if (compatiblePaths.isEmpty()) return PcFolderExecutableChoice(null, autoSelected = false)
    if (compatiblePaths.size == 1) return PcFolderExecutableChoice(compatiblePaths.first(), autoSelected = true)

    val utilityTokens = setOf("unins", "uninstall", "setup", "install", "config", "dxsetup", "vcredist", "readme")
    val gameplayCandidates =
        compatiblePaths.filter { path ->
            val base = path.substringAfterLast('/').substringBeforeLast('.').lowercase(Locale.ROOT)
            utilityTokens.none { token -> base.contains(token) }
        }
    if (gameplayCandidates.size == 1) {
        return PcFolderExecutableChoice(gameplayCandidates.first(), autoSelected = true)
    }
    val normalizedTitle = folderTitle.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
    val titleMatch =
        gameplayCandidates.singleOrNull { path ->
            val base =
                path.substringAfterLast('/').substringBeforeLast('.')
                    .lowercase(Locale.ROOT)
                    .replace(Regex("[^a-z0-9]"), "")
            base.isNotEmpty() && normalizedTitle.isNotEmpty() &&
                (base == normalizedTitle || normalizedTitle.contains(base) || base.contains(normalizedTitle))
        }
    if (titleMatch != null) {
        return PcFolderExecutableChoice(titleMatch, autoSelected = true)
    }
    return PcFolderExecutableChoice(null, autoSelected = false)
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kib = 1024.0
    val mib = kib * 1024.0
    val gib = mib * 1024.0
    return when {
        bytes >= gib -> String.format(Locale.US, "%.2f GB", bytes / gib)
        bytes >= mib -> String.format(Locale.US, "%.1f MB", bytes / mib)
        bytes >= kib -> String.format(Locale.US, "%.0f KB", bytes / kib)
        else -> "$bytes B"
    }
}

/**
 * Persist the SAF read grant away from the UI thread. Some document providers perform
 * synchronous binder work here; doing this on Main can freeze Compose before progress renders.
 */
internal suspend fun persistPcFolderReadPermission(
    tree: Uri,
    persist: (Uri, Int) -> Unit,
) {
    withContext(Dispatchers.IO) {
        runCatching {
            persist(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/**
 * PC-FINAL Folder-First PC Game Setup:
 * Add PC Game -> Select Game Folder -> Select Executable -> Confirm Cartridge -> Play.
 *
 * Secondary routes (Disc Image/ISO via DOSBox Pure, Standalone .exe) are clearly explained
 * with honest runtime readiness and non-blocking progress/cancellation.
 */
@Composable
internal fun PcWineImportSettings(
    enabled: Boolean,
    onImported: () -> Unit,
    selectedFolder: androidx.documentfile.provider.DocumentFile? = null,
    games: List<Game> = emptyList(),
    onPlayCartridge: ((Game) -> Unit)? = null,
    onOpenShelf: (() -> Unit)? = null,
    initialSelection: PcWineFolderTree.Selection? = null,
    nativeRuntimeBundled: Boolean = false,
    librarySyncInProgress: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Uri?>(null) }
    var operation by remember { mutableStateOf<PcOperationProgress>(PcOperationProgress.Idle) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var feedback by remember { mutableStateOf<PcFeedbackMessage?>(null) }
    var folder by remember(initialSelection) { mutableStateOf(initialSelection) }
    var folderExe by remember(initialSelection) {
        mutableStateOf(
            initialSelection?.let {
                choosePreferredPcExecutable(it.title, it.exePaths, it.exeCandidates).selectedExe
            },
        )
    }
    var exeAutoSelected by remember(initialSelection) {
        mutableStateOf(
            initialSelection?.let {
                choosePreferredPcExecutable(it.title, it.exePaths, it.exeCandidates).autoSelected
            } ?: false,
        )
    }
    var cartridgeTitle by remember(initialSelection) { mutableStateOf(initialSelection?.title.orEmpty()) }
    var created by remember { mutableStateOf<CreatedPcCartridge?>(null) }
    var duplicateWarning by remember { mutableStateOf(false) }
    var runtimeRevision by remember { mutableStateOf(0) }
    var cartridgeContracts by remember { mutableStateOf<Map<String, PcWineCartridges.CartridgeContract>>(emptyMap()) }

    val busy = operation != PcOperationProgress.Idle
    val storageWritable = remember(context) { context.filesDir.canWrite() }
    val runtimeStatus =
        remember(context, nativeRuntimeBundled, runtimeRevision) {
            PcWineRuntimeStatus.inspect(context, nativeRuntimeBundled)
        }
    val installedPcGames =
        remember(games) {
            games.filter { it.systemId == com.swordfish.lemuroid.lib.library.SystemID.DOS.dbname }
        }

    LaunchedEffect(installedPcGames, runtimeRevision) {
        cartridgeContracts =
            withContext(Dispatchers.IO) {
                val store = PcCartridgeStore(context.filesDir)
                buildMap {
                    for (game in installedPcGames) {
                        val uri = Uri.parse(game.fileUri)
                        if (uri.scheme == "file" && uri.path != null) {
                            val entry = runCatching { store.resolve(File(uri.path!!)) }.getOrNull()
                            if (entry != null) {
                                put(game.cartridgeId, PcWineCartridges.describe(entry, store.workspace(entry)))
                            }
                        }
                    }
                }
            }
    }

    LaunchedEffect(cartridgeTitle, folderExe) {
        val exe = folderExe
        val title = cartridgeTitle.trim()
        duplicateWarning =
            if (exe != null && title.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    PcWineFolderBundle.findDuplicate(context.filesDir, title, exe) != null
                }
            } else {
                false
            }
    }

    fun cancelActiveOperation() {
        activeJob?.cancel()
        activeJob = null
        operation = PcOperationProgress.Idle
        feedback =
            PcFeedbackMessage(
                "Operation cancelled. Existing cartridges and files are unchanged.",
                isError = false,
            )
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                selected = uri
                feedback =
                    PcFeedbackMessage(
                        "Standalone executable selected. Tap Create Single-File Cartridge.",
                        isError = false,
                    )
            } else {
                feedback = PcFeedbackMessage("Executable selection cancelled.", isError = false)
            }
        }

    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree == null) {
                feedback =
                    PcFeedbackMessage(
                        "Folder selection cancelled. Tap Select Game Folder when ready.",
                        isError = false,
                    )
                return@rememberLauncherForActivityResult
            }
            if (busy) return@rememberLauncherForActivityResult
            created = null
            feedback = null
            operation = PcOperationProgress.Scanning(0, 0, "Opening folder…")
            activeJob =
                scope.launch {
                    try {
                        // Some SAF providers block during the synchronous permission grant.
                        // Keep that binder call off Main so the scanning state can render immediately.
                        persistPcFolderReadPermission(tree) { uri, flags ->
                            context.contentResolver.takePersistableUriPermission(uri, flags)
                        }
                        val discovered =
                            withContext(Dispatchers.IO) {
                                PcWineFolderTree.scan(
                                    context = context,
                                    uri = tree,
                                    onProgress = { progress ->
                                        scope.launch(Dispatchers.Main) {
                                            if (operation is PcOperationProgress.Scanning) {
                                                operation =
                                                    PcOperationProgress.Scanning(
                                                        scannedFiles = progress.scannedFiles,
                                                        discoveredExes = progress.discoveredExes,
                                                        currentFolder = progress.currentFolder,
                                                    )
                                            }
                                        }
                                    },
                                    checkCancellation = { coroutineContext.ensureActive() },
                                )
                            }
                        val preferred =
                            choosePreferredPcExecutable(
                                discovered.title,
                                discovered.exePaths,
                                discovered.exeCandidates,
                            )
                        folder = discovered
                        folderExe = preferred.selectedExe
                        exeAutoSelected = preferred.autoSelected
                        cartridgeTitle = discovered.title
                        val compatibleCount = discovered.exeCandidates.count { it.supportedForWine }
                        feedback =
                            when {
                                compatibleCount == 0 ->
                                    PcFeedbackMessage(
                                        "Scanned ${discovered.files.size} files in ${discovered.title}, " +
                                            "but none of the ${discovered.exePaths.size} .exe files are " +
                                            "32-bit Windows (PE32) executables supported by Wine 10 ARM64.",
                                        isError = true,
                                    )
                                preferred.autoSelected && preferred.selectedExe != null ->
                                    PcFeedbackMessage(
                                        "Game folder scanned and ${preferred.selectedExe} selected. " +
                                            "Confirm the cartridge name to create your PC cartridge.",
                                        isError = false,
                                    )
                                else ->
                                    PcFeedbackMessage(
                                        "Game folder scanned (${discovered.files.size} files). " +
                                            "Choose the game executable below to continue.",
                                        isError = false,
                                    )
                            }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: PcWineFolderTree.ScanException) {
                        folder = null
                        folderExe = null
                        exeAutoSelected = false
                        cartridgeTitle = ""
                        feedback = PcFeedbackMessage(error.message, isError = true)
                    } catch (error: Exception) {
                        folder = null
                        folderExe = null
                        exeAutoSelected = false
                        cartridgeTitle = ""
                        val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                        feedback =
                            PcFeedbackMessage(
                                "Folder could not be scanned ($detail). Ensure the folder is readable in " +
                                    "Internal storage.",
                                isError = true,
                            )
                    } finally {
                        activeJob = null
                        operation = PcOperationProgress.Idle
                    }
                }
        }

    LaunchedEffect(selectedFolder) {
        if (selectedFolder != null) {
            created = null
            feedback = null
            operation = PcOperationProgress.Scanning(0, 0, selectedFolder.name ?: "Scanning folder…")
            try {
                val discovered =
                    withContext(Dispatchers.IO) {
                        PcWineFolderTree.scan(
                            context = context,
                            root = selectedFolder,
                            onProgress = { progress ->
                                scope.launch(Dispatchers.Main) {
                                    if (operation is PcOperationProgress.Scanning) {
                                        operation =
                                            PcOperationProgress.Scanning(
                                                scannedFiles = progress.scannedFiles,
                                                discoveredExes = progress.discoveredExes,
                                                currentFolder = progress.currentFolder,
                                            )
                                    }
                                }
                            },
                            checkCancellation = { coroutineContext.ensureActive() },
                        )
                    }
                val preferred =
                    choosePreferredPcExecutable(
                        discovered.title,
                        discovered.exePaths,
                        discovered.exeCandidates,
                    )
                folder = discovered
                folderExe = preferred.selectedExe
                exeAutoSelected = preferred.autoSelected
                cartridgeTitle = discovered.title
                feedback =
                    if (preferred.autoSelected && preferred.selectedExe != null) {
                        PcFeedbackMessage("Game folder ready with ${preferred.selectedExe} selected.", isError = false)
                    } else {
                        PcFeedbackMessage(
                            "Select the game executable below. All supporting files and folders will be copied.",
                            isError = false,
                        )
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PcWineFolderTree.ScanException) {
                folder = null
                folderExe = null
                exeAutoSelected = false
                cartridgeTitle = ""
                feedback = PcFeedbackMessage(error.message, isError = true)
            } catch (_: Exception) {
                folder = null
                folderExe = null
                exeAutoSelected = false
                cartridgeTitle = ""
                feedback =
                    PcFeedbackMessage(
                        "Folder cannot be read or contains unsupported file names.",
                        isError = true,
                    )
            } finally {
                operation = PcOperationProgress.Idle
            }
        }
    }

    fun importFolderGame() {
        val source = folder ?: return
        val executable = folderExe ?: return
        val finalTitle = cartridgeTitle.trim().ifBlank { source.title }
        if (busy) return
        feedback = null
        operation = PcOperationProgress.Copying(0, source.files.size, 0L)
        activeJob =
            scope.launch {
                try {
                    val entry =
                        withContext(Dispatchers.IO) {
                            check(!GameProcessLock.isHeldByAnotherProcess(context)) {
                                "Close the running game before importing a new PC cartridge."
                            }
                            PcWineFolderBundle.importFolder(
                                filesRoot = context.filesDir,
                                title = finalTitle,
                                files = source.files,
                                selectedExecutable = executable,
                                onProgress = { copiedFiles, totalFiles, copiedBytes ->
                                    scope.launch(Dispatchers.Main) {
                                        if (operation is PcOperationProgress.Copying) {
                                            operation =
                                                PcOperationProgress.Copying(
                                                    copiedFiles = copiedFiles,
                                                    totalFiles = totalFiles,
                                                    copiedBytes = copiedBytes,
                                                )
                                        }
                                    }
                                },
                                checkCancellation = { coroutineContext.ensureActive() },
                            )
                        }
                    LibraryIndexScheduler.scheduleLibrarySync(context)
                    created =
                        CreatedPcCartridge(
                            cartridgeId = entry.id.toString(),
                            title = entry.title,
                            executable = executable,
                            fileCount = source.files.size,
                        )
                    folder = null
                    folderExe = null
                    exeAutoSelected = false
                    cartridgeTitle = ""
                    runtimeRevision++
                    onImported()
                    feedback =
                        PcFeedbackMessage(
                            "PC cartridge created for ${entry.title}. Saves stay preserved in its isolated workspace.",
                            isError = false,
                        )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                    feedback =
                        PcFeedbackMessage(
                            "Could not create PC cartridge: $detail. Existing cartridges and files are unchanged.",
                            isError = true,
                        )
                } finally {
                    activeJob = null
                    operation = PcOperationProgress.Idle
                }
            }
    }

    fun importSingleExecutable(uri: Uri?) {
        if (busy) return
        feedback = null
        operation = PcOperationProgress.ImportingSingleExe
        activeJob =
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        check(!GameProcessLock.isHeldByAnotherProcess(context)) {
                            "Close the running game before importing a new PC cartridge."
                        }
                        val cancellation = { coroutineContext.ensureActive() }
                        if (uri == null) {
                            context.assets.open("cartdeck-wine/probe32.exe").use {
                                PcWineCartridges.importExecutable(
                                    context.filesDir,
                                    "PC runtime check",
                                    it,
                                    cancellation,
                                )
                            }
                        } else {
                            val name =
                                context.contentResolver.query(
                                    uri,
                                    arrayOf(OpenableColumns.DISPLAY_NAME),
                                    null,
                                    null,
                                    null,
                                )
                                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Windows game.exe"
                            val format =
                                checkNotNull(context.contentResolver.openInputStream(uri)).use {
                                    PcWineExecution.classifyExecutable(it)
                                }
                            require(format == PcWineExecution.ExecutableFormat.PE32) {
                                "Selected file is ${format.label}. Standalone Wine import supports 32-bit " +
                                    "Windows (PE32) executables."
                            }
                            checkNotNull(context.contentResolver.openInputStream(uri)).use {
                                PcWineCartridges.importExecutable(
                                    context.filesDir,
                                    name.substringBeforeLast('.'),
                                    it,
                                    cancellation,
                                )
                            }
                        }
                    }
                    LibraryIndexScheduler.scheduleLibrarySync(context)
                    selected = null
                    runtimeRevision++
                    onImported()
                    feedback =
                        PcFeedbackMessage(
                            if (uri == null) {
                                "PC runtime check cartridge created (Wine 10 ARM64). Open it from Shelf " +
                                    "or Installed PC Games."
                            } else {
                                "Single-executable PC cartridge created (Wine 10 ARM64). Open it from " +
                                    "Shelf after indexing."
                            },
                            isError = false,
                        )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                    feedback =
                        PcFeedbackMessage(
                            "Could not import executable: $detail. Existing cartridges and files are unchanged.",
                            isError = true,
                        )
                } finally {
                    activeJob = null
                    operation = PcOperationProgress.Idle
                }
            }
    }

    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 1. Installed PC Games (player-friendly titles, verified runtime badges, zero UUID filenames)
            if (installedPcGames.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "INSTALLED PC GAMES",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Installed PC Games (${installedPcGames.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        installedPcGames.take(12).forEach { pcGame ->
                            val contract = cartridgeContracts[pcGame.cartridgeId]
                            val subtitle =
                                when (contract?.runtimeType) {
                                    PcWineCartridges.RuntimeType.WINE_PE32_FOLDER -> {
                                        val exe = contract.executableEntryPoint ?: "Windows .exe"
                                        val count = contract.fileCount?.let { " · $it files" }.orEmpty()
                                        "Windows PC · Wine 10 ARM64 · $exe$count"
                                    }
                                    PcWineCartridges.RuntimeType.WINE_PE32_STANDALONE ->
                                        "Windows PC · Wine 10 ARM64 (Standalone .exe)"
                                    PcWineCartridges.RuntimeType.DOSBOX_PURE ->
                                        "DOS PC · DOSBox Pure"
                                    null ->
                                        if (runtimeStatus.runtimeAssetsPresent) {
                                            "PC Cartridge · Wine 10 ARM64 / DOSBox Pure"
                                        } else {
                                            "PC Cartridge · Saved in CARTVAULT workspace"
                                        }
                                }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            pcGame.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (onPlayCartridge != null) {
                                        Button(onClick = { onPlayCartridge(pcGame) }) {
                                            Text("Play")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Add a PC Game — Choice-First Folder Setup Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "ADD A PC GAME · RECOMMENDED",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Import an existing PC game folder",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        "Best for already-installed Windows games (such as Shandalar). Copies the complete game " +
                            "folder, supporting DLLs, and data into a persistent cartridge workspace so saves survive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "1. Select Game Folder → 2. Select Executable → 3. Confirm Cartridge → 4. Play",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    if (librarySyncInProgress) {
                        Text(
                            "Library scan is running in the background. You can still select a PC game folder now; " +
                                "your new cartridge will appear on the Shelf automatically once ready.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (!storageWritable) {
                        Text(
                            "Local app storage is not writable right now. Free space and reopen PC Games to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    // Step 1: Select Game Folder (decoupled from background ROM scans; always shows active progress)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && storageWritable,
                        onClick = { folderPicker.launch(null) },
                    ) {
                        Text(
                            when (operation) {
                                is PcOperationProgress.Scanning -> "Scanning Game Folder…"
                                is PcOperationProgress.Copying -> "Creating PC Cartridge…"
                                is PcOperationProgress.ImportingSingleExe -> "Importing Executable…"
                                PcOperationProgress.Idle ->
                                    if (folder == null) "Select Game Folder" else "Choose Different Game Folder"
                            },
                        )
                    }

                    // Live scan / copy progress card with Cancel action (never a silent greyed-out button!)
                    when (val op = operation) {
                        is PcOperationProgress.Scanning -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Scanning folder: ${op.currentFolder}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        "${op.scannedFiles} files scanned · ${op.discoveredExes} .exe found",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    TextButton(onClick = { cancelActiveOperation() }) {
                                        Text("Cancel Scan")
                                    }
                                }
                            }
                        }
                        is PcOperationProgress.Copying -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Copying game folder into persistent workspace…",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (op.totalFiles > 0) {
                                        LinearProgressIndicator(
                                            progress = { (op.copiedFiles.toFloat() / op.totalFiles).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    Text(
                                        "${op.copiedFiles} / ${op.totalFiles} files copied (${formatByteSize(
                                            op.copiedBytes,
                                        )})",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    TextButton(onClick = { cancelActiveOperation() }) {
                                        Text("Cancel Import")
                                    }
                                }
                            }
                        }
                        is PcOperationProgress.ImportingSingleExe -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Verifying executable & creating cartridge…",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                        PcOperationProgress.Idle -> Unit
                    }

                    // Prominent status/error callout right beneath the primary button (never buried below the fold)
                    feedback?.let { note ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color =
                                if (note.isError) {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                },
                            border =
                                BorderStroke(
                                    1.dp,
                                    if (note.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    },
                                ),
                        ) {
                            Text(
                                note.text,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color =
                                    if (note.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            )
                        }
                    }

                    // Step 2 & 3: Executable selection + Cartridge confirmation
                    folder?.let { game ->
                        val candidateByPath = game.exeCandidates.associateBy { it.path }
                        val selectedCandidate = folderExe?.let { candidateByPath[it] }
                        val selectedFormatSupported = selectedCandidate?.supportedForWine ?: (folderExe != null)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "Folder selected: ${game.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                val sizeSummary =
                                    if (game.totalBytes > 0L) " · ${formatByteSize(game.totalBytes)}" else ""
                                Text(
                                    "${game.files.size} files$sizeSummary · ${game.exePaths.size} executables found " +
                                        "(supporting DLLs, data, and subfolders are preserved).",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    if (exeAutoSelected && folderExe != null) {
                                        "Step 2 · Executable auto-selected (tap any file below to override):"
                                    } else {
                                        "Step 2 · Select the game executable:"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                for (exe in game.exePaths.take(24)) {
                                    val chosen = folderExe == exe
                                    val info = candidateByPath[exe]
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !busy,
                                        border =
                                            if (chosen) {
                                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                            } else {
                                                BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                                )
                                            },
                                        onClick = {
                                            folderExe = exe
                                            exeAutoSelected = false
                                        },
                                    ) {
                                        Text((if (chosen) "Selected: " else "Select: ") + exe)
                                    }
                                    if (info != null && !info.supportedForWine) {
                                        Text(
                                            "${info.path}: ${info.format.label} — not supported by ARM64 Wine PE32.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                if (game.exePaths.size > 24) {
                                    Text(
                                        "More than 24 executables found. Choose the specific game folder.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }

                                Text(
                                    "Step 3 · Confirm Cartridge Name",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                OutlinedTextField(
                                    value = cartridgeTitle,
                                    onValueChange = { cartridgeTitle = it.take(120) },
                                    label = { Text("Cartridge name") },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                if (duplicateWarning) {
                                    Text(
                                        "A PC cartridge with this name and executable already exists. " +
                                            "Rename it above to create a separate copy, or cancel to keep " +
                                            "existing saves.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                if (selectedCandidate != null && !selectedCandidate.supportedForWine) {
                                    Text(
                                        "Selected file is ${selectedCandidate.format.label}. Choose a 32-bit " +
                                            "Windows (PE32) game .exe, or use Disc/DOSBox Pure for DOS executables.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }

                                val readinessText =
                                    when {
                                        !storageWritable ->
                                            "Local cartridge storage is not writable. Free space and retry."
                                        runtimeStatus.state == PcWineRuntimeStatus.State.VERIFIED_READY ->
                                            "Storage ready · Wine runtime prepared; files are checked at launch."
                                        runtimeStatus.runtimeAssetsPresent ->
                                            "Storage ready · ARM64 Wine 10 runtime is bundled and prepares on " +
                                                "first launch."
                                        else ->
                                            "Storage ready · Game folder & executable will be saved now. " +
                                                "Install the CARTDECK PC Wine Owner-Test APK to launch " +
                                                "Windows .exe games."
                                    }
                                Text(
                                    readinessText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled =
                                        !busy && folderExe != null && selectedFormatSupported &&
                                            cartridgeTitle.isNotBlank() && storageWritable,
                                    onClick = { importFolderGame() },
                                ) {
                                    Text("Confirm & Create Cartridge")
                                }
                            }
                        }
                    }

                    // Step 4: Cartridge Created -> Play or Open on Shelf
                    created?.let { item ->
                        val matchedGame = games.firstOrNull { it.cartridgeId == item.cartridgeId }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "Cartridge ready: ${item.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    "Runtime: Windows PC (Wine 10 ARM64) · Executable: ${item.executable} · " +
                                        "${item.fileCount} files imported. In-game saves persist across cold reopen.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (matchedGame != null && onPlayCartridge != null) {
                                        Button(onClick = { onPlayCartridge(matchedGame) }) {
                                            Text("Play Now")
                                        }
                                    }
                                    if (onOpenShelf != null) {
                                        OutlinedButton(onClick = onOpenShelf) {
                                            Text("Open on Shelf")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Truthful Windows (Wine 10 ARM64) & DOS (DOSBox Pure) Runtime Status Card (PC-FINAL-01)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "RUNTIME & COMPATIBILITY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        runtimeStatus.headline,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        runtimeStatus.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (runtimeStatus.canRepair) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    val repaired =
                                        withContext(Dispatchers.IO) {
                                            PcWineRuntimeStatus.repairRuntimeCache(context)
                                        }
                                    runtimeRevision++
                                    feedback =
                                        if (repaired) {
                                            PcFeedbackMessage(
                                                "Wine runtime cache cleared for re-verification on next launch. " +
                                                    "Game folders, prefixes, and saves were not touched.",
                                                isError = false,
                                            )
                                        } else {
                                            PcFeedbackMessage(
                                                "Close any running game before repairing the Wine runtime cache.",
                                                isError = true,
                                            )
                                        }
                                }
                            },
                        ) {
                            Text("Repair Wine Runtime Cache")
                        }
                    }
                }
            }

            // 4. Secondary route: single standalone executable
            WorkshopPanel(
                title = "Standalone Executable (.exe)",
                subtitle = "For self-contained single-file 32-bit Windows tools/games without external data folders",
                initiallyExpanded = false,
            ) {
                Text(
                    "Only copies one standalone .exe file. Multi-file games with DLLs or data folders " +
                        "(such as Shandalar) will not work here — use Select Game Folder above instead.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && storageWritable,
                    onClick = { picker.launch(arrayOf("*/*")) },
                ) {
                    Text(if (selected == null) "Select Single .exe" else "Change Selected .exe")
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && selected != null && storageWritable,
                    onClick = { importSingleExecutable(selected) },
                ) {
                    Text("Create Single-File Cartridge")
                }
                if (runtimeStatus.runtimeAssetsPresent) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && storageWritable,
                        onClick = { importSingleExecutable(null) },
                    ) {
                        Text("Create Runtime Check Cartridge")
                    }
                }
            }
        }
    }
}
