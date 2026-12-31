package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.PlayStationMemoryCard
import com.swordfish.lemuroid.lib.saves.safesave.Armsx2FileCards
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.saves.safesave.PlayFolderCards
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

internal enum class SafeSaveFileKind {
    ARCHIVE,
    RAW,
    NATIVE_STORAGE,
    PLAY,
}

internal data class SafeSaveFileSelection(val uri: Uri, val kind: SafeSaveFileKind, val name: String)

/** The action and the export confirmation must describe exactly the same bounded backup. */
internal const val SAFESAVE_BACKUP_COVERAGE =
    "Includes app-managed saves and states, recognized PS1 cards and standard ARMSX2 PS2 cards. " +
        "Other native storage and Unassigned Backups are excluded."

@Composable
internal fun SafeSaveScreen(
    games: List<Game>,
    binding: CartridgeSaveBinding,
    modifier: Modifier = Modifier,
    onBrowseSaveFiles: (() -> Unit)? = null,
    fileSelection: SafeSaveFileSelection? = null,
    onOpenBackupLibrary: (() -> Unit)? = null,
    onLaunchGame: ((Game, Boolean) -> Unit)? = null,
    preselectedGame: Game? = null,
    initialPickedSaveUri: Uri? = null,
) {
    val context = LocalContext.current
    val approveCommit = LocalSaveCommit.current
    if (!LegacySafeSaveAccess.permitted(context)) {
        CartdeckSafeSaveTheme {
            val palette = LocalSafeSavePalette.current
            androidx.compose.material3.Surface(
                modifier = modifier,
                color = palette.backdrop,
                contentColor = palette.creamInk,
            ) {
                SafeSaveBrandCard {
                    Text(
                        "SafeSave is locked. Return to the local Manager profile.",
                        color = palette.creamInk,
                    )
                }
            }
        }
        return
    }
    val scope = rememberCoroutineScope()
    val activeProfileLabel =
        remember(context) {
            val identity =
                com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(context)
            when (identity) {
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.ActiveIdentity.LegacyOwner ->
                    if (identity.displayName.equals("Owner", ignoreCase = true)) {
                        "Owner"
                    } else {
                        "${identity.displayName} (Owner)"
                    }
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.ActiveIdentity.SecondaryProfile ->
                    identity.displayName
            }
        }
    var inventory by remember { mutableStateOf<Map<String, List<CartridgeSaveBinding.BoundSaveGroup>>>(emptyMap()) }
    var message by remember { mutableStateOf<String?>(null) }
    var latestReceipt by remember { mutableStateOf<SaveImportReceipt?>(null) }
    var selected by remember { mutableStateOf<Game?>(null) }
    var assignment by remember { mutableStateOf<UnassignedBackup?>(null) }
    var importPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var unassigned by remember { mutableStateOf<List<File>>(emptyList()) }
    var unassignedNative by remember { mutableStateOf<List<File>>(emptyList()) }
    var showUnassigned by remember { mutableStateOf(false) }
    var showBackupCoverage by remember { mutableStateOf(false) }
    var keepUnassigned by remember { mutableStateOf<UnassignedBackup?>(null) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<ExportRequest?>(null) }
    var recordedLibraryOpen by remember { mutableStateOf(false) }
    var activeSelection by remember(fileSelection) { mutableStateOf(fileSelection) }
    var nativeStorageOpen by remember { mutableStateOf(fileSelection?.kind == SafeSaveFileKind.NATIVE_STORAGE) }
    var pickedInspection by remember { mutableStateOf<PickedSaveInspection?>(null) }
    var pickerSearch by remember { mutableStateOf("") }
    var pickerConsole by remember { mutableStateOf<String?>(null) }

    if (nativeStorageOpen) {
        NativeStorageImportScreen(
            games = games,
            binding = binding,
            modifier = modifier,
            initialDocument = activeSelection?.takeIf { it.kind == SafeSaveFileKind.NATIVE_STORAGE }?.uri,
            onBack = {
                nativeStorageOpen = false
                revision++
            },
        )
        return
    }

    if (recordedLibraryOpen) {
        SafeSaveRecordedLibrary(
            games = games,
            binding = binding,
            modifier = modifier,
            onBack = { recordedLibraryOpen = false },
        )
        return
    }

    LaunchedEffect(games, binding, revision) {
        val result =
            withContext(
                Dispatchers.IO,
            ) { runCatching { games.associate { it.cartridgeId to files(context, binding, it) } } }
        result.onSuccess { inventory = it }.onFailure { message = "Save inventory could not be read." }
    }

    LaunchedEffect(revision) {
        unassigned = withContext(Dispatchers.IO) { unassignedArchives(context) }
        unassignedNative =
            withContext(Dispatchers.IO) {
                runCatching { UnassignedNativeSaves.list(context) }.getOrDefault(emptyList())
            }
    }

    fun review(
        uri: Uri,
        alreadyStored: Boolean = false,
        destinationId: String? = null,
        chooseTarget: Boolean = false,
    ) {
        busy = true
        scope.launch {
            val result =
                withContext(
                    Dispatchers.IO,
                ) { runCatching { previewDocument(context, binding, games, uri, destinationId, chooseTarget) } }
            result.onSuccess { importPreview = it }.onFailure { err ->
                if (err is UnassignedBackup) {
                    if (alreadyStored || chooseTarget) assignment = err else keepUnassigned = err
                } else {
                    val reason = (err as? RestoreRefused)?.message
                    latestReceipt =
                        SaveImportReceipt(
                            outcome =
                                if (reason == null) {
                                    SaveImportOutcome.FORMAT_INCOMPATIBLE
                                } else {
                                    SaveImportOutcome.COULD_NOT_BE_COMPLETED
                                },
                            gameTitle = "Selected backup file",
                            consoleLabel = "SafeSave archive (.cartsave)",
                            profileLabel = activeProfileLabel,
                            saveType = "SafeSave archive",
                            existingProgressStatus = "Existing save preserved unchanged",
                            verificationDetail =
                                reason
                                    ?: "Not a valid .cartsave archive. Use Import a Save to inspect raw .sav, " +
                                    ".srm, or memory card files.",
                            readyToLoadNote = "No live save files were modified.",
                            nextActionNote =
                                if (reason == null) {
                                    "Tap 'Import a Save' to inspect and assign a raw console save file."
                                } else {
                                    null
                                },
                        )
                }
            }
            busy = false
        }
    }

    LaunchedEffect(fileSelection) {
        if (fileSelection?.kind == SafeSaveFileKind.ARCHIVE) review(fileSelection.uri)
    }

    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) review(uri)
        }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val request = pendingExport
            pendingExport = null
            if (uri != null && request != null) {
                busy = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { export(context, binding, uri, request) } }
                    message =
                        result.fold(
                            { if (it) "Backup written and verified." else "Backup written. Readback unavailable." },
                            { "Backup failed. Close games and sync, then check free storage." },
                        )
                    busy = false
                }
            }
        }

    var nativeGame by remember { mutableStateOf<Game?>(null) }
    var nativeTarget by remember { mutableStateOf(NativeSaveTarget.GBA) }
    var nativeUri by remember { mutableStateOf<Uri?>(null) }
    var nativeOwner by remember { mutableStateOf<String?>(null) }
    var nativeInspection by remember { mutableStateOf<NativeSaveInspection?>(null) }
    var resumeConflict by remember { mutableStateOf<ResumeStateConflict?>(null) }
    var playSlot by remember { mutableStateOf<Int?>(null) }
    var playGroup by remember { mutableStateOf("") }
    var playUri by remember { mutableStateOf<Uri?>(null) }
    var choosePlaySlot by remember { mutableStateOf(fileSelection?.kind == SafeSaveFileKind.PLAY) }

    fun inspectFileFirst(uri: Uri) {
        busy = true
        pickerSearch = ""
        pickerConsole = null
        scope.launch {
            val inspected =
                withContext(Dispatchers.IO) {
                    runCatching { UniversalSaveInspector.inspectPickedSaveFile(context, uri) }.getOrElse { err ->
                        PickedSaveInspection(
                            uri = uri,
                            displayName = UniversalSaveInspector.resolveDisplayName(context, uri),
                            byteLength = 0L,
                            kind = PickedSaveKind.UNSUPPORTED,
                            compatibleTargets = emptyList(),
                            formatSummary = "Could not inspect selected file",
                            advisoryNote = err.message ?: "Check file permissions and retry.",
                        )
                    }
                }
            busy = false
            when (inspected.kind) {
                PickedSaveKind.CARTSAVE_ARCHIVE -> review(uri)
                PickedSaveKind.PLAY_SAVE_GROUP_ZIP -> {
                    activeSelection = SafeSaveFileSelection(uri, SafeSaveFileKind.PLAY, inspected.displayName)
                    choosePlaySlot = true
                }
                PickedSaveKind.NATIVE_SAVE -> {
                    val lockedGame = preselectedGame
                    if (lockedGame != null) {
                        val matching = inspected.compatibleTargets.filter { it.systemId == lockedGame.systemId }
                        if (matching.size == 1) {
                            nativeGame = lockedGame
                            nativeTarget = matching.single()
                            nativeOwner = PlayerProfile.LEGACY_OWNER_ID
                            nativeUri = uri
                        } else if (matching.isEmpty()) {
                            latestReceipt =
                                SaveImportReceipt(
                                    outcome = SaveImportOutcome.FORMAT_INCOMPATIBLE,
                                    gameTitle = lockedGame.title,
                                    consoleLabel =
                                        com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                            .cartridgeSystemLabel(lockedGame.systemId),
                                    profileLabel = activeProfileLabel,
                                    saveType = inspected.displayName,
                                    existingProgressStatus = "Existing save preserved unchanged",
                                    verificationDetail = inspected.formatSummary,
                                    readyToLoadNote =
                                        "Selected file is not compatible with ${lockedGame.title}. No files changed.",
                                    nextActionNote = inspected.advisoryNote,
                                )
                        } else {
                            pickedInspection = inspected
                        }
                    } else {
                        pickedInspection = inspected
                    }
                }
                PickedSaveKind.UNSUPPORTED -> {
                    latestReceipt =
                        SaveImportReceipt(
                            outcome = SaveImportOutcome.FORMAT_INCOMPATIBLE,
                            gameTitle = preselectedGame?.title ?: inspected.displayName,
                            consoleLabel =
                                preselectedGame?.let {
                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                        .cartridgeSystemLabel(it.systemId)
                                } ?: "Selected save file",
                            profileLabel = activeProfileLabel,
                            saveType = inspected.formatSummary,
                            existingProgressStatus = "Existing save preserved unchanged",
                            verificationDetail = inspected.advisoryNote ?: inspected.formatSummary,
                            readyToLoadNote = "No live save files were modified.",
                            nextActionNote =
                                "Use Native console storage for engine-native folders, or choose a " +
                                    "raw .sav/.srm/.mcr/.ps2/.cartsave file.",
                        )
                }
            }
        }
    }

    val universalOpen =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) inspectFileFirst(uri)
        }

    LaunchedEffect(initialPickedSaveUri) {
        if (initialPickedSaveUri != null) {
            inspectFileFirst(initialPickedSaveUri)
        }
    }

    LaunchedEffect(fileSelection) {
        if (fileSelection?.kind == SafeSaveFileKind.RAW) {
            inspectFileFirst(fileSelection.uri)
        }
    }

    val nativeOpen =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) nativeUri = uri else nativeGame = null
        }

    LaunchedEffect(nativeUri, nativeGame, nativeTarget) {
        nativeInspection = null
        resumeConflict = null
        val uri = nativeUri ?: return@LaunchedEffect
        val game = nativeGame ?: return@LaunchedEffect
        val (inspection, conflict) =
            withContext(Dispatchers.IO) {
                inspectNativeCandidate(context, binding, game, uri, nativeTarget) to
                    UniversalSaveInspector.inspectResumeStateConflict(binding, game)
            }
        if (inspection.compatible) {
            nativeInspection = inspection
            resumeConflict = conflict
        } else {
            nativeUri = null
            nativeGame = null
            latestReceipt =
                SaveImportReceipt(
                    outcome = SaveImportOutcome.FORMAT_INCOMPATIBLE,
                    gameTitle = game.title,
                    consoleLabel =
                        com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(game.systemId),
                    profileLabel = activeProfileLabel,
                    saveType = nativeTarget.label,
                    existingProgressStatus = "Existing save preserved unchanged",
                    verificationDetail = inspection.refusalReason ?: "Selected save format is not compatible.",
                    readyToLoadNote = "No live save files were changed.",
                    nextActionNote =
                        if (inspection.requiresExistingSaveHint) {
                            "Launch ${game.title} once and save in-game first, then retry import."
                        } else {
                            "Check that the file is an uncompressed ${nativeTarget.label} matching this console."
                        },
                )
        }
    }

    CartdeckSafeSaveTheme {
        val palette = LocalSafeSavePalette.current
        val inspected = nativeInspection
        val conflict = resumeConflict
        if (nativeUri != null && nativeGame != null && inspected != null) {
            AlertDialog(
                onDismissRequest = {
                    nativeUri = null
                    nativeGame = null
                    nativeInspection = null
                    resumeConflict = null
                },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Confirm ${nativeTarget.label} import") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Edition · ${nativeGame?.cartridgeId}")
                        Text("Check the version and engine. Shared cards can affect other games.")
                        Text("Game: ${nativeGame?.title}")
                        Text(
                            "Console: " +
                                com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(
                                    nativeGame?.systemId.orEmpty(),
                                ),
                        )
                        conflict?.let { Text("Active core: ${it.activeCoreLabel}") }
                        Text("Player: $activeProfileLabel")
                        Text("Save type: ${nativeTarget.label} (${inspected.sourceBytes} bytes)")
                        Text("Destination: ${inspected.destinationName}")
                        Text(
                            if (inspected.existingBytes != null) {
                                "Conflict check: existing save (${inspected.existingBytes} bytes) will be backed up " +
                                    "before replacement."
                            } else {
                                "Conflict check: no existing save at destination; this will create the initial save."
                            },
                        )
                        if (conflict?.hasAutosave == true) {
                            Text(
                                "Resume state detected: an automatic resume state exists for this cartridge. " +
                                    "It will NOT be deleted, so use Launch Fresh after import to boot directly " +
                                    "into your imported battery save.",
                                color = palette.warningAccent,
                            )
                        } else {
                            Text(
                                "Save states are preserved. Launch the game normally (or Launch Fresh) after import.",
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val game = checkNotNull(nativeGame)
                        val uri = checkNotNull(nativeUri)
                        val owner = nativeOwner
                        val target = nativeTarget
                        val hadAutosave = conflict?.hasAutosave == true
                        nativeUri = null
                        nativeGame = null
                        nativeInspection = null
                        resumeConflict = null
                        busy = true
                        scope.launch {
                            if (!approveCommit()) {
                                message = "Manager approval required. No changes made."
                                busy = false
                                return@launch
                            }
                            val result =
                                withContext(Dispatchers.IO) {
                                    runCatching { importNativeSave(context, binding, game, uri, owner, target) }
                                }
                            val consoleLabel =
                                com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(game.systemId)
                            latestReceipt =
                                result.fold(
                                    { commit ->
                                        SaveImportReceipt(
                                            outcome = SaveImportOutcome.IMPORTED_SUCCESSFULLY,
                                            gameTitle = game.title,
                                            consoleLabel = consoleLabel,
                                            profileLabel = activeProfileLabel,
                                            saveType = target.label,
                                            existingProgressStatus =
                                                if (commit.replacedExisting) {
                                                    "Existing save backed up before replacement"
                                                } else {
                                                    "New save created (no prior save existed)"
                                                },
                                            verificationDetail =
                                                "Written to ${commit.destinationName} and SHA-256 verified " +
                                                    "(${commit.bytesWritten} bytes · ${commit.sha256.take(10)}…)" +
                                                    if (!commit.historyRecorded) " · history log skipped" else "",
                                            readyToLoadNote =
                                                if (hadAutosave) {
                                                    "File import verified. Tap Launch Fresh below so the existing " +
                                                        "resume state does not mask your imported save."
                                                } else {
                                                    "File import confirmed. Launch ${game.title} to verify in-game " +
                                                        "save recognition."
                                                },
                                            nextActionNote =
                                                if (commit.historyRecorded) {
                                                    "Rollback is available in Backup library -> Import history."
                                                } else {
                                                    null
                                                },
                                            importedGame = game,
                                            hasAutosaveConflict = hadAutosave,
                                        )
                                    },
                                    { error ->
                                        val detail = error.message ?: "Invalid file or busy storage"
                                        val isFormat =
                                            detail.contains("format", ignoreCase = true) ||
                                                detail.contains("length", ignoreCase = true)
                                        SaveImportReceipt(
                                            outcome =
                                                if (isFormat) {
                                                    SaveImportOutcome.FORMAT_INCOMPATIBLE
                                                } else {
                                                    SaveImportOutcome.COULD_NOT_BE_COMPLETED
                                                },
                                            gameTitle = game.title,
                                            consoleLabel = consoleLabel,
                                            profileLabel = activeProfileLabel,
                                            saveType = target.label,
                                            existingProgressStatus = "Existing save preserved unchanged",
                                            verificationDetail = detail,
                                            readyToLoadNote = "No live save files were replaced.",
                                        )
                                    },
                                )
                            revision++
                            busy = false
                        }
                    }) { Text("Import after backup") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        nativeUri = null
                        nativeGame = null
                        nativeInspection = null
                        resumeConflict = null
                    }) { Text("Cancel") }
                },
            )
        }

        // File-First Compatible Cartridge Picker (searchable + console filter + CartridgeFront artwork)
        val picked = pickedInspection
        if (picked != null) {
            val permitted = picked.compatibleTargets.toSet()
            val baseGames =
                if (preselectedGame != null) {
                    listOf(preselectedGame)
                } else {
                    games.filter { game -> permitted.any { it.systemId == game.systemId } }
                }
            val compatibleSystems = baseGames.map { it.systemId }.distinct().sorted()
            val query = pickerSearch.trim()
            val filteredCandidates =
                baseGames.filter { game ->
                    (pickerConsole == null || game.systemId == pickerConsole) &&
                        (
                            query.isEmpty() ||
                                game.title.contains(query, ignoreCase = true) ||
                                game.fileName.contains(query, ignoreCase = true)
                        )
                }.sortedBy { it.title.lowercase(Locale.ROOT) }

            AlertDialog(
                onDismissRequest = { pickedInspection = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Choose cartridge for ${picked.displayName}") },
                text = {
                    Column(
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            picked.formatSummary,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = palette.goldAccent,
                        )
                        picked.advisoryNote?.let { note ->
                            Text(
                                note,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = palette.mutedInk,
                            )
                        }
                        if (baseGames.size > 1) {
                            OutlinedTextField(
                                value = pickerSearch,
                                onValueChange = { pickerSearch = it.take(64) },
                                label = { Text("Search compatible cartridges") },
                                singleLine = true,
                            )
                        }
                        if (compatibleSystems.size > 1) {
                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                            ) {
                                item {
                                    androidx.compose.material3.FilterChip(
                                        selected = pickerConsole == null,
                                        onClick = { pickerConsole = null },
                                        label = { Text("All (${baseGames.size})") },
                                    )
                                }
                                items(compatibleSystems.size) { idx ->
                                    val sys = compatibleSystems[idx]
                                    val label =
                                        com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(sys)
                                    androidx.compose.material3.FilterChip(
                                        selected = pickerConsole == sys,
                                        onClick = { pickerConsole = if (pickerConsole == sys) null else sys },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                        if (filteredCandidates.isEmpty()) {
                            Text(
                                if (baseGames.isEmpty()) {
                                    "No installed cartridges on your shelf match this save format. " +
                                        "You can keep this file unassigned for later."
                                } else {
                                    "No compatible cartridges match \"$query\"."
                                },
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            androidx.compose.foundation.lazy.LazyColumn(
                                modifier = Modifier.heightIn(max = 280.dp),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                            ) {
                                items(filteredCandidates.size) { index ->
                                    val game = filteredCandidates[index]
                                    val options =
                                        picked.compatibleTargets.filter { it.systemId == game.systemId }
                                    val consoleLabel =
                                        com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                            .cartridgeSystemLabel(game.systemId)
                                    androidx.compose.material3.Surface(
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                        color = palette.cardSurface,
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement =
                                                androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                                        ) {
                                            androidx.compose.foundation.layout.Row(
                                                horizontalArrangement =
                                                    androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                            ) {
                                                com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront(
                                                    game = game,
                                                    modifier = Modifier.width(44.dp),
                                                    showWordmark = false,
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    val bodyMedium =
                                                        androidx.compose.material3.MaterialTheme.typography.bodyMedium
                                                    val bodySmall =
                                                        androidx.compose.material3.MaterialTheme.typography.bodySmall
                                                    Text(
                                                        game.title,
                                                        style = bodyMedium,
                                                        color = palette.creamInk,
                                                    )
                                                    Text(
                                                        consoleLabel,
                                                        style = bodySmall,
                                                        color = palette.mutedInk,
                                                    )
                                                }
                                            }
                                            options.forEach { target ->
                                                TextButton(
                                                    onClick = {
                                                        pickedInspection = null
                                                        nativeGame = game
                                                        nativeTarget = target
                                                        nativeOwner = PlayerProfile.LEGACY_OWNER_ID
                                                        nativeUri = picked.uri
                                                    },
                                                ) {
                                                    val label =
                                                        if (options.size == 1) {
                                                            "Import to ${game.title} (${target.label})"
                                                        } else {
                                                            "Use ${target.label}"
                                                        }
                                                    Text(label, color = palette.goldAccent)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pickedInspection = null }) { Text("Cancel") }
                },
                dismissButton = {
                    val currentPicked = picked
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            pickedInspection = null
                            busy = true
                            scope.launch {
                                val outcome =
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            UnassignedNativeSaves.retain(
                                                context,
                                                SafeSaveFileSelection(
                                                    currentPicked.uri,
                                                    if (currentPicked.displayName.endsWith(".zip", true)) {
                                                        SafeSaveFileKind.PLAY
                                                    } else {
                                                        SafeSaveFileKind.RAW
                                                    },
                                                    currentPicked.displayName,
                                                ),
                                            )
                                        }
                                    }
                                message =
                                    outcome.fold(
                                        {
                                            revision++
                                            "Saved \"${currentPicked.displayName}\" in Unassigned Backups " +
                                                "for later assignment."
                                        },
                                        { "Could not keep unassigned file: ${it.message ?: "storage unavailable"}" },
                                    )
                                busy = false
                            }
                        },
                    ) { Text("Keep unassigned") }
                },
            )
        }

        val playOpen =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) playSlot = null else playUri = uri
            }
        if (choosePlaySlot) {
            AlertDialog(
                onDismissRequest = { choosePlaySlot = false },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Choose shared Play! memory card") },
                text = {
                    Column {
                        Text("Play! cards are shared across PS2 titles, not bound to one cartridge.")
                        (0..1).forEach { slot ->
                            TextButton(onClick = {
                                choosePlaySlot = false
                                playSlot = slot
                                playGroup = ""
                                val supplied = fileSelection?.takeIf { it.kind == SafeSaveFileKind.PLAY }?.uri
                                if (supplied != null) {
                                    playUri = supplied
                                } else {
                                    playOpen.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                }
                            }) { Text("Card ${slot + 1} (mc$slot)") }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { choosePlaySlot = false }) { Text("Cancel") } },
            )
        }
        if (playSlot != null && playUri != null) {
            AlertDialog(
                onDismissRequest = {
                    playUri = null
                    playSlot = null
                },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Import Play! save directory") },
                text = {
                    Column {
                        Text(
                            "Card ${checkNotNull(playSlot) + 1}. ZIP the files inside one native save directory, " +
                                "including icon.sys.",
                        )
                        OutlinedTextField(
                            value = playGroup,
                            onValueChange = { playGroup = it.take(32) },
                            label = { Text("Exact original save directory name") },
                            singleLine = true,
                        )
                        Text("Existing files in this group will be backed up. Other save groups are not replaced.")
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = playGroup.isNotBlank() && !busy,
                        onClick = {
                            val slot = checkNotNull(playSlot)
                            val uri = checkNotNull(playUri)
                            val group = playGroup
                            playUri = null
                            playSlot = null
                            busy = true
                            scope.launch {
                                if (!approveCommit()) {
                                    message = "Manager approval required. No changes made."
                                    busy = false
                                    return@launch
                                }
                                val result =
                                    withContext(Dispatchers.IO) {
                                        runCatching { importPlayGroup(context, uri, slot, group) }
                                    }
                                latestReceipt =
                                    result.fold(
                                        { count ->
                                            SaveImportReceipt(
                                                outcome = SaveImportOutcome.IMPORTED_SUCCESSFULLY,
                                                gameTitle = "Play! save group '$group' (Card ${slot + 1})",
                                                consoleLabel = "PlayStation 2 (Play!)",
                                                profileLabel = activeProfileLabel,
                                                saveType = "Shared Play! memory card directory",
                                                existingProgressStatus =
                                                    "Prior files in '$group' backed up before replacement",
                                                verificationDetail =
                                                    "$count file(s) written and verified in mc$slot/$group",
                                                readyToLoadNote =
                                                    "File import confirmed. Launch the PS2 game to verify in-game " +
                                                        "recognition.",
                                            )
                                        },
                                        { error ->
                                            SaveImportReceipt(
                                                outcome = SaveImportOutcome.COULD_NOT_BE_COMPLETED,
                                                gameTitle = "Play! save group '$group' (Card ${slot + 1})",
                                                consoleLabel = "PlayStation 2 (Play!)",
                                                profileLabel = activeProfileLabel,
                                                saveType = "Shared Play! memory card directory",
                                                existingProgressStatus = "Existing card preserved unchanged",
                                                verificationDetail = error.message ?: "Invalid archive or busy storage",
                                                readyToLoadNote = "No files on the shared memory card were replaced.",
                                            )
                                        },
                                    )
                                revision++
                                busy = false
                            }
                        },
                    ) { Text("Import into shared card after backup") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        playUri = null
                        playSlot = null
                    }) { Text("Cancel") }
                },
            )
        }

        fun requestExport(
            gamesToExport: List<Game>,
            exportScope: CartSaveArchive.Scope,
        ) {
            selected = null
            pendingExport = ExportRequest(gamesToExport, exportScope)
            save.launch("CARTDECK-${System.currentTimeMillis()}.cartsave")
        }

        val rows =
            games.mapNotNull { game ->
                val groups = inventory[game.cartridgeId].orEmpty()
                if (groups.isEmpty()) return@mapNotNull null
                val files = groups.flatMap { it.files }
                val progress =
                    files.count {
                        it.kind == CartSaveArchive.Kind.GAME_SAVE || it.kind == CartSaveArchive.Kind.MEMORY_CARD
                    }
                val states =
                    files.count {
                        it.kind == CartSaveArchive.Kind.MANUAL_STATE || it.kind == CartSaveArchive.Kind.AUTOSAVE
                    }
                val bytes = files.sumOf { it.file.length() }
                SaveInventoryRow(
                    game.cartridgeId,
                    game.title,
                    game.systemId,
                    files.count { it.kind == CartSaveArchive.Kind.GAME_SAVE },
                    files.count { it.kind == CartSaveArchive.Kind.MANUAL_STATE },
                    files.count { it.kind == CartSaveArchive.Kind.AUTOSAVE },
                    files.count { it.kind == CartSaveArchive.Kind.MEMORY_CARD },
                    "${game.systemId} · $progress saves or cards · $states states · $bytes bytes",
                )
            }
        SafeSaveSurface(
            playerName = activeProfileLabel,
            inventory = rows,
            onBackUp =
                if (!busy && rows.isNotEmpty()) {
                    { showBackupCoverage = true }
                } else {
                    null
                },
            onRestore =
                if (!busy) {
                    { open.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                } else {
                    null
                },
            onImportSave =
                if (!busy && !PlayerProfile.MULTI_PLAYER_ENABLED) {
                    { universalOpen.launch(arrayOf("*/*")) }
                } else {
                    null
                },
            onLaunchFresh =
                if (onLaunchGame != null) {
                    { game -> onLaunchGame(game, true) }
                } else {
                    null
                },
            availableActions =
                buildList {
                    if (!busy && !PlayerProfile.MULTI_PLAYER_ENABLED) {
                        add(
                            ProductAction(
                                "Native console storage",
                                "Advanced: engine-native cards, title folders",
                            ) {
                                nativeStorageOpen = true
                            },
                        )
                    }
                    val supplied = activeSelection
                    if (!busy && supplied != null && supplied.kind != SafeSaveFileKind.ARCHIVE) {
                        add(
                            ProductAction(
                                "Keep selected file unassigned",
                                "Retain bytes without assigning a cartridge",
                            ) {
                                busy = true
                                scope.launch {
                                    val result =
                                        withContext(Dispatchers.IO) {
                                            runCatching { UnassignedNativeSaves.retain(context, supplied) }
                                        }
                                    message =
                                        if (result.isSuccess) {
                                            "File retained unassigned; no live save changed."
                                        } else {
                                            "Could not retain the selected file."
                                        }
                                    revision++
                                    busy = false
                                }
                            },
                        )
                    }
                    if (!busy) {
                        add(
                            ProductAction("Recovery", "Roll back an interrupted restore") {
                                busy = true
                                scope.launch {
                                    val result =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                val lease = checkNotNull(SaveStorageLease.acquire(context))
                                                lease.use {
                                                    LegacySafeSaveAccess.requireOwner(context)
                                                    val pending = BoundSaveRestore.recoveryPending(context)
                                                    if (pending) BoundSaveRestore(context).recover()
                                                    pending
                                                }
                                            }
                                        }
                                    message =
                                        result.fold(
                                            { if (it) "Original saves recovered." else "No interrupted restore." },
                                            { "Recovery could not finish. Original backup copies are retained." },
                                        )
                                    revision++
                                    busy = false
                                }
                            },
                        )
                    }
                    add(
                        ProductAction("Backup coverage", "View the limits of this backup") {
                            message = SAFESAVE_BACKUP_COVERAGE
                        },
                    )
                    if (!com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.MULTI_PLAYER_ENABLED) {
                        add(
                            ProductAction("Backup library", "Review recorded SafeSave snapshots and import history") {
                                if (!busy) {
                                    if (onOpenBackupLibrary == null) {
                                        recordedLibraryOpen = true
                                    } else {
                                        onOpenBackupLibrary()
                                    }
                                }
                            },
                        )
                    }
                    if (onBrowseSaveFiles != null) {
                        add(
                            ProductAction("Browse save files", "Open the File Manager at the save files entry") {
                                onBrowseSaveFiles()
                            },
                        )
                    }
                },
            onDetails = { id -> if (!busy) selected = games.firstOrNull { it.cartridgeId == id } },
            modifier = modifier,
            unassignedCount = unassigned.size + unassignedNative.size,
            onUnassigned = if (busy) null else ({ showUnassigned = true }),
            latestReceipt = latestReceipt,
            onDismissReceipt = { latestReceipt = null },
            onOpenLibrary =
                if (!com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.MULTI_PLAYER_ENABLED) {
                    {
                        if (!busy) {
                            if (onOpenBackupLibrary == null) {
                                recordedLibraryOpen = true
                            } else {
                                onOpenBackupLibrary()
                            }
                        }
                    }
                } else {
                    null
                },
        )

        if (showBackupCoverage) {
            AlertDialog(
                onDismissRequest = { showBackupCoverage = false },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Back Up Everything") },
                text = {
                    Text(SAFESAVE_BACKUP_COVERAGE)
                },
                confirmButton = {
                    TextButton(onClick = {
                        showBackupCoverage = false
                        requestExport(games, CartSaveArchive.Scope.PLAYER)
                    }) { Text("Choose Backup File") }
                },
                dismissButton = { TextButton(onClick = { showBackupCoverage = false }) { Text("Cancel") } },
            )
        }

        selected?.let { game ->
            val hasCard =
                inventory[game.cartridgeId].orEmpty().any { group ->
                    group.files.any { it.kind == CartSaveArchive.Kind.MEMORY_CARD }
                }
            AlertDialog(
                onDismissRequest = { selected = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text(game.title) },
                text = {
                    Column {
                        Text(rows.firstOrNull { it.id == game.cartridgeId }?.summary.orEmpty())
                        DiscIdentityLookup(game, allowAlternateMedia = false)
                        if (hasCard) {
                            Text("A full memory card can include progress from other games.")
                            TextButton(onClick = { requestExport(listOf(game), CartSaveArchive.Scope.CARD_BANK) }) {
                                Text("Export full memory card")
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { requestExport(listOf(game), CartSaveArchive.Scope.GAME) },
                    ) { Text("Export game") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        requestExport(games.filter { it.systemId == game.systemId }, CartSaveArchive.Scope.CONSOLE)
                    }) { Text("Export console") }
                },
            )
        }
        assignment?.let { backup ->
            val group = backup.manifest.saveGroups.singleOrNull(::supportsManualArchiveAssignment)
            val assignable = group != null && supportsManualArchiveAssignment(group)
            val candidates = backup.compatibleGames
            AlertDialog(
                onDismissRequest = { assignment = null },
                title = { Text("Inspect unassigned backup") },
                text = {
                    LazyColumn {
                        item {
                            Text("Snapshot ${backup.manifest.snapshotId}")
                            Text(backup.message.orEmpty())
                            backup.manifest.saveGroups.forEach {
                                Text("${it.platformId} · ${it.engineId} · ${it.engineVersion}")
                                Text(it.artifacts.map { artifact -> artifact.saveKind.name }.distinct().joinToString())
                            }
                            if (!assignable) {
                                Text("Select a backup with one portable save group to assign it manually.")
                            } else if (backup.manifest.saveGroups.size > 1) {
                                Text("Manual assignment restores the portable group. Other groups stay in the archive.")
                            }
                            if (assignable && candidates.isEmpty()) {
                                Text("No compatible cartridge is available for this save.")
                            }
                        }
                        items(candidates.size) { index ->
                            val game = candidates[index]
                            TextButton(onClick = {
                                assignment = null
                                review(backup.uri, alreadyStored = true, destinationId = game.cartridgeId)
                            }) { Text("${game.title} · ${game.fileName}") }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { assignment = null }) { Text("Cancel") } },
            )
        }
        importPreview?.let { preview ->
            val manifest = preview.manifest
            val files = groupsForRestore(manifest, preview.destinationId).flatMap { it.artifacts }
            val states =
                files.count {
                    it.saveKind == CartSaveArchive.Kind.MANUAL_STATE || it.saveKind == CartSaveArchive.Kind.AUTOSAVE
                }
            AlertDialog(
                onDismissRequest = { importPreview = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Verified backup") },
                text = {
                    val groupCount = groupsForRestore(manifest, preview.destinationId).size
                    val bytes = files.sumOf { it.byteLength }
                    val titles = preview.titles.take(3).joinToString()
                    val additional = (preview.titles.size - 3).coerceAtLeast(0)
                    val gamesSummary = if (additional > 0) "$titles and $additional more" else titles
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "Check each edition. States may need the same engine version.",
                        )
                        for (group in groupsForRestore(manifest, preview.destinationId)) {
                            val ids = preview.destinationId ?: group.linkedCartridgeIds.joinToString()
                            Text("Edition · $ids · ${group.engineId} ${group.engineVersion}")
                        }
                        Text(
                            "Launch Fresh when offered to avoid resuming an older snapshot.",
                        )
                        Text("$groupCount save groups · $states states · $bytes bytes")
                        Text("Games: $gamesSummary")
                        Text("Player: $activeProfileLabel")
                        if (preview.destinationId == null &&
                            manifest.saveGroups.singleOrNull(::supportsManualArchiveAssignment) != null
                        ) {
                            TextButton(onClick = {
                                importPreview = null
                                review(preview.uri, chooseTarget = true)
                            }) { Text("Choose a different cartridge") }
                        } else if (preview.destinationId != null) {
                            Text("Only the portable save group will be restored. Check that the game versions match.")
                        }
                        Text("${preview.existingFiles.size} existing files will be backed up before replacement.")
                        if (files.any { it.saveKind == CartSaveArchive.Kind.MEMORY_CARD }) {
                            Text("Restoring a full memory card can replace progress from other games.")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val chosen = preview
                        importPreview = null
                        busy = true
                        scope.launch {
                            if (!approveCommit()) {
                                message = "Manager approval required. No changes made."
                                busy = false
                                return@launch
                            }
                            val result =
                                withContext(Dispatchers.IO) {
                                    runCatching { restoreDocument(context, binding, games, chosen) }
                                }
                            val systemsLabel =
                                chosen.manifest.saveGroups.map {
                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(
                                        it.platformId,
                                    )
                                }.distinct().joinToString(", ")
                            val gameSummary = chosen.titles.take(3).joinToString(", ").ifBlank { "Selected backup" }
                            latestReceipt =
                                result.fold(
                                    {
                                        SaveImportReceipt(
                                            outcome = SaveImportOutcome.IMPORTED_SUCCESSFULLY,
                                            gameTitle = gameSummary,
                                            consoleLabel = systemsLabel.ifBlank { "SafeSave archive" },
                                            profileLabel = activeProfileLabel,
                                            saveType = "SafeSave archive (.cartsave)",
                                            existingProgressStatus =
                                                if (chosen.existingFiles.isNotEmpty()) {
                                                    "${chosen.existingFiles.size} existing file(s) backed up before " +
                                                        "replacement"
                                                } else {
                                                    "No prior save existed at destination"
                                                },
                                            verificationDetail =
                                                "${files.size} verified file(s) committed " +
                                                    "(${files.sumOf { it.byteLength }} bytes)",
                                            readyToLoadNote =
                                                "Archive restore confirmed. Launch the game to verify " +
                                                    "in-game progress.",
                                            importedGame =
                                                games.singleOrNull {
                                                    it.cartridgeId == (chosen.destinationId ?: chosen.originalId)
                                                },
                                            hasAutosaveConflict = chosen.hasAutosaveConflict,
                                        )
                                    },
                                    { error ->
                                        SaveImportReceipt(
                                            outcome = SaveImportOutcome.COULD_NOT_BE_COMPLETED,
                                            gameTitle = gameSummary,
                                            consoleLabel = systemsLabel.ifBlank { "SafeSave archive" },
                                            profileLabel = activeProfileLabel,
                                            saveType = "SafeSave archive (.cartsave)",
                                            existingProgressStatus = "Existing save preserved unchanged",
                                            verificationDetail =
                                                (error as? RestoreRefused)?.message
                                                    ?: "Restore failed. Check Recovery.",
                                            readyToLoadNote = "No unverified save files were committed.",
                                        )
                                    },
                                )
                            revision++
                            busy = false
                        }
                    }) { Text("Restore after backup") }
                },
                dismissButton = { TextButton(onClick = { importPreview = null }) { Text("Cancel") } },
            )
        }
        keepUnassigned?.let { candidate ->
            AlertDialog(
                onDismissRequest = { keepUnassigned = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Keep unassigned backup?") },
                text = {
                    Column {
                        Text(candidate.message.orEmpty())
                        if (candidate.compatibleGames.isNotEmpty()) {
                            TextButton(onClick = {
                                keepUnassigned = null
                                assignment = candidate
                            }) { Text("Choose a compatible cartridge") }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val chosen = candidate
                        keepUnassigned = null
                        busy = true
                        scope.launch {
                            val result =
                                withContext(Dispatchers.IO) { runCatching { retainUnassigned(context, chosen) } }
                            if (result.isSuccess) revision++
                            latestReceipt =
                                if (result.isSuccess) {
                                    SaveImportReceipt(
                                        outcome = SaveImportOutcome.AWAITING_GAME_ASSOCIATION,
                                        gameTitle = "Unassigned backup",
                                        consoleLabel =
                                            chosen.manifest.saveGroups.map {
                                                val systemLabel =
                                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                                        .cartridgeSystemLabel(it.platformId)
                                                systemLabel
                                            }.distinct().joinToString(", ").ifBlank { "SafeSave archive" },
                                        profileLabel = activeProfileLabel,
                                        saveType = "SafeSave archive (.cartsave)",
                                        existingProgressStatus = "Existing saves preserved unchanged",
                                        verificationDetail = "Retained safely in Unassigned Backups.",
                                        readyToLoadNote =
                                            "Add or link the matching cartridge, then reopen from " +
                                                "Unassigned Backups.",
                                    )
                                } else {
                                    SaveImportReceipt(
                                        outcome = SaveImportOutcome.COULD_NOT_BE_COMPLETED,
                                        gameTitle = "Unassigned backup",
                                        consoleLabel = "SafeSave archive",
                                        profileLabel = activeProfileLabel,
                                        saveType = "SafeSave archive (.cartsave)",
                                        existingProgressStatus = "Existing saves preserved unchanged",
                                        verificationDetail = "Backup could not be retained in Unassigned Backups.",
                                        readyToLoadNote = "No live save files were modified.",
                                    )
                                }
                            busy = false
                        }
                    }) { Text("Keep Backup") }
                },
                dismissButton = { TextButton(onClick = { keepUnassigned = null }) { Text("Cancel") } },
            )
        }
        if (showUnassigned) {
            AlertDialog(
                onDismissRequest = { showUnassigned = false },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Unassigned Backups") },
                text = {
                    if (unassigned.isEmpty() && unassignedNative.isEmpty()) {
                        Text("No unassigned backups.")
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn {
                            items(unassigned.size) { index ->
                                val archive = unassigned[index]
                                val date =
                                    java.text.DateFormat.getDateTimeInstance().format(
                                        Date(archive.lastModified()),
                                    )
                                TextButton(onClick = {
                                    showUnassigned = false
                                    review(Uri.fromFile(archive), alreadyStored = true)
                                }, modifier = Modifier.gemFocusTarget()) { Text(date) }
                            }
                            items(unassignedNative.size) { index ->
                                val file = unassignedNative[index]
                                val displayLabel = UnassignedNativeSaves.label(file)
                                Text("Unassigned · $displayLabel · ${file.length()} bytes")
                                if (file.extension == "raw") {
                                    TextButton(onClick = {
                                        showUnassigned = false
                                        val uri = Uri.fromFile(file)
                                        activeSelection =
                                            SafeSaveFileSelection(uri, SafeSaveFileKind.RAW, displayLabel)
                                        inspectFileFirst(uri)
                                    }) { Text("Choose cartridge") }
                                }
                                TextButton(onClick = {
                                    showUnassigned = false
                                    activeSelection =
                                        SafeSaveFileSelection(
                                            Uri.fromFile(file),
                                            SafeSaveFileKind.NATIVE_STORAGE,
                                            displayLabel,
                                        )
                                    nativeStorageOpen = true
                                }) { Text("Choose native storage") }
                                if (file.extension == "zip") {
                                    TextButton(onClick = {
                                        showUnassigned = false
                                        activeSelection =
                                            SafeSaveFileSelection(
                                                Uri.fromFile(file),
                                                SafeSaveFileKind.PLAY,
                                                displayLabel,
                                            )
                                        choosePlaySlot = true
                                    }) { Text("Choose Play! card") }
                                }
                                TextButton(
                                    enabled = !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            if (!approveCommit()) {
                                                message = "Manager approval required. No changes made."
                                                busy = false
                                                return@launch
                                            }
                                            val deleted =
                                                withContext(Dispatchers.IO) {
                                                    runCatching { UnassignedNativeSaves.delete(context, file) }
                                                        .getOrDefault(false)
                                                }
                                            if (deleted) {
                                                revision++
                                                message = "Deleted unassigned file \"$displayLabel\"."
                                            }
                                            busy = false
                                        }
                                    },
                                ) { Text("Delete") }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showUnassigned = false }) { Text("Done") } },
            )
        }
        message?.let { info ->
            AlertDialog(
                onDismissRequest = { message = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("SafeSave") },
                text = { Text(info) },
                confirmButton = { TextButton(onClick = { message = null }) { Text("Done") } },
            )
        }
    }
}

private data class ExportRequest(val games: List<Game>, val scope: CartSaveArchive.Scope)

internal data class ImportPreview(
    val uri: Uri,
    val manifest: CartSaveArchive.Manifest,
    val titles: List<String>,
    val existingFiles: Map<File, String>,
    val destinationId: String? = null,
    val hasAutosaveConflict: Boolean = false,
) {
    val originalId: String?
        get() = manifest.saveGroups.flatMap { it.linkedCartridgeIds }.distinct().singleOrNull()
}

private fun files(
    context: Context,
    binding: CartridgeSaveBinding,
    game: Game,
    includeMissing: Boolean = false,
): List<CartridgeSaveBinding.BoundSaveGroup> {
    val system = GameSystem.all().firstOrNull { it.id.dbname == game.systemId }
    val managed = binding.inspectBoundSaves(game, system?.systemCoreConfigs.orEmpty(), includeMissing)
    if (game.systemId != SystemID.PLAYSTATION_2.dbname) return managed
    val cards = Armsx2FileCards.discover(context.filesDir, game.cartridgeId, includeMissing)
    if (cards.isEmpty()) return managed
    return managed +
        CartridgeSaveBinding.BoundSaveGroup(
            Armsx2FileCards.ENGINE_ID,
            null,
            cards.map { CartridgeSaveBinding.BoundSaveFile(it, CartSaveArchive.Kind.MEMORY_CARD, it.name) },
        )
}

private fun inspectDocument(
    context: Context,
    uri: Uri,
): CartSaveArchive.Manifest {
    val temp = File.createTempFile("cartsave-import-", ".zip", context.cacheDir)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use {
            ModFiles.copyBounded(it, temp, CartSaveArchive.MAX_ARCHIVE_BYTES)
        }
        return CartSaveArchive.inspect(temp)
    } finally {
        temp.delete()
    }
}

