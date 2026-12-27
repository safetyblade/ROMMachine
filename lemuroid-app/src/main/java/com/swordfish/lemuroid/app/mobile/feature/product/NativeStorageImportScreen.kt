package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.HollycastVmu
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.saves.safesave.VmuDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun NativeStorageImportScreen(
    games: List<Game>,
    binding: CartridgeSaveBinding,
    modifier: Modifier = Modifier,
    initialDocument: Uri? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val approveCommit = LocalSaveCommit.current
    val scope = rememberCoroutineScope()
    var family by remember { mutableStateOf<NativeStorageImports.Family?>(null) }
    var cartridge by remember { mutableStateOf<Game?>(null) }
    var targets by remember { mutableStateOf<List<NativeStorageImports.Target>?>(null) }
    var selected by remember { mutableStateOf<NativeStorageImports.Target?>(null) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var exportTarget by remember { mutableStateOf<NativeStorageImports.Target?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }

    fun back() {
        if (busy) return
        when {
            selected != null -> {
                selected = null
                uri = null
            }
            cartridge != null -> cartridge = null
            family != null -> family = null
            else -> onBack()
        }
    }

    BackHandler { back() }
    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            uri = it
            if (it == null) selected = null
        }
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val target = exportTarget
            exportTarget = null
            if (uri != null && target != null) {
                val game = cartridge
                busy = true
                scope.launch {
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching { exportExistingNative(context, binding, game, target, uri) }
                        }
                    message =
                        result.fold(
                            { verified ->
                                if (verified) {
                                    "Native backup written and verified."
                                } else {
                                    "Native backup written; no readback."
                                }
                            },
                            { "Native backup failed: ${it.message ?: "storage unavailable"}" },
                        )
                    busy = false
                }
            }
        }

    LaunchedEffect(family, cartridge, revision) {
        targets = null
        val kind = family ?: return@LaunchedEffect
        if (kind.requiresCartridge && cartridge == null) return@LaunchedEffect
        val id = cartridge?.cartridgeId
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    checkOwner(context)
                    NativeStorageImports.discover(context, kind, id)
                }
            }
        targets = result.getOrDefault(emptyList())
        result.onFailure { message = it.message ?: "Could not read native save storage" }
    }

    var latestReceipt by remember { mutableStateOf<SaveImportReceipt?>(null) }

    CartdeckSafeSaveTheme {
        val palette = LocalSafeSavePalette.current
        val target = selected
        val document = uri
        if (target != null && document != null) {
            val activePlayerLabel =
                remember(context) {
                    val identity =
                        com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(context)
                    if (identity.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.MANAGER &&
                        identity.profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
                    ) {
                        if (identity.displayName.equals("Owner", ignoreCase = true)) {
                            "Owner"
                        } else {
                            "${identity.displayName} (Owner)"
                        }
                    } else {
                        identity.displayName
                    }
                }
            AlertDialog(
                onDismissRequest = {
                    selected = null
                    uri = null
                },
                containerColor = palette.elevatedSurface,
                titleContentColor = palette.goldAccent,
                textContentColor = palette.creamInk,
                title = { Text("Replace selected native save?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Destination: ${target.relativePath}")
                        Text("Console family: ${target.family.label}")
                        cartridge?.let { Text("Game: ${it.title}") }
                        Text("Player: $activePlayerLabel")
                        Text(
                            if (target.family.directory) {
                                "Choose a ZIP of this exact existing group's complete file set, " +
                                    "without a wrapper folder."
                            } else {
                                "Choose a native file for this exact existing storage slot and game."
                            },
                        )
                        Text("Original files will be backed up before replacement. Other title groups stay untouched.")
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            val game = cartridge
                            selected = null
                            uri = null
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
                                            importExistingNative(context, binding, game, target, document)
                                        }
                                    }
                                latestReceipt =
                                    result.fold(
                                        { count ->
                                            SaveImportReceipt(
                                                outcome = SaveImportOutcome.IMPORTED_SUCCESSFULLY,
                                                gameTitle = game?.title ?: target.relativePath,
                                                consoleLabel = target.family.label,
                                                profileLabel = activePlayerLabel,
                                                saveType = "Native console storage",
                                                existingProgressStatus =
                                                    "Prior native save backed up before replacement",
                                                verificationDetail =
                                                    "$count native save file(s) committed and byte-verified",
                                                readyToLoadNote =
                                                    "File import succeeded. Launch the game to confirm in-game " +
                                                        "recognition.",
                                                nextActionNote =
                                                    "If needed, roll back from SafeSave Backup Library -> " +
                                                        "Import history.",
                                            )
                                        },
                                        { error ->
                                            SaveImportReceipt(
                                                outcome = SaveImportOutcome.COULD_NOT_BE_COMPLETED,
                                                gameTitle = game?.title ?: target.relativePath,
                                                consoleLabel = target.family.label,
                                                profileLabel = activePlayerLabel,
                                                saveType = "Native console storage",
                                                existingProgressStatus = "Existing save preserved unchanged",
                                                verificationDetail = error.message ?: "Invalid file or busy storage",
                                                readyToLoadNote =
                                                    "No live native save files were overwritten.",
                                            )
                                        },
                                    )
                                message = null
                                revision++
                                busy = false
                            }
                        },
                    ) { Text("Import after backup") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        selected = null
                        uri = null
                    }) { Text("Cancel") }
                },
            )
        }

        androidx.compose.material3.Surface(
            modifier = modifier,
            color = palette.backdrop,
            contentColor = palette.creamInk,
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(enabled = !busy, onClick = ::back) { Text("Back") }
                Text(
                    "CARTDECK · NATIVE CONSOLE STORAGE",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = palette.goldAccent,
                )
                Text(
                    "Native console storage",
                    style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                    color = palette.creamInk,
                )
                Text(
                    "Existing save groups only. Start the game and create native progress before importing.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = palette.mutedInk,
                )
                latestReceipt?.let { receipt ->
                    SafeSaveReceiptCard(
                        receipt = receipt,
                        onDismiss = { latestReceipt = null },
                    )
                }
                message?.let { SafeSaveStatusBanner(it) }
                if (busy) {
                    SafeSaveStatusBanner("SafeSave operation in progress…")
                    return@Column
                }
                val kind = family
                when {
                    kind == null -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                NativeStorageImports.Family.entries.filter {
                                    NativeGameSystems.ps3Active || it != NativeStorageImports.Family.PS3
                                },
                            ) { option ->
                                SafeSaveBrandCard {
                                    TextButton(onClick = {
                                        message = null
                                        latestReceipt = null
                                        family = option
                                    }) { Text(option.label) }
                                }
                            }
                        }
                    }
                    kind.requiresCartridge && cartridge == null -> {
                        val system = SystemID.WII_U
                        val candidates = games.filter { it.systemId == system.dbname }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(candidates, key = { it.cartridgeId }) { game ->
                                SafeSaveBrandCard {
                                    TextButton(onClick = { cartridge = game }) { Text(game.title) }
                                }
                            }
                        }
                        if (candidates.isEmpty()) {
                            SafeSaveBrandCard { Text("No matching cartridges available.") }
                        }
                    }
                    else -> {
                        Text(
                            kind.label,
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                            color = palette.goldAccent,
                        )
                        cartridge?.let { Text(it.title, color = palette.creamInk) }
                        val available = targets
                        when {
                            available == null -> Text("Finding existing native save targets…")
                            available.isEmpty() ->
                                SafeSaveBrandCard {
                                    Text("No recognised save targets. No new directory will be guessed.")
                                }
                            else -> {
                                val actions: @Composable (NativeStorageImports.Target) -> Unit = { item ->
                                    androidx.compose.foundation.layout.Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        TextButton(enabled = !busy, onClick = {
                                            selected = item
                                            if (initialDocument != null) {
                                                uri = initialDocument
                                            } else {
                                                open.launch(
                                                    arrayOf("application/zip", "application/octet-stream", "*/*"),
                                                )
                                            }
                                        }) { Text("Import here") }
                                        TextButton(enabled = !busy, onClick = {
                                            exportTarget = item
                                            val name = item.relativePath.substringAfterLast('/')
                                            export.launch(if (item.family.directory) "$name.zip" else name)
                                        }) { Text("Export target") }
                                    }
                                }
                                if (kind == NativeStorageImports.Family.DREAMCAST) {
                                    HollycastPanel(available, actions)
                                } else {
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(available) { item ->
                                            SafeSaveBrandCard {
                                                Text(item.relativePath, color = palette.creamInk)
                                                actions(item)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun checkOwner(context: Context) {
    LegacySafeSaveAccess.requireOwner(context)
}

private suspend fun importExistingNative(
    context: Context,
    binding: CartridgeSaveBinding,
    game: Game?,
    target: NativeStorageImports.Target,
    uri: Uri,
): Int {
    val stage = File.createTempFile("native-storage-", ".tmp", context.cacheDir.canonicalFile)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use {
            ModFiles.copyBounded(it, stage, NativeStorageImports.LIMIT)
        }
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
        return lease.use {
            checkOwner(context)
            if (target.family.requiresCartridge) {
                val cartridge = checkNotNull(game)
                val system = SystemID.WII_U
                require(cartridge.cartridgeId == target.cartridgeId && cartridge.systemId == system.dbname)
                binding.requireInstalledCartridge(cartridge)
            }
            require(target in NativeStorageImports.discover(context, target.family, target.cartridgeId)) {
                "Native save destination has changed"
            }
            NativeStorageImports.importExisting(context, target, stage)
        }
    } finally {
        stage.delete()
    }
}

private suspend fun exportExistingNative(
    context: Context,
    binding: CartridgeSaveBinding,
    game: Game?,
    target: NativeStorageImports.Target,
    uri: Uri,
): Boolean {
    val stage = File.createTempFile("native-export-", ".tmp", context.cacheDir.canonicalFile)
    try {
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
        lease.use {
            LegacySafeSaveAccess.requireOwner(context)
            if (target.family.requiresCartridge) {
                val cartridge = checkNotNull(game)
                require(cartridge.cartridgeId == target.cartridgeId)
                binding.requireInstalledCartridge(cartridge)
            }
            NativeStorageImports.exportExisting(context, target, stage)
        }
        val hash = ModFiles.sha256(stage)
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
            stage.inputStream().use { it.copyTo(output) }
        }
        val readback = File.createTempFile("native-readback-", ".tmp", context.cacheDir.canonicalFile)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return false
            input.use { ModFiles.copyBounded(it, readback, NativeStorageImports.LIMIT) }
            check(ModFiles.sha256(readback) == hash) { "Export readback checksum differs" }
            return true
        } finally {
            readback.delete()
        }
    } finally {
        stage.delete()
    }
}

@Composable
private fun HollycastPanel(
    slots: List<NativeStorageImports.Target>,
    actions: @Composable (NativeStorageImports.Target) -> Unit,
) {
    val context = LocalContext.current
    val approveCommit = LocalSaveCommit.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(listOf<NativeStorageImports.Target>()) }
    var cards by remember { mutableStateOf(mapOf<String, ByteArray>()) }
    var entry by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }

    fun runTransfer(
        replace: Boolean = false,
        block: () -> String,
    ) {
        if (busy)return
        busy = true
        scope.launch {
            try {
                if (replace && !approveCommit()) {
                    status = "Manager approval required to replace a memory card."
                    return@launch
                }
                status =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            checkOwner(context)
                            block()
                        }.getOrElse { it.message ?: "Unable to complete VMU transfer" }
                    }
            } finally {
                busy = false
            }
        }
    }
    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runTransfer {
                    val verified =
                        checkNotNull(
                            context.contentResolver.openInputStream(uri),
                        ).use(HollycastVmu::read)
                    cards = verified
                    entry = verified.keys.first()
                    selected = emptyList()
                    "Choose one verified card and its existing destination."
                }
            }
        }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val targets = selected
            if (uri != null && targets.isNotEmpty()) {
                runTransfer {
                    val data = linkedMapOf<String, ByteArray>()
                    checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }.use {
                        checkOwner(context)
                        targets.forEach { target ->
                            val stage = File.createTempFile("vmu-", ".bin", context.cacheDir.canonicalFile)
                            try {
                                NativeStorageImports.exportExisting(context, target, stage)
                                val name = target.relativePath.substringAfterLast('/')
                                require(
                                    data.put(name, stage.readBytes()) == null,
                                ) { "Export identically named cards separately" }
                            } finally {
                                stage.delete()
                            }
                        }
                    }
                    val bytes = java.io.ByteArrayOutputStream().also { HollycastVmu.write(data, it) }.toByteArray()
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    val result = checkNotNull(context.contentResolver.openInputStream(uri)).use(HollycastVmu::read)
                    check(
                        result.keys == data.keys &&
                            data.all {
                                    (name, value) ->
                                value.contentEquals(result[name])
                            },
                    ) { "Export readback failed" }
                    "Verified ${data.size} VMU cards."
                }
            }
        }
    var reports by remember { mutableStateOf(mapOf<NativeStorageImports.Target, VmuDirectory.Report>()) }
    var revision by remember { mutableStateOf(0) }
    var repairTarget by remember { mutableStateOf<NativeStorageImports.Target?>(null) }
    LaunchedEffect(slots, revision) {
        reports =
            withContext(Dispatchers.IO) {
                runCatching {
                    checkOwner(context)
                    checkNotNull(SaveStorageLease.acquire(context)).use {
                        slots.associateWith { NativeStorageImports.inspectVmu(context, it) }
                    }
                }.getOrDefault(emptyMap())
            }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SafeSaveBrandCard {
                Text("Hollycast · HCSAVE v1")
                if (cards.isEmpty()) {
                    Text("Select up to eight cards for a bundle, or manage each card below.")
                    TextButton(enabled = !busy, onClick = { open.launch(arrayOf("*/*")) }) {
                        Text("Open HCSAVE bundle")
                    }
                    TextButton(enabled = !busy && selected.isNotEmpty(), onClick = {
                        save.launch("Dreamcast.hcsave")
                    }) { Text("Export selected VMUs (${selected.size}/8)") }
                } else {
                    cards.forEach { (name, bytes) ->
                        val label = remember(bytes) { VmuDirectory.inspect(bytes).label }
                        TextButton(enabled = !busy, onClick = { entry = name }) {
                            Text((if (name == entry) "✓ " else "") + "$label · $name")
                        }
                    }
                    TextButton(enabled = !busy, onClick = {
                        cards = emptyMap()
                        selected = emptyList()
                        status = ""
                    }) { Text("Cancel import") }
                }
                if (busy || status.isNotBlank()) Text(if (busy) "Checking VMU storage…" else status)
            }
        }
        items(slots) { slot ->
            val report = reports[slot]
            SafeSaveBrandCard {
                val scopeName = if (slot.systemRoot) "Shared VMU" else "Game VMU"
                Text("$scopeName · ${slot.relativePath.substringAfterLast('/')}")
                report?.let { Text(it.label) }
                if (cards.isEmpty()) {
                    if (!busy) actions(slot)
                    if (report?.repair != null) {
                        TextButton(enabled = !busy, onClick = { repairTarget = slot }) {
                            Text("Repair save links")
                        }
                    }
                    TextButton(enabled = !busy && (slot in selected || selected.size < 8), onClick = {
                        selected = if (slot in selected) selected - slot else selected + slot
                    }) { Text(if (slot in selected) "✓ In bundle" else "Add to bundle") }
                } else {
                    TextButton(enabled = !busy, onClick = {
                        selected = listOf(slot)
                        confirm = true
                    }) { Text("Review replacement") }
                }
            }
        }
    }
    repairTarget?.let { slot ->
        val proposal = reports[slot]?.repair
        AlertDialog(
            onDismissRequest = { repairTarget = null },
            title = { Text("Repair save links?") },
            text = {
                Text(
                    "The save checksum matches. SafeSave will back up ${slot.relativePath.substringAfterLast('/')} " +
                        "and restore missing allocation entries without changing the saved game data.",
                )
            },
            dismissButton = { TextButton(onClick = { repairTarget = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = proposal != null && !busy, onClick = {
                    repairTarget = null
                    runTransfer(replace = true) {
                        checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }.use {
                            checkOwner(context)
                            val bytes = NativeStorageImports.inspectVmu(context, slot).repair
                            check(bytes != null && bytes.contentEquals(proposal)) { "Card changed. Reopen SafeSave." }
                            val stage = File.createTempFile("vmu-", ".bin", context.cacheDir.canonicalFile)
                            try {
                                stage.writeBytes(bytes)
                                NativeStorageImports.importExisting(context, slot, stage)
                            } finally {
                                stage.delete()
                            }
                        }
                        revision++
                        "Save links repaired. SafeSave retained the previous card."
                    }
                }) { Text("Back up and repair") }
            },
        )
    }
    if (confirm && selected.size == 1) {
        val slot = selected.single()
        AlertDialog(onDismissRequest = {
            confirm = false
        }, title = {
            Text("Replace this VMU?")
        }, text = {
            Text("SafeSave will back up ${slot.relativePath} before replacing its entire contents with $entry.")
        }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }, confirmButton = {
            TextButton(onClick = {
                confirm = false
                val bytes = cards.getValue(entry)
                runTransfer(replace = true) {
                    val stage = File.createTempFile("vmu-", ".bin", context.cacheDir.canonicalFile)
                    try {
                        stage.writeBytes(bytes)
                        checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }.use {
                            checkOwner(context)
                            require(slot in NativeStorageImports.discover(context, slot.family, slot.cartridgeId))
                            NativeStorageImports.importExisting(context, slot, stage)
                        }
                        cards = emptyMap()
                        selected = emptyList()
                        revision++
                        "VMU replaced. SafeSave retained the previous card."
                    } finally {
                        stage.delete()
                    }
                }
            }) { Text("Back up and replace") }
        })
    }
}
