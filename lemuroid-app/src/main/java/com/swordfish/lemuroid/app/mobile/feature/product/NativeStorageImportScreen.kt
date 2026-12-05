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
import androidx.compose.material3.AlertDialog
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
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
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

    val target = selected
    val document = uri
    if (target != null && document != null) {
        AlertDialog(
            onDismissRequest = {
                selected = null
                uri = null
            },
            title = { Text("Replace selected native save?") },
            text = {
                Column {
                    Text(target.relativePath)
                    Text(
                        if (target.family.directory) {
                            "Choose a ZIP of this exact existing group's complete file set, without a wrapper folder."
                        } else {
                            "Choose a native file for this exact existing storage slot and game."
                        },
                    )
                    Text("Only use matching engine-native data. Shared cards may contain several games.")
                    Text("Original files will be backed up. Other title groups are left untouched.")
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
                            val result =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        importExistingNative(context, binding, game, target, document)
                                    }
                                }
                            message =
                                result.fold(
                                    { "Replaced $it native save files and verified bytes. Check in-game progress." },
                                    { "Native save import refused: ${it.message ?: "invalid or busy storage"}" },
                                )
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

    Column(modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = !busy, onClick = ::back) { Text("Back") }
        Text("Native console storage")
        Text("Existing save groups only. Start the game and create native progress before importing.")
        message?.let { Text(it) }
        if (busy) {
            Text("SafeSave operation in progress")
            return@Column
        }
        val kind = family
        when {
            kind == null -> {
                LazyColumn {
                    items(NativeStorageImports.Family.entries) { option ->
                        TextButton(onClick = {
                            message = null
                            family = option
                        }) { Text(option.label) }
                    }
                }
            }
            kind.requiresCartridge && cartridge == null -> {
                val system = if (kind == NativeStorageImports.Family.PC) SystemID.DOS else SystemID.WII_U
                val candidates = games.filter { it.systemId == system.dbname }
                LazyColumn {
                    items(candidates, key = { it.cartridgeId }) { game ->
                        TextButton(onClick = { cartridge = game }) { Text(game.title) }
                    }
                }
                if (candidates.isEmpty()) Text("No matching cartridges available.")
            }
            else -> {
                Text(kind.label)
                cartridge?.let { Text(it.title) }
                val available = targets
                when {
                    available == null -> Text("Finding existing native save targets…")
                    available.isEmpty() -> Text("No recognised save targets. No new directory will be guessed.")
                    else ->
                        LazyColumn {
                            items(available) { item ->
                                TextButton(onClick = {
                                    selected = item
                                    if (initialDocument != null) {
                                        uri = initialDocument
                                    } else {
                                        open.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                    }
                                }) {
                                    val prefix = if (item.systemRoot) "Shared system VMU: " else ""
                                    Text(prefix + item.relativePath)
                                }
                                TextButton(onClick = {
                                    exportTarget = item
                                    val name = item.relativePath.substringAfterLast('/')
                                    export.launch(if (item.family.directory) "$name.zip" else name)
                                }) { Text("Export selected native target") }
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
                val system = if (target.family == NativeStorageImports.Family.PC) SystemID.DOS else SystemID.WII_U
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