private fun export(
    context: Context,
    binding: CartridgeSaveBinding,
    uri: Uri,
    request: ExportRequest,
): Boolean {
    val stage = File(context.cacheDir, "cartsave-${UUID.randomUUID()}.zip")
    try {
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Save storage is busy" }
        val manifest =
            lease.use {
                LegacySafeSaveAccess.requireOwner(context)
                check(!BoundSaveRestore.recoveryPending(context))
                val player = GemRatingLocalStore.open(context).session.profileId
                val payloads = mutableMapOf<String, File>()
                val groups =
                    request.games.flatMap { game ->
                        files(context, binding, game).mapNotNull { group ->
                            val eligible =
                                if (request.scope == CartSaveArchive.Scope.CARD_BANK) {
                                    group.files.filter { it.kind == CartSaveArchive.Kind.MEMORY_CARD }
                                } else {
                                    group.files
                                }
                            if (eligible.isEmpty()) return@mapNotNull null
                            val artifacts =
                                eligible.map { file ->
                                    CartSaveArchive.artifact(file.kind, file.file, file.logicalName, file.slot).also {
                                        payloads[it.artifactId] = file.file
                                    }
                                }
                            CartSaveArchive.Group(
                                UUID.randomUUID().toString(),
                                if (artifacts.any { it.saveKind == CartSaveArchive.Kind.MEMORY_CARD }) {
                                    CartSaveArchive.Scope.CARD_BANK
                                } else {
                                    CartSaveArchive.Scope.GAME
                                },
                                game.systemId,
                                group.engineId,
                                compatibility(group, artifacts),
                                listOf(game.cartridgeId),
                                artifacts,
                                ownerId = player,
                            )
                        }
                    }
                val exclusions =
                    request.games.map { it.systemId }.distinct().sorted().map { system ->
                        CartSaveArchive.Exclusion(system, "Engine-owned or unbound storage is outside this export")
                    }
                val date =
                    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                CartSaveArchive.Manifest(
                    UUID.randomUUID().toString(),
                    date.format(Date()),
                    request.scope,
                    CartSaveArchive.Source(13, CartSaveArchive.Player(player)),
                    CartSaveArchive.Coverage(groups.size, exclusions.size, exclusions),
                    groups,
                ).also { CartSaveArchive.write(stage, it, payloads) }
            }
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
            stage.inputStream().use { input -> input.copyTo(output) }
        }
        val readback =
            try {
                context.contentResolver.openInputStream(uri)
            } catch (_: java.io.FileNotFoundException) {
                null
            } catch (_: UnsupportedOperationException) {
                null
            } catch (_: SecurityException) {
                null
            } ?: return false
        val temp = File.createTempFile("cartsave-readback-", ".zip", context.cacheDir)
        try {
            readback.use { ModFiles.copyBounded(it, temp, CartSaveArchive.MAX_ARCHIVE_BYTES) }
            check(CartSaveArchive.inspect(temp) == manifest) { "Exported backup manifest differs" }
            return true
        } finally {
            temp.delete()
        }
    } finally {
        stage.delete()
    }
}

