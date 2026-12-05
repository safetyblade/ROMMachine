package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory
import com.swordfish.lemuroid.app.shared.cartvault.Ps3PackageInstall
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2BiosRecovery
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class ConsoleDocument(val uri: Uri, val packageFile: Boolean)

@Composable
internal fun ConsoleStorageScreen(
    biosManager: BiosManager,
    games: List<Game>,
    initialDocument: ConsoleDocument? = null,
    onBack: () -> Unit,
    onSafeSave: () -> Unit,
) {
    val context = LocalContext.current
    if (!LegacySafeSaveAccess.permitted(context)) {
        Text("Console storage is locked for the current profile.")
        return
    }
    val scope = rememberCoroutineScope()
    var bios by remember { mutableStateOf(emptyList<BiosManager.ManualEntry>()) }
    var biosArchives by remember { mutableStateOf(emptyList<BiosManager.ArchivedBios>()) }
    var volumes by remember { mutableStateOf(emptyList<NativeConsoleInventory.Volume>()) }
    var titles by remember { mutableStateOf(emptyList<NativeConsoleInventory.Ps3Title>()) }
    var archives by remember { mutableStateOf(emptyList<NativeConsoleInventory.ArchivedTitle>()) }
    var recovery by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(initialDocument) }
    var confirmation by remember { mutableStateOf<Pair<String, suspend () -> String>?>(null) }

    fun mutate(action: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        LibraryIndexWork.refreshLock.withLock {
                            LegacySafeSaveAccess.requireOwner(context)
                            val lease =
                                checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
                            lease.use { action() }
                        }
                    }
                }
            message = result.getOrElse { it.message ?: "Operation refused" }
            busy = false
            revision++
        }
    }

    BackHandler { if (!busy) onBack() }
    val biosPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) selected = ConsoleDocument(it, false)
        }
    val packagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) selected = ConsoleDocument(it, true)
        }
    val nativeSetup =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { revision++ }

    LaunchedEffect(revision, games) {
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    LegacySafeSaveAccess.requireOwner(context)
                    bios = biosManager.manualEntries()
                    biosArchives = biosManager.archivedBios()
                    volumes = NativeConsoleInventory.volumes(context, games)
                    titles = NativeConsoleInventory.ps3Titles(context.filesDir)
                    archives = NativeConsoleInventory.archivedPs3Titles(context.filesDir)
                    recovery = Ps3PackageInstall.pending(Ps3Storage(context.filesDir, "armsx3"))
                }
            }
        result.onFailure { message = it.message ?: "Could not read console inventory" }
    }

    selected?.let { document ->
        var packageTitle by remember(document) { mutableStateOf<String?>(null) }
        var checked by remember(document) { mutableStateOf(!document.packageFile) }
        LaunchedEffect(document) {
            if (document.packageFile) {
                packageTitle =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val size =
                                requireNotNull(context.contentResolver.openFileDescriptor(document.uri, "r")).use {
                                    it.statSize
                                }
                            val header = ByteArray(128)
                            java.io.DataInputStream(
                                requireNotNull(context.contentResolver.openInputStream(document.uri)),
                            ).use { it.readFully(header) }
                            Ps3Metadata.pkg(header, size)
                        }.getOrNull()
                    }
                checked = true
            }
        }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (document.packageFile) "Install PS3 package?" else "Import catalogue BIOS?") },
            text = {
                Column {
                    if (document.packageFile) {
                        val status = if (checked) "Invalid package" else "Checking…"
                        Text(packageTitle?.let { "Package title ID: $it" } ?: status)
                        Text("ARMSX3 installs the original package. Existing title files are backed up first.")
                        Text("This does not prove DLC entitlement or guest recognition. Only use your own content.")
                    } else {
                        Text("BIOS digest must match the supported catalogue. Existing conflicting BIOS is retained.")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = checked && (!document.packageFile || packageTitle != null) && !busy,
                    onClick = {
                        selected = null
                        if (document.packageFile) {
                            val title = checkNotNull(packageTitle)
                            runCatching {
                                LegacySafeSaveAccess.requireOwner(context)
                                nativeSetup.launch(
                                    Intent().setClassName(context, Ps3Engine.ACTIVITY)
                                        .setData(document.uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        .putExtra("cartdeck.engine", "armsx3")
                                        .putExtra("cartdeck.package-only", true)
                                        .putExtra("cartdeck.package-title", title),
                                )
                            }.onFailure { message = it.message ?: "Native installer unavailable" }
                        } else {
                            mutate {
                                val imported =
                                    requireNotNull(context.contentResolver.openInputStream(document.uri)).use {
                                        biosManager.importVerified(it)
                                    }
                                "Verified and retained ${imported.description}"
                            }
                        }
                    },
                ) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } },
        )
    }

    confirmation?.let { (label, action) ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(label) },
            text = { Text("Archive or restore the selected item only. Existing saves and other consoles are excluded.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    mutate(action)
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            TextButton(enabled = !busy, onClick = onBack) { Text("Back") }
            Text("Console storage · actual engine inventory")
            Text("Shared volumes are not isolated per player. Sizes are measured bytes, not assigned capacity.")
            message?.let { Text(it) }
            if (busy) Text("Storage operation in progress")
            TextButton(enabled = !busy, onClick = { revision++ }) { Text("Refresh inventory") }
            TextButton(enabled = !busy, onClick = onSafeSave) { Text("Memory card and save import / export") }
            TextButton(enabled = !busy, onClick = { biosPicker.launch(arrayOf("*/*")) }) {
                Text("Import catalogue BIOS")
            }
            TextButton(enabled = !busy, onClick = {
                nativeSetup.launch(Armsx2BiosRecovery.fromSettings(context))
            }) { Text("ARMSX2 BIOS setup") }
            for (engine in listOf("armsx3", "rpcs3-libretro")) {
                TextButton(enabled = !busy, onClick = {
                    nativeSetup.launch(
                        Intent().setClassName(context, Ps3Engine.ACTIVITY)
                            .putExtra("cartdeck.engine", engine).putExtra("cartdeck.setup", true),
                    )
                }) { Text("PS3 firmware setup · $engine") }
            }
            TextButton(enabled = !busy && !recovery, onClick = { packagePicker.launch(arrayOf("*/*")) }) {
                Text("Install PS3 game / update / DLC package")
            }
            if (recovery) {
                TextButton(enabled = !busy, onClick = {
                    nativeSetup.launch(
                        Intent().setClassName(context, Ps3Engine.ACTIVITY)
                            .putExtra("cartdeck.engine", "armsx3").putExtra("cartdeck.package-recover", true),
                    )
                }) { Text("Recover interrupted PS3 package install") }
            }
            Text("Other engine package installation requires a verified engine adapter; no generic NAND/HDD writes.")
            Text("Firmware and BIOS")
        }
        items(bios) { entry ->
            Text("${entry.bios.description} · ${if (entry.verified) "Verified" else "Missing or unverified"}")
            if (entry.verified) {
                TextButton(enabled = !busy, onClick = {
                    confirmation = "Archive ${entry.bios.description}?" to suspend {
                        val archive = biosManager.archiveVerified(entry.bios.libretroFileName, entry.bios.md5)
                        "BIOS archived: $archive. A future library scan may rediscover the original source."
                    }
                }) { Text("Archive BIOS") }
            }
        }
        item { Text("Retained BIOS archives") }
        items(biosArchives) { archive ->
            Text(archive.bios.description)
            TextButton(enabled = !busy, onClick = {
                confirmation = "Restore ${archive.bios.description}?" to suspend {
                    val restored = biosManager.restoreArchived(archive)
                    "Verified and restored ${restored.description}"
                }
            }) { Text("Restore BIOS") }
        }
        item { Text("Virtual storage") }
        items(volumes) { volume ->
            Text("${volume.label} · ${volume.owner}")
            Text(
                when {
                    !volume.present -> "Not initialised"
                    volume.bytes == null -> "Usage unavailable or incomplete"
                    else -> "${volume.bytes} bytes · ${volume.kind.name.lowercase().replace('_', ' ')}"
                },
            )
        }
        item { Text("PS3 installed titles · metadata evidence, not guest verification") }
        items(titles) { title ->
            Text("${title.title} · ${title.id} · ${title.engine}")
            val version = title.version ?: "unknown"
            val executable = if (title.executablePresent) "present" else "absent"
            Text("Version $version · executable $executable")
            TextButton(enabled = !busy && title.bytes != null, onClick = {
                confirmation = "Archive entire installed title ${title.title}?" to suspend {
                    val name = NativeConsoleInventory.archivePs3Title(context.filesDir, title)
                    "Installed title archived: $name. Saves and user data retained."
                }
            }) { Text("Archive installed title") }
        }
        item { Text("Retained installed-title archives") }
        items(archives) { archive ->
            Text("${archive.title.title} · ${archive.engine}")
            TextButton(enabled = !busy, onClick = {
                confirmation = "Restore ${archive.title.title}?" to suspend {
                    NativeConsoleInventory.restorePs3Title(context.filesDir, archive)
                    "Installed title restored; guest recognition is unverified."
                }
            }) { Text("Restore without overwriting") }
        }
    }
}
