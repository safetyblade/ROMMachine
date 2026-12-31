package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.saves.BackupLibrary
import com.swordfish.lemuroid.app.shared.saves.BackupLibraryScreen
import com.swordfish.lemuroid.app.shared.saves.ImportHistoryScreen
import com.swordfish.lemuroid.app.shared.saves.RestoreFlow
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowEvent
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowState
import com.swordfish.lemuroid.app.shared.saves.RestorePlanner
import com.swordfish.lemuroid.app.shared.saves.RestorePlannerScreen
import com.swordfish.lemuroid.app.shared.saves.SafeSaveHostAdapter
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** B3-10 real recorded inventory; never replace the existing archive import/export route. */
@Composable
internal fun SafeSaveRecordedLibrary(
    games: List<Game>,
    binding: CartridgeSaveBinding,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val approveCommit = LocalSaveCommit.current
    val ids = remember(games) { games.map { it.cartridgeId }.toSet() }
    var library by remember(ids) { mutableStateOf<BackupLibrary?>(null) }
    var failed by remember(ids) { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<RestoreFlowState?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var captureGame by remember { mutableStateOf<Game?>(null) }
    var groupName by remember { mutableStateOf("") }
    var chooseGame by remember { mutableStateOf(false) }
    var nativeRollbackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingRollback by remember { mutableStateOf<String?>(null) }

    fun back() {
        if (busy) return
        when {
            plan != null -> plan = null
            history -> history = false
            else -> onBack()
        }
    }

    BackHandler { back() }
    CartdeckSafeSaveTheme {
        val palette = LocalSafeSavePalette.current
        if (!LegacySafeSaveAccess.permitted(context)) {
            androidx.compose.material3.Surface(
                modifier = modifier,
                color = palette.backdrop,
                contentColor = palette.creamInk,
            ) {
                Column(Modifier.padding(16.dp)) {
                    SafeSaveBrandCard {
                        Text("A verified profile session is required to access this library.")
                        TextButton(onClick = onBack) { Text("Back") }
                    }
                }
            }
            return@CartdeckSafeSaveTheme
        }

        var unifiedSummary by remember(ids) {
            mutableStateOf<com.swordfish.lemuroid.app.shared.saves.UnifiedSaveSummary?>(null)
        }
        var showUnifiedInventory by remember { mutableStateOf(false) }

        LaunchedEffect(ids, revision) {
            failed = false
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        checkLegacySafeSaveOwner(context)
                        val database = SafeSaveDatabase.create(context.applicationContext)
                        val loadedLibrary =
                            try {
                                SafeSaveHostAdapter(RoomSafeSaveIndex(database.safeSaveDao()))
                                    .loadLegacy(ids, PlayerProfile.LEGACY_OWNER_ID)
                            } finally {
                                database.close()
                            }
                        val unified =
                            com.swordfish.lemuroid.app.shared.saves.UnifiedSaveInventoryService.collect(
                                context = context,
                                binding = binding,
                                games = games,
                                ownerProfileId = PlayerProfile.LEGACY_OWNER_ID,
                            )
                        loadedLibrary to unified
                    }
                }
            result.onSuccess { (loadedLibrary, unified) ->
                library = loadedLibrary
                unifiedSummary = unified
            }.onFailure { failed = true }
        }

        if (chooseGame) {
            AlertDialog(
                onDismissRequest = { chooseGame = false },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Choose PSP cartridge") },
                text = {
                    androidx.compose.foundation.lazy.LazyColumn {
                        val candidates = games.filter { it.systemId == SystemID.PSP.dbname }
                        items(candidates.size) { i ->
                            val game = candidates[i]
                            TextButton(onClick = {
                                captureGame = game
                                groupName = ""
                                chooseGame = false
                            }) { Text(game.title) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { chooseGame = false }) { Text("Cancel") } },
            )
        }
        captureGame?.let { game ->
            AlertDialog(
                onDismissRequest = { captureGame = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Capture PSP savedata") },
                text = {
                    Column {
                        Text("Cartridge: ${game.title}")
                        Text("Enter the exact PSP/SAVEDATA directory name belonging to this cartridge. Do not guess.")
                        OutlinedTextField(
                            value = groupName,
                            onValueChange = { groupName = it.take(64) },
                            label = { Text("Savedata group") },
                            singleLine = true,
                        )
                        Text(
                            "This explicitly associates the group with this cartridge. " +
                                "Existing live saves are untouched.",
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = groupName.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")),
                        onClick = {
                            val group = groupName
                            captureGame = null
                            busy = true
                            scope.launch {
                                val result =
                                    withContext(Dispatchers.IO) {
                                        runCatching { capturePspSnapshot(context, game, group) }
                                    }
                                message =
                                    result.fold(
                                        { "PSP snapshot captured and checksum verified." },
                                        { "Capture refused: ${it.message ?: "storage unavailable"}" },
                                    )
                                revision++
                                busy = false
                            }
                        },
                    ) { Text("Confirm association and capture") }
                },
                dismissButton = { TextButton(onClick = { captureGame = null }) { Text("Cancel") } },
            )
        }

        var groupHistory by remember { mutableStateOf<List<BoundSaveRestore.NativeHistory>>(emptyList()) }
        var pendingGroupRollback by remember { mutableStateOf<BoundSaveRestore.NativeHistory?>(null) }
        LaunchedEffect(history, revision) {
            groupHistory = emptyList()
            if (history) {
                groupHistory =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            checkLegacySafeSaveOwner(context)
                            val lease = checkNotNull(SaveStorageLease.acquire(context))
                            lease.use {
                                checkLegacySafeSaveOwner(context)
                                BoundSaveRestore(context).nativeHistory(PlayerProfile.LEGACY_OWNER_ID)
                            }
                        }.getOrDefault(emptyList())
                    }
            }
        }
        pendingGroupRollback?.let { transaction ->
            AlertDialog(
                onDismissRequest = { pendingGroupRollback = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Undo native save-group import?") },
                text = {
                    Text(
                        "Restore the retained originals for ${transaction.receipt.family}. " +
                            "This is refused if any live file, owner or group membership changed.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingGroupRollback = null
                        busy = true
                        scope.launch {
                            if (!approveCommit()) {
                                message = "Manager approval required. No changes made."
                                busy = false
                                return@launch
                            }
                            val result =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        val lease = checkNotNull(SaveStorageLease.acquire(context))
                                        lease.use {
                                            checkLegacySafeSaveOwner(context)
                                            BoundSaveRestore(context).rollbackNative(
                                                transaction.transactionId,
                                                PlayerProfile.LEGACY_OWNER_ID,
                                            )
                                        }
                                    }
                                }
                            message =
                                result.fold(
                                    { "Original native save group restored." },
                                    { "Rollback refused: ${it.message ?: "storage unavailable"}" },
                                )
                            revision++
                            busy = false
                        }
                    }) { Text("Undo import") }
                },
                dismissButton = { TextButton(onClick = { pendingGroupRollback = null }) { Text("Cancel") } },
            )
        }

        LaunchedEffect(history, revision, ids) {
            nativeRollbackIds = emptySet()
            if (history) {
                nativeRollbackIds =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            withNativeHistory(context, games, binding) { _, restore, records ->
                                records.filter { (record, target, game) ->
                                    runCatching {
                                        val destination = target.destination(context, binding, game)
                                        restore.canRollbackCommitted(
                                            record.importId,
                                            destination,
                                            record.candidateSha256,
                                        )
                                    }.getOrDefault(false)
                                }.map { it.first.importId }.toSet()
                            }
                        }.getOrDefault(emptySet())
                    }
            }
        }
        pendingRollback?.let { importId ->
            AlertDialog(
                onDismissRequest = { pendingRollback = null },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Undo native save import?") },
                text = {
                    Text(
                        "Restore the original save or remove the imported file if none existed before. " +
                            "New progress is protected.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingRollback = null
                        busy = true
                        scope.launch {
                            if (!approveCommit()) {
                                message = "Manager approval required. No changes made."
                                busy = false
                                return@launch
                            }
                            val result =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        withNativeHistory(context, games, binding) { index, restore, records ->
                                            val (record, target, game) =
                                                records.single { it.first.importId == importId }
                                            val destination = target.destination(context, binding, game)
                                            restore.rollbackCommitted(importId, destination, record.candidateSha256)
                                            index.registerImport(record.copy(outcome = "ROLLED_BACK"))
                                        }
                                    }
                                }
                            message =
                                result.fold(
                                    { "Original native save restored; import rolled back." },
                                    {
                                        "Rollback refused or history update failed: " +
                                            (it.message ?: "storage unavailable")
                                    },
                                )
                            revision++
                            busy = false
                        }
                    }) { Text("Undo import") }
                },
                dismissButton = { TextButton(onClick = { pendingRollback = null }) { Text("Cancel") } },
            )
        }

        androidx.compose.material3.Surface(
            modifier = modifier,
            color = palette.backdrop,
            contentColor = palette.creamInk,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                message?.let { SafeSaveStatusBanner(it) }
                if (busy) SafeSaveStatusBanner("SafeSave operation in progress…")
                val current = library
                val currentPlan = plan
                when {
                    failed -> {
                        SafeSaveBrandCard {
                            Text("Recorded backups could not be read. Existing archive tools remain available.")
                            TextButton(onClick = onBack) { Text("Back") }
                        }
                    }
                    current == null -> {
                        SafeSaveBrandCard {
                            Text("Loading recorded backups…")
                            TextButton(onClick = onBack) { Text("Back") }
                        }
                    }
                    currentPlan != null ->
                        RestorePlannerScreen(
                            flowState = currentPlan,
                            onConfirmPlan = {
                                val chosen = currentPlan as? RestoreFlowState.BackupChosen
                                val game = games.firstOrNull { it.cartridgeId == chosen?.plan?.backup?.cartridgeId }
                                if (!busy && chosen != null && game != null && game.systemId == SystemID.PSP.dbname) {
                                    busy = true
                                    scope.launch {
                                        if (!approveCommit()) {
                                            message = "Manager approval required. No changes made."
                                            busy = false
                                            return@launch
                                        }
                                        val result =
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    restorePspSnapshot(
                                                        context,
                                                        game,
                                                        chosen.plan.backup.backupId,
                                                    )
                                                }
                                            }
                                        message =
                                            result.fold(
                                                {
                                                    "PSP files restored and verified. " +
                                                        "Open the game to confirm guest progress."
                                                },
                                                { "Restore refused: ${it.message ?: "storage unavailable"}" },
                                            )
                                        plan = null
                                        revision++
                                        busy = false
                                    }
                                }
                            },
                            onCancel = { if (!busy) plan = null },
                            onSupportRequested = { context.startActivity(SupportActivity.intent(context)) },
                            commitAvailable =
                                !busy && currentPlan is RestoreFlowState.BackupChosen &&
                                    games.any {
                                        it.cartridgeId == currentPlan.plan.backup.cartridgeId &&
                                            it.systemId == SystemID.PSP.dbname
                                    },
                        )
                    history -> {
                        if (groupHistory.isNotEmpty()) {
                            SafeSaveBrandCard {
                                Text(
                                    "Native storage import history",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                    color = palette.goldAccent,
                                )
                                androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false)) {
                                    items(groupHistory.size) { index ->
                                        val transaction = groupHistory[index]
                                        Text("${transaction.receipt.family} · ${transaction.receipt.relativePath}")
                                        TextButton(
                                            enabled = transaction.rollbackAvailable && !busy,
                                            onClick = { pendingGroupRollback = transaction },
                                        ) {
                                            Text(
                                                if (transaction.rollbackAvailable) {
                                                    "Undo import"
                                                } else {
                                                    "Rollback unavailable"
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        ImportHistoryScreen(
                            history =
                                current.importHistory().map { entry ->
                                    entry.copy(rollbackAvailable = entry.record.importId in nativeRollbackIds)
                                },
                            onRollbackRequested = { if (!busy) pendingRollback = it.record.importId },
                            onBack = { if (!busy) history = false },
                            commitAvailable = !busy,
                        )
                    }
                    else -> {
                        Text(
                            "CARTDECK · BACKUP LIBRARY",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = palette.goldAccent,
                        )
                        Text(
                            "Recorded console snapshots. " +
                                "Portable .cartsave archives remain in the main Save Centre.",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = palette.mutedInk,
                        )
                        unifiedSummary?.let { summary ->
                            val sizeText =
                                com.swordfish.lemuroid.app.shared.cartvault.ByteFormat.format(summary.totalBytes)
                            SafeSaveBrandCard {
                                Text(
                                    "Unified save inventory (${summary.records.size} items · $sizeText)",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                    color = palette.goldAccent,
                                )
                                Text(
                                    "${summary.batteryCount} battery · ${summary.stateCount} states · " +
                                        "${summary.memoryCardCount} cards · ${summary.nativeStorageCount} native",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = palette.creamInk,
                                )
                                TextButton(
                                    enabled = !busy,
                                    onClick = { showUnifiedInventory = !showUnifiedInventory },
                                ) {
                                    Text(
                                        if (showUnifiedInventory) {
                                            "Hide unified inventory"
                                        } else {
                                            "Show unified inventory"
                                        },
                                    )
                                }
                                if (showUnifiedInventory) {
                                    androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false)) {
                                        items(summary.records.size) { idx ->
                                            val item = summary.records[idx]
                                            val itemBytes =
                                                com.swordfish.lemuroid.app.shared.cartvault.ByteFormat.format(
                                                    item.sizeBytes,
                                                )
                                            val portLabel =
                                                if (item.portable) "Portable" else item.engineCompatibility
                                            Text(
                                                "${item.gameTitle} · ${item.consoleId.uppercase()} · " +
                                                    "${item.saveKind.label} · ${item.integrity.label} · " +
                                                    "$portLabel · $itemBytes",
                                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        androidx.compose.foundation.layout.Row(
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            SafeSaveSecondaryButton(
                                label = "Import history",
                                onClick = { history = true },
                                enabled = !busy,
                            )
                            if (games.any { it.systemId == SystemID.PSP.dbname }) {
                                SafeSavePrimaryButton(
                                    label = "Capture PSP savedata",
                                    onClick = { chooseGame = true },
                                    enabled = !busy,
                                )
                            }
                        }
                        BackupLibraryScreen(
                            library = current,
                            onSelectBackup = { backup ->
                                if (!busy) {
                                    plan =
                                        RestoreFlow().dispatch(
                                            RestoreFlowEvent.ChooseBackup(
                                                RestorePlanner().plan(current, backup.backupId),
                                            ),
                                        )
                                }
                            },
                            onBack = { back() },
                        )
                    }
                }
            }
        }
    }
}

/** Until authenticated multi-player routing is active, never open another owner's native store. */
private fun checkLegacySafeSaveOwner(context: Context) {
    LegacySafeSaveAccess.requireOwner(context)
}

private fun <T> withPspStore(
    context: Context,
    game: Game,
    action: (RoomSafeSaveIndex, SafeSaveStore, File, String) -> T,
): T {
    require(game.systemId == SystemID.PSP.dbname)
    val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
    return lease.use {
        checkLegacySafeSaveOwner(context)
        check(!BoundSaveRestore.recoveryPending(context)) { "Complete SafeSave recovery first" }
        val engine =
            NativeEngineRegistry.engines(GameSystem.findById(SystemID.PSP.dbname))
                .single { it.id == PspSavedataAdapter.ENGINE_ID }
        val version =
            checkNotNull(NativeEngineRegistry.version(context, engine)) {
                "PPSSPP Modern engine provenance is unavailable"
            }
        val owner = File(DirectoriesManager(context).getSavesDirectory(), "engines/${engine.id}").canonicalFile
        val root = if (PspEdition.installation(context, game) != null) PspEdition.stick(context, game, owner) else owner
        val snapshots = File(context.noBackupFilesDir, "safesave/psp-snapshots").canonicalFile
        check(snapshots.isDirectory || snapshots.mkdirs()) { "Cannot create SafeSave snapshot storage" }
        val database = SafeSaveDatabase.create(context.applicationContext)
        try {
            val index = RoomSafeSaveIndex(database.safeSaveDao())
            action(index, SafeSaveStore(index, snapshots), root, version)
        } finally {
            database.close()
        }
    }
}

private fun capturePspSnapshot(
    context: Context,
    game: Game,
    group: String,
) = withPspStore(context, game) { _, store, root, version ->
    store.capture(root, group, game.cartridgeId, version, engineQuiesced = true)
}

private fun restorePspSnapshot(
    context: Context,
    game: Game,
    backupId: String,
) = withPspStore(context, game) { index, store, root, version ->
    val snapshot = checkNotNull(index.snapshot(backupId)) { "Backup no longer exists" }
    check(snapshot.cartridgeUuid == game.cartridgeId && snapshot.engineId == PspSavedataAdapter.ENGINE_ID)
    check(snapshot.engineVersion == version) { "Backup engine version differs from current engine" }
    require(snapshot.groupName.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")))
    val library = SafeSaveHostAdapter(index).loadLegacy(setOf(game.cartridgeId), PlayerProfile.LEGACY_OWNER_ID)
    val executor =
        com.swordfish.lemuroid.app.shared.saves.SafeSaveRestoreExecutor(
            store = store,
            index = index,
            adapters =
                mapOf(
                    PspSavedataAdapter.ENGINE_ID to
                        com.swordfish.lemuroid.app.shared.saves.SafeSaveRestoreAdapters.pspModern(store, root),
                ),
        )
    val actor =
        com.swordfish.lemuroid.app.shared.saves.SaveActor(
            profileId = PlayerProfile.LEGACY_OWNER_ID,
            role = com.swordfish.lemuroid.app.shared.saves.SaveActorRole.STANDARD,
        )
    val begun = executor.begin(library, backupId, actor, PlayerProfile.LEGACY_OWNER_ID)
    check(begun is com.swordfish.lemuroid.app.shared.saves.BeginRestoreResult.Started) {
        (begun as? com.swordfish.lemuroid.app.shared.saves.BeginRestoreResult.Refused)?.reason
            ?: "Restore could not be planned"
    }
    when (val outcome = executor.execute(begun.session, root, engineQuiesced = true)) {
        is com.swordfish.lemuroid.app.shared.saves.RestoreExecutionResult.AdapterCompleted -> {
            val state = outcome.state
            check(state is RestoreFlowState.Restored) {
                (state as? RestoreFlowState.ApplyFailed)?.adapterMessage
                    ?: "PSP savedata restore failed"
            }
        }
        is com.swordfish.lemuroid.app.shared.saves.RestoreExecutionResult.HostStepFailed -> error(outcome.reason)
        is com.swordfish.lemuroid.app.shared.saves.RestoreExecutionResult.ParkedAtNativeCommit ->
            error(outcome.missingCapability)
        is com.swordfish.lemuroid.app.shared.saves.RestoreExecutionResult.InvalidState ->
            error("Restore entered an unexpected state")
    }
}

private typealias NativeHistoryEntry = Triple<SafeSaveImportRecord, NativeSaveTarget, Game>

/** Re-read the authoritative history and acquire the storage fence for review and execution alike. */
private suspend fun <T> withNativeHistory(
    context: Context,
    games: List<Game>,
    binding: CartridgeSaveBinding,
    action: suspend (RoomSafeSaveIndex, BoundSaveRestore, List<NativeHistoryEntry>) -> T,
): T {
    val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
    return lease.use {
        checkLegacySafeSaveOwner(context)
        check(!BoundSaveRestore.recoveryPending(context))
        val database = SafeSaveDatabase.create(context.applicationContext)
        try {
            val index = RoomSafeSaveIndex(database.safeSaveDao())
            val records =
                index.imports().mapNotNull { record ->
                    if (record.outcome != "COMMITTED" || record.targetProfileId != PlayerProfile.LEGACY_OWNER_ID) {
                        return@mapNotNull null
                    }
                    val target =
                        NativeSaveTarget.entries.singleOrNull { it.formatId == record.formatId }
                            ?: return@mapNotNull null
                    val game =
                        games.singleOrNull { it.cartridgeId == record.cartridgeUuid && it.systemId == target.systemId }
                            ?: return@mapNotNull null
                    if (runCatching { binding.requireInstalledCartridge(game) }.isFailure) return@mapNotNull null
                    Triple(record, target, game)
                }
            action(index, BoundSaveRestore(context), records)
        } finally {
            database.close()
        }
    }
}