private open class RestoreRefused(message: String) : IllegalArgumentException(message)

private class UnmatchedBackupTarget(message: String) : RestoreRefused(message)

private class UnassignedBackup(
    val uri: Uri,
    val manifest: CartSaveArchive.Manifest,
    reason: String,
    val compatibleGames: List<Game> = emptyList(),
) : RestoreRefused(reason)

private fun unassignedDirectory(context: Context): File = File(context.noBackupFilesDir, "safesave/unassigned")

private fun unassignedArchives(context: Context): List<File> =
    unassignedDirectory(context).listFiles().orEmpty()
        .filter { it.isFile && it.extension == "cartsave" && it == it.canonicalFile }
        .sortedByDescending(File::lastModified)

private fun retainUnassigned(
    context: Context,
    candidate: UnassignedBackup,
) {
    val lease = checkNotNull(SaveStorageLease.acquire(context))
    lease.use {
        LegacySafeSaveAccess.requireOwner(context)
        storeUnassignedArchive(unassignedDirectory(context), candidate.manifest) {
            requireNotNull(context.contentResolver.openInputStream(candidate.uri))
        }
    }
}

internal fun storeUnassignedArchive(
    root: File,
    manifest: CartSaveArchive.Manifest,
    openSource: () -> InputStream,
): File {
    val directory = root.canonicalFile
    check(directory.isDirectory || directory.mkdirs())
    val destination = File(directory, "${UUID.fromString(manifest.snapshotId)}.cartsave")
    check(destination.canonicalFile == destination)
    val staged = File.createTempFile("incoming-", ".tmp", directory)
    try {
        openSource().use { ModFiles.copyBounded(it, staged, CartSaveArchive.MAX_ARCHIVE_BYTES) }
        check(CartSaveArchive.inspect(staged) == manifest)
        if (destination.exists()) {
            check(CartSaveArchive.inspect(destination) == manifest)
        } else {
            check(staged.renameTo(destination))
        }
        return destination
    } finally {
        staged.delete()
    }
}

