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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.swordfish.lemuroid.lib.library.pc.PcWineCartridges
import com.swordfish.lemuroid.lib.library.pc.PcWineFolderBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

/**
 * Pure helper for Stage 3D.02 folder-first PC game setup:
 * auto-selects when unambiguous (single .exe, or a single non-utility .exe matching game intent),
 * while always allowing manual override.
 */
internal fun choosePreferredPcExecutable(
    folderTitle: String,
    exePaths: List<String>,
): PcFolderExecutableChoice {
    if (exePaths.isEmpty()) return PcFolderExecutableChoice(null, autoSelected = false)
    if (exePaths.size == 1) return PcFolderExecutableChoice(exePaths.first(), autoSelected = true)

    val utilityTokens = setOf("unins", "uninstall", "setup", "install", "config", "dxsetup", "vcredist", "readme")
    val gameplayCandidates =
        exePaths.filter { path ->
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

/**
 * Stage 3D.02 Folder-First PC Game Setup:
 * Add PC Game -> Select Game Folder -> Select Executable -> Confirm Cartridge -> Play.
 *
 * Secondary technical routes (single executable import, runtime verification) are kept clearly
 * separated and collapsed below so folder-first setup remains immediately understandable.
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
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var folder by remember(initialSelection) { mutableStateOf(initialSelection) }
    var folderExe by remember(initialSelection) {
        mutableStateOf(
            initialSelection?.let { choosePreferredPcExecutable(it.title, it.exePaths).selectedExe },
        )
    }
    var exeAutoSelected by remember(initialSelection) {
        mutableStateOf(
            initialSelection?.let { choosePreferredPcExecutable(it.title, it.exePaths).autoSelected } ?: false,
        )
    }
    var cartridgeTitle by remember(initialSelection) { mutableStateOf(initialSelection?.title.orEmpty()) }
    var created by remember { mutableStateOf<CreatedPcCartridge?>(null) }

    val storageWritable = remember(context) { context.filesDir.canWrite() }
    val runtimePresent = remember(context) { File(context.filesDir, "pc-wine-runtime/rootfs").isDirectory }
    val installedPcGames =
        remember(games) {
            games.filter { it.systemId == com.swordfish.lemuroid.lib.library.SystemID.DOS.dbname }
        }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) selected = uri
        }

    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null && !busy) {
                busy = true
                created = null
                scope.launch {
                    try {
                        // Persist read access when supported by the storage provider.
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                tree,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                        val discovered = withContext(Dispatchers.IO) { PcWineFolderTree.scan(context, tree) }
                        val preferred = choosePreferredPcExecutable(discovered.title, discovered.exePaths)
                        folder = discovered
                        folderExe = preferred.selectedExe
                        exeAutoSelected = preferred.autoSelected
                        cartridgeTitle = discovered.title
                        message =
                            if (preferred.autoSelected && preferred.selectedExe != null) {
                                "Game folder scanned and ${preferred.selectedExe} selected. " +
                                    "Confirm the cartridge name to create your PC cartridge."
                            } else {
                                "Game folder scanned. Choose the game executable below to continue."
                            }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        folder = null
                        folderExe = null
                        exeAutoSelected = false
                        cartridgeTitle = ""
                        message = "Folder cannot be read or contains no Windows .exe game files."
                    } finally {
                        busy = false
                    }
                }
            }
        }

    LaunchedEffect(selectedFolder) {
        if (selectedFolder != null) {
            busy = true
            created = null
            try {
                val discovered = withContext(Dispatchers.IO) { PcWineFolderTree.scan(context, selectedFolder) }
                val preferred = choosePreferredPcExecutable(discovered.title, discovered.exePaths)
                folder = discovered
                folderExe = preferred.selectedExe
                exeAutoSelected = preferred.autoSelected
                cartridgeTitle = discovered.title
                message =
                    if (preferred.autoSelected && preferred.selectedExe != null) {
                        "Game folder ready with ${preferred.selectedExe} selected."
                    } else {
                        "Select the game executable below. All supporting files and folders will be copied."
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                folder = null
                folderExe = null
                exeAutoSelected = false
                cartridgeTitle = ""
                message = "Folder cannot be read or contains unsupported file names."
            } finally {
                busy = false
            }
        }
    }

    fun importFolderGame() {
        val source = folder ?: return
        val executable = folderExe ?: return
        val finalTitle = cartridgeTitle.trim().ifBlank { source.title }
        if (busy) return
        busy = true
        scope.launch {
            try {
                val entry =
                    withContext(Dispatchers.IO) {
                        check(!GameProcessLock.isHeldByAnotherProcess(context))
                        PcWineFolderBundle.importFolder(
                            context.filesDir,
                            finalTitle,
                            source.files,
                            executable,
                        ) { coroutineContext.ensureActive() }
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
                onImported()
                message = "PC cartridge created for ${entry.title}. Saves stay preserved in its isolated workspace."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not create PC cartridge. Existing cartridges and files are unchanged."
            } finally {
                busy = false
            }
        }
    }

    fun importSingleExecutable(uri: Uri?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    check(!GameProcessLock.isHeldByAnotherProcess(context))
                    val cancellation = { coroutineContext.ensureActive() }
                    if (uri == null) {
                        context.assets.open("cartdeck-wine/probe32.exe").use {
                            PcWineCartridges.importExecutable(context.filesDir, "PC runtime check", it, cancellation)
                        }
                    } else {
                        val name =
                            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Windows game.exe"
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
                onImported()
                message = "Single-executable PC cartridge created. Open it from Shelf after indexing."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not import executable. Existing cartridges and files are unchanged."
            } finally {
                busy = false
            }
        }
    }

    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 1. Installed PC Games (player-friendly titles, zero UUID filenames)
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
                            val subtitle =
                                if (nativeRuntimeBundled) {
                                    "PC Cartridge · Ready on Wine / DOSBox"
                                } else {
                                    "PC Cartridge · Saved in CARTVAULT workspace"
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
                        "Best for already-installed Windows games (such as Shandalar). Copies the game folder, " +
                            "supporting DLLs, and data into a dedicated cartridge workspace so saves persist.",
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

                    // Step 1: Select Game Folder (decoupled from background ROM library scans)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && storageWritable,
                        onClick = { folderPicker.launch(null) },
                    ) {
                        Text(if (folder == null) "Select Game Folder" else "Choose Different Game Folder")
                    }

                    // Step 2 & 3: Executable selection + Cartridge confirmation
                    folder?.let { game ->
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
                                Text(
                                    "${game.files.size} files · ${game.exePaths.size} executables found " +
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
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = enabled && !busy,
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
                                    enabled = enabled && !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                val readinessText =
                                    when {
                                        !storageWritable ->
                                            "Local cartridge storage is not writable. Free space and retry."
                                        runtimePresent && nativeRuntimeBundled ->
                                            "Storage ready · ARM64 Wine 10 runtime verified and ready to launch."
                                        nativeRuntimeBundled ->
                                            "Storage ready · ARM64 Wine 10 runtime is bundled and unpacks on " +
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
                                        enabled && !busy && folderExe != null &&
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
                                    "Executable: ${item.executable} · ${item.fileCount} files imported. " +
                                        "In-game saves persist across cold reopen.",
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

                    if (message.isNotBlank()) {
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // 3. Truthful Windows & DOS Runtime Status Card (A4 + B6)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "RUNTIME & COMPATIBILITY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        when {
                            nativeRuntimeBundled && runtimePresent -> "Windows PC Runtime Ready (Wine 10 ARM64)"
                            nativeRuntimeBundled -> "Windows PC Runtime Bundled (Wine 10 ARM64)"
                            else -> "Windows PC Runtime Status"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        when {
                            nativeRuntimeBundled && runtimePresent ->
                                "ARM64 Wine 10 + WoW64 PE32 translator is installed and ready. " +
                                    "DOS games run via DOSBox."
                            nativeRuntimeBundled ->
                                "ARM64 Wine 10 + WoW64 is bundled in this APK and prepares " +
                                    "automatically on first launch."
                            else ->
                                "DOS games run directly via DOSBox in this build. Windows .exe games " +
                                    "(such as Shandalar) require the CARTDECK PC Wine Owner-Test APK " +
                                    "which bundles the 333 MB ARM64 Wine 10 runtime."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 4. Secondary route: single standalone executable
            WorkshopPanel(
                title = "Standalone Executable (.exe)",
                subtitle = "For single-file tools or self-contained executables without external data folders",
                initiallyExpanded = false,
            ) {
                Text(
                    "Only copies one standalone .exe file. For multi-file games (such as Shandalar), " +
                        "use Select Game Folder above instead.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled && !busy,
                    onClick = { picker.launch(arrayOf("*/*")) },
                ) {
                    Text(if (selected == null) "Select Single .exe" else "Change Selected .exe")
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled && !busy && selected != null,
                    onClick = { importSingleExecutable(selected) },
                ) {
                    Text("Create Single-File Cartridge")
                }
                if (nativeRuntimeBundled) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled && !busy,
                        onClick = { importSingleExecutable(null) },
                    ) {
                        Text("Create Runtime Check Cartridge")
                    }
                }
            }
        }
    }
}