internal fun previewDocument(
    context: Context,
    binding: CartridgeSaveBinding,
    games: List<Game>,
    uri: Uri,
    destinationId: String? = null,
    chooseTarget: Boolean = false,
): ImportPreview {
    val manifest = inspectDocument(context, uri)
    val lease = SaveStorageLease.acquire(context) ?: throw RestoreRefused("Close the game or wait for save sync.")
    return lease.use {
        LegacySafeSaveAccess.requireOwner(context)
        if (BoundSaveRestore.recoveryPending(context)) {
            throw RestoreRefused("Complete the interrupted restore in Recovery first.")
        }
        val owner = GemRatingLocalStore.open(context).session.profileId
        val targets =
            try {
                if (chooseTarget) throw UnmatchedBackupTarget("Choose a cartridge for the portable save.")
                restoreTargets(context, binding, games, manifest, owner, destinationId)
            } catch (unmatched: UnmatchedBackupTarget) {
                val group = manifest.saveGroups.singleOrNull(::supportsManualArchiveAssignment)
                val compatible =
                    if (group != null && supportsManualArchiveAssignment(group)) {
                        games.filter { game ->
                            game.systemId == group.platformId &&
                                runCatching {
                                    restoreTargets(context, binding, games, manifest, owner, game.cartridgeId)
                                }.isSuccess
                        }
                    } else {
                        emptyList()
                    }
                throw UnassignedBackup(uri, manifest, unmatched.message.orEmpty(), compatible)
            }
        ImportPreview(
            uri,
            manifest,
            targets.map {
                it.game.title
            }.distinct(),
            existingSaveFingerprints(targets.map { it.file }),
            destinationId,
            targets.any { target ->
                target.artifact.saveKind == CartSaveArchive.Kind.GAME_SAVE &&
                    files(context, binding, target.game).any { group ->
                        group.files.any { it.kind == CartSaveArchive.Kind.AUTOSAVE && it.file.isFile }
                    }
            } && targets.none { it.artifact.saveKind == CartSaveArchive.Kind.AUTOSAVE },
        )
    }
}

private fun compatibility(
    group: CartridgeSaveBinding.BoundSaveGroup,
    artifacts: List<CartSaveArchive.Artifact>,
): String =
    when {
        group.engineId == Armsx2FileCards.ENGINE_ID -> Armsx2FileCards.FORMAT
        artifacts.all { it.saveKind == CartSaveArchive.Kind.MEMORY_CARD } -> "ps1-raw-128k"
        else -> "cartdeck-${BuildConfig.VERSION_CODE}/state-protocol-${group.stateVersion}"
    }

internal suspend fun restoreDocument(
    context: Context,
    binding: CartridgeSaveBinding,
    games: List<Game>,
    preview: ImportPreview,
) {
    val manifest = preview.manifest
    val archive = File.createTempFile("cartsave-restore-", ".zip", context.cacheDir)
    try {
        requireNotNull(context.contentResolver.openInputStream(preview.uri)).use {
            ModFiles.copyBounded(it, archive, CartSaveArchive.MAX_ARCHIVE_BYTES)
        }
        val extracted = CartSaveArchive.extractVerified(archive, context.cacheDir.canonicalFile, manifest)
        try {
            val lease =
                SaveStorageLease.acquire(context)
                    ?: throw RestoreRefused("Close the game or wait for save sync to finish.")
            lease.use {
                LegacySafeSaveAccess.requireOwner(context)
                val owner = GemRatingLocalStore.open(context).session.profileId
                val targets = restoreTargets(context, binding, games, manifest, owner, preview.destinationId)
                if (existingSaveFingerprints(targets.map { it.file }) != preview.existingFiles) {
                    throw RestoreRefused(
                        "The destination changed. Open the backup again to review what will be replaced.",
                    )
                }
                val replacements =
                    targets.map { target ->
                        val artifact = target.artifact
                        val source = File(extracted, artifact.path)
                        if (preview.destinationId != null && artifact.saveKind == CartSaveArchive.Kind.GAME_SAVE) {
                            val native = NativeSaveTarget.entries.firstOrNull { it.systemId == target.game.systemId }
                            if (native == null || !native.validates(source) ||
                                (
                                    native.requiresExistingSize &&
                                        (!target.file.isFile || target.file.length() != source.length())
                                )
                            ) {
                                throw RestoreRefused("The save does not match the destination's native format.")
                            }
                        }
                        if (preview.destinationId != null &&
                            target.engineId == "shared" &&
                            artifact.saveKind == CartSaveArchive.Kind.GAME_SAVE &&
                            artifact.relativePath == "sram"
                        ) {
                            binding.requireInstalledCartridge(target.game)
                            if (binding.newSharedBatteryDestination(target.game) == target.file) {
                                check(
                                    binding.nativeSharedBatteryDestination(target.game) == target.file &&
                                        !target.file.exists(),
                                ) {
                                    "Save binding changed. Review the backup again."
                                }
                            }
                        }
                        if (artifact.saveKind == CartSaveArchive.Kind.MEMORY_CARD) {
                            val isValid =
                                if (target.engineId == Armsx2FileCards.ENGINE_ID) {
                                    Armsx2FileCards.isFormattedCard(source)
                                } else {
                                    source.length() == PlayStationMemoryCard.SIZE.toLong() &&
                                        PlayStationMemoryCard.isRawCard(source.readBytes())
                                }
                            if (!isValid) throw RestoreRefused("The memory card image is invalid for this engine.")
                        }
                        if (artifact.saveKind == CartSaveArchive.Kind.MANUAL_STATE ||
                            artifact.saveKind == CartSaveArchive.Kind.AUTOSAVE
                        ) {
                            validateStateSize(source)
                        }
                        BoundSaveRestore.Replacement(target.file, source, artifact)
                    }
                BoundSaveRestore(context).restore(replacements)
            }
        } finally {
            extracted.deleteRecursively()
        }
    } finally {
        archive.delete()
    }
}

private data class RestoreTarget(
    val game: Game,
    val file: File,
    val artifact: CartSaveArchive.Artifact,
    val engineId: String,
)

/** Both calls run under the save-storage lease, so preview approval applies to the same bytes. */
internal fun existingSaveFingerprints(destinations: List<File>): Map<File, String> =
    destinations.distinct().mapNotNull { file ->
        if (file.absoluteFile != file.canonicalFile || (file.exists() && !file.isFile)) {
            throw RestoreRefused("A save destination is no longer a regular file.")
        }
        if (file.isFile) file to ModFiles.sha256(file) else null
    }.toMap()

internal fun isNewSharedBatteryAssignment(group: CartSaveArchive.Group): Boolean =
    group.engineId == "shared" && group.nativeUserRef == null &&
        group.artifacts.singleOrNull()?.let {
            it.saveKind == CartSaveArchive.Kind.GAME_SAVE && it.relativePath == "sram" && it.slot == null
        } == true

internal fun isNewGbaAssignment(group: CartSaveArchive.Group): Boolean =
    group.platformId == SystemID.GBA.dbname && isNewSharedBatteryAssignment(group)

internal fun supportsManualArchiveAssignment(group: CartSaveArchive.Group): Boolean =
    group.nativeUserRef == null && group.artifacts.isNotEmpty() &&
        group.artifacts.all {
            it.saveKind == CartSaveArchive.Kind.GAME_SAVE ||
                it.saveKind == CartSaveArchive.Kind.MEMORY_CARD ||
                it.saveKind == CartSaveArchive.Kind.VMU
        }

private fun groupsForRestore(
    manifest: CartSaveArchive.Manifest,
    destinationId: String?,
): List<CartSaveArchive.Group> =
    if (destinationId == null) {
        manifest.saveGroups
    } else {
        listOfNotNull(manifest.saveGroups.singleOrNull(::supportsManualArchiveAssignment))
    }

private fun restoreTargets(
    context: Context,
    binding: CartridgeSaveBinding,
    games: List<Game>,
    manifest: CartSaveArchive.Manifest,
    owner: String,
    destinationId: String? = null,
): List<RestoreTarget> {
    val groups = groupsForRestore(manifest, destinationId)
    if (groups.isEmpty()) {
        throw RestoreRefused("Manual assignment requires exactly one portable save group.")
    }
    return groups.flatMap { group ->
        if (destinationId == null && (group.ownerId != owner || manifest.source.player?.id != owner)) {
            throw UnmatchedBackupTarget("This backup belongs to a different local player.")
        }
        val gameId = destinationId ?: group.linkedCartridgeIds.singleOrNull()
        val game =
            games.singleOrNull { it.cartridgeId == gameId && it.systemId == group.platformId }
                ?: throw UnmatchedBackupTarget("A cartridge in this backup has no exact local match.")
        val portableBattery =
            group.artifacts.all { it.saveKind == CartSaveArchive.Kind.GAME_SAVE } &&
                group.engineVersion.matches(Regex("cartdeck-[0-9]+/state-protocol-null"))
        if (destinationId != null && portableBattery && isNewSharedBatteryAssignment(group)) {
            binding.newSharedBatteryDestination(game)?.let { file ->
                return@flatMap listOf(RestoreTarget(game, file, group.artifacts.single(), group.engineId))
            }
        }
        val destination =
            files(context, binding, game, includeMissing = true).singleOrNull {
                it.engineId == group.engineId &&
                    (portableBattery || compatibility(it, group.artifacts) == group.engineVersion)
            } ?: if (destinationId != null) {
                throw RestoreRefused("This cartridge has no compatible save binding.")
            } else {
                throw UnmatchedBackupTarget("No compatible save binding.")
            }
        val archivedNames = group.artifacts.map { it.relativePath }.toSet()
        val archivedSlots = group.artifacts.mapNotNull { it.slot }.toSet()
        if (destination.files.any {
                it.slot in archivedSlots && it.file.exists() && it.logicalName !in archivedNames
            }
        ) {
            throw RestoreRefused("The backup lacks an existing sidecar for a selected save slot.")
        }
        group.artifacts.map { artifact ->
            val target =
                destination.files.singleOrNull {
                    it.logicalName == artifact.relativePath && it.kind == artifact.saveKind &&
                        it.slot == artifact.slot
                } ?: throw RestoreRefused("A backup file has no safe destination.")
            RestoreTarget(game, target.file, artifact, destination.engineId)
        }
    }
}

private fun validateStateSize(source: File) {
    val limit = 128L * 1024 * 1024
    if (source.length() !in 1L..limit) throw RestoreRefused("The save state exceeds the import size limit.")
    source.inputStream().buffered().use { input ->
        input.mark(2)
        val gzip = input.read() == 0x1f && input.read() == 0x8b
        input.reset()
        if (gzip) {
            java.util.zip.GZIPInputStream(input).use { stream ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > limit) throw RestoreRefused("The unpacked save state exceeds the import size limit.")
                }
            }
        }
    }
}

/** Supported native formats are deliberately explicit; no conversion or format guessing. */
internal enum class NativeSaveTarget(
    val systemId: String,
    val formatId: String,
    val label: String,
    val limit: Long,
) {
    GBA(SystemID.GBA.dbname, "gba-raw-battery", "GBA battery save", 128L * 1024),
    GB(SystemID.GB.dbname, "gb-existing-sram", "Game Boy raw save RAM", 32L * 1024 * 1024),
    GBC(SystemID.GBC.dbname, "gbc-existing-sram", "Game Boy Color raw save RAM", 32L * 1024 * 1024),
    NES(SystemID.NES.dbname, "nes-existing-sram", "NES raw save RAM", 32L * 1024 * 1024),
    SNES(SystemID.SNES.dbname, "snes-existing-sram", "SNES raw save RAM", 32L * 1024 * 1024),
    GENESIS(SystemID.GENESIS.dbname, "md-existing-sram", "Mega Drive raw save RAM", 32L * 1024 * 1024),
    SMS(SystemID.SMS.dbname, "sms-existing-sram", "Master System raw save RAM", 32L * 1024 * 1024),
    GG(SystemID.GG.dbname, "gg-existing-sram", "Game Gear raw save RAM", 32L * 1024 * 1024),
    NGP(SystemID.NGP.dbname, "ngp-existing-sram", "Neo Geo Pocket raw save RAM", 32L * 1024 * 1024),
    NGC(SystemID.NGC.dbname, "ngc-existing-sram", "Neo Geo Pocket Color raw save RAM", 32L * 1024 * 1024),
    WS(SystemID.WS.dbname, "ws-existing-sram", "WonderSwan raw save RAM", 32L * 1024 * 1024),
    WSC(SystemID.WSC.dbname, "wsc-existing-sram", "WonderSwan Color raw save RAM", 32L * 1024 * 1024),
    PC_ENGINE(SystemID.PC_ENGINE.dbname, "pce-existing-sram", "PC Engine raw save RAM", 32L * 1024 * 1024),
    SEGACD(SystemID.SEGACD.dbname, "scd-existing-sram", "Sega CD raw save RAM", 32L * 1024 * 1024),
    N64(SystemID.N64.dbname, "n64-existing-sram", "Nintendo 64 raw save RAM", 32L * 1024 * 1024),
    NDS(SystemID.NDS.dbname, "nds-existing-sram", "Nintendo DS melonDS raw save", 32L * 1024 * 1024),
    ATARI2600(SystemID.ATARI2600.dbname, "atari2600-existing-sram", "Atari 2600 bound save RAM", 32L * 1024 * 1024),
    ATARI7800(SystemID.ATARI7800.dbname, "atari7800-existing-sram", "Atari 7800 bound save RAM", 32L * 1024 * 1024),
    LYNX(SystemID.LYNX.dbname, "lynx-existing-sram", "Atari Lynx bound save RAM", 32L * 1024 * 1024),
    FBNEO(SystemID.FBNEO.dbname, "fbneo-existing-sram", "FinalBurn Neo bound save RAM", 32L * 1024 * 1024),
    MAME2003PLUS(
        SystemID.MAME2003PLUS.dbname,
        "mame2003plus-existing-sram",
        "MAME 2003 Plus bound save RAM",
        32L * 1024 * 1024,
    ),
    PS1_STANDARD(SystemID.PSX.dbname, "ps1-raw-pcsx", "PS1 PCSX card", 128L * 1024),
    PS1_MODERN(SystemID.PSX.dbname, "ps1-raw-modern", "PS1 PCSX Modern card", 128L * 1024),
    PS2_SLOT1(SystemID.PLAYSTATION_2.dbname, "ps2-raw-armsx2-slot1", "PS2 ARMSX2 card 1", 64L * 1024 * 528 * 2),
    PS2_SLOT2(SystemID.PLAYSTATION_2.dbname, "ps2-raw-armsx2-slot2", "PS2 ARMSX2 card 2", 64L * 1024 * 528 * 2),
    ;

    fun validates(file: File): Boolean =
        when (this) {
            GBA -> file.length() in setOf(512L, 8192L, 32768L, 65536L, 131072L)
            PS1_STANDARD, PS1_MODERN ->
                file.length() == PlayStationMemoryCard.SIZE.toLong() &&
                    PlayStationMemoryCard.isRawCard(file.readBytes())
            PS2_SLOT1, PS2_SLOT2 -> Armsx2FileCards.isFormattedCard(file)
            else -> file.isFile && file.length() in 1..limit
        }

    val requiresExistingSize: Boolean get() = formatId.endsWith("-existing-sram")

    suspend fun destination(
        context: Context,
        binding: CartridgeSaveBinding,
        game: Game,
    ): File {
        require(game.systemId == systemId)
        binding.requireInstalledCartridge(game)
        return when (this) {
            GBA -> binding.nativeGbaBatteryFile(game)
            PS1_STANDARD, PS1_MODERN -> binding.nativePs1CardFile(game, this == PS1_MODERN)
            PS2_SLOT1, PS2_SLOT2 -> {
                val name = if (this == PS2_SLOT1) "Mcd001.ps2" else "Mcd002.ps2"
                checkNotNull(
                    Armsx2FileCards.discover(context.filesDir, game.cartridgeId, includeMissing = true)
                        .singleOrNull { it.name == name },
                ) { "ARMSX2 card slot unavailable; initialise this cartridge in ARMSX2 first" }
            }
            else -> binding.nativeSharedBatteryFile(game, SystemID.entries.single { it.dbname == systemId })
        }
    }
}

internal data class NativeSaveInspection(
    val compatible: Boolean,
    val sourceBytes: Long,
    val destinationName: String,
    val existingBytes: Long?,
    val refusalReason: String? = null,
    val requiresExistingSaveHint: Boolean = false,
)

internal data class NativeImportCommitResult(
    val bytesWritten: Long,
    val sha256: String,
    val destinationName: String,
    val replacedExisting: Boolean,
    val historyRecorded: Boolean,
    val importId: String,
)

internal suspend fun inspectNativeCandidate(
    context: Context,
    binding: CartridgeSaveBinding,
    game: Game,
    uri: Uri,
    target: NativeSaveTarget,
): NativeSaveInspection {
    val stage = File.createTempFile("native-inspect-", ".tmp", context.cacheDir.canonicalFile)
    try {
        val stream =
            context.contentResolver.openInputStream(uri)
                ?: return NativeSaveInspection(
                    compatible = false,
                    sourceBytes = 0L,
                    destinationName = target.label,
                    existingBytes = null,
                    refusalReason = "Storage provider refused read access to the selected file.",
                )
        stream.use { ModFiles.copyBounded(it, stage, target.limit) }
        val bytes = stage.length()
        if (!target.validates(stage)) {
            val detail =
                when (target) {
                    NativeSaveTarget.GBA ->
                        "File is $bytes bytes; GBA battery saves must be 512 B, 8 KB, 32 KB, 64 KB or 128 KB."
                    NativeSaveTarget.PS1_STANDARD, NativeSaveTarget.PS1_MODERN ->
                        "File is $bytes bytes; PS1 memory cards must be a valid 128 KB raw card."
                    NativeSaveTarget.PS2_SLOT1, NativeSaveTarget.PS2_SLOT2 ->
                        "Selected file is not a valid formatted PS2 ARMSX2 memory card."
                    else -> "File is $bytes bytes and does not match ${target.label} format requirements."
                }
            return NativeSaveInspection(
                compatible = false,
                sourceBytes = bytes,
                destinationName = target.label,
                existingBytes = null,
                refusalReason = detail,
            )
        }
        val destination =
            runCatching { target.destination(context, binding, game) }.getOrElse { error ->
                return NativeSaveInspection(
                    compatible = false,
                    sourceBytes = bytes,
                    destinationName = target.label,
                    existingBytes = null,
                    refusalReason = error.message ?: "Cartridge save destination is unavailable.",
                )
            }
        val existingBytes = if (destination.isFile) destination.length() else null
        if (target.requiresExistingSize && (existingBytes == null || existingBytes != bytes)) {
            val detail =
                if (existingBytes == null) {
                    "${target.label} requires an existing save created by this core first " +
                        "(selected file is $bytes bytes)."
                } else {
                    "Selected file is $bytes bytes, but existing save is $existingBytes bytes " +
                        "(${target.label} requires matching size)."
                }
            return NativeSaveInspection(
                compatible = false,
                sourceBytes = bytes,
                destinationName = destination.name,
                existingBytes = existingBytes,
                refusalReason = detail,
                requiresExistingSaveHint = existingBytes == null,
            )
        }
        return NativeSaveInspection(
            compatible = true,
            sourceBytes = bytes,
            destinationName = destination.name,
            existingBytes = existingBytes,
        )
    } catch (error: Exception) {
        return NativeSaveInspection(
            compatible = false,
            sourceBytes = 0L,
            destinationName = target.label,
            existingBytes = null,
            refusalReason = error.message ?: "Selected save file could not be read.",
        )
    } finally {
        stage.delete()
    }
}

internal suspend fun importNativeSave(
    context: Context,
    binding: CartridgeSaveBinding,
    game: Game,
    uri: Uri,
    approvedOwner: String?,
    target: NativeSaveTarget,
): NativeImportCommitResult =
    withContext(Dispatchers.IO) {
        require(!PlayerProfile.MULTI_PLAYER_ENABLED) { "Authenticated profile save routing is not active" }
        require(game.systemId == target.systemId)
        val stage = File.createTempFile("native-save-", ".tmp", context.cacheDir.canonicalFile)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                ModFiles.copyBounded(it, stage, target.limit)
            }
            require(target.validates(stage)) { "Unsupported or invalid native save format" }
            val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
            lease.use {
                LegacySafeSaveAccess.requireOwner(context)
                val owner = PlayerProfile.LEGACY_OWNER_ID
                require(owner == approvedOwner) {
                    "Player changed or native import is not enabled for this profile"
                }
                check(!BoundSaveRestore.recoveryPending(context)) { "Complete SafeSave recovery first" }
                val destination = target.destination(context, binding, game)
                val hadExisting = destination.isFile
                if (target.requiresExistingSize) {
                    require(hadExisting && destination.length() == stage.length()) {
                        "This format requires a previously written save of identical length from the same core"
                    }
                }
                val kind =
                    if (target == NativeSaveTarget.GBA || target.requiresExistingSize) {
                        CartSaveArchive.Kind.GAME_SAVE
                    } else {
                        CartSaveArchive.Kind.MEMORY_CARD
                    }
                val artifact = CartSaveArchive.artifact(kind, stage, "sram", null)
                val importId = UUID.randomUUID().toString()
                BoundSaveRestore(context).restore(
                    listOf(BoundSaveRestore.Replacement(destination, stage, artifact)),
                    transactionId = importId,
                )
                val historyRecorded =
                    runCatching {
                        val database = SafeSaveDatabase.create(context.applicationContext)
                        try {
                            RoomSafeSaveIndex(database.safeSaveDao()).registerImport(
                                SafeSaveImportRecord(
                                    importId = importId,
                                    cartridgeUuid = game.cartridgeId,
                                    fileName = target.label,
                                    formatId = target.formatId,
                                    outcome = "COMMITTED",
                                    completedAt = System.currentTimeMillis(),
                                    safetySnapshotId = null,
                                    candidateSha256 = artifact.sha256,
                                    targetProfileId = owner,
                                ),
                            )
                        } finally {
                            database.close()
                        }
                    }.isSuccess
                NativeImportCommitResult(
                    bytesWritten = artifact.byteLength,
                    sha256 = artifact.sha256,
                    destinationName = destination.name,
                    replacedExisting = hadExisting,
                    historyRecorded = historyRecorded,
                    importId = importId,
                )
            }
        } finally {
            stage.delete()
        }
    }

private fun importPlayGroup(
    context: Context,
    uri: Uri,
    slot: Int,
    group: String,
): Int {
    require(!PlayerProfile.MULTI_PLAYER_ENABLED)
    val stage = File.createTempFile("play-card-", ".zip", context.cacheDir.canonicalFile)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use {
            ModFiles.copyBounded(it, stage, PlayFolderCards.MAX_ARCHIVE_BYTES)
        }
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
        return lease.use {
            LegacySafeSaveAccess.requireOwner(context)
            PlayFolderCards.importGroup(context, stage, slot, group)
        }
    } finally {
        stage.delete()
    }
}

/** Reuse the actual import format validators; a matching raw length remains advisory. */
private fun nativeImportCandidates(
    context: Context,
    uri: Uri,
): Set<NativeSaveTarget> {
    val stage = File.createTempFile("native-review-", ".tmp", context.cacheDir.canonicalFile)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use {
            ModFiles.copyBounded(it, stage, NativeSaveTarget.entries.maxOf { target -> target.limit })
        }
        val candidates = NativeSaveTarget.entries.filter { stage.length() <= it.limit && it.validates(stage) }
        val cards = candidates.filter { !it.requiresExistingSize && it != NativeSaveTarget.GBA }
        return (cards.ifEmpty { candidates }).toSet()
    } finally {
        stage.delete()
    }
}
