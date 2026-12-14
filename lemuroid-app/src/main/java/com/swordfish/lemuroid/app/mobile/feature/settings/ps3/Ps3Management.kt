package com.swordfish.lemuroid.app.mobile.feature.settings.ps3

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Used by Settings, cartridge details and the common game menu. All mutations use real engine storage. */
@Composable
fun Ps3Management(
    initialEngine: String = "armsx3",
    authorise: (suspend () -> Boolean)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var engine by remember { mutableStateOf(initialEngine) }
    val storage = remember(engine) { Ps3Storage(context.filesDir, engine) }
    var revision by remember { mutableStateOf(0) }
    var profiles by remember { mutableStateOf(emptyList<Ps3Storage.Profile>()) }
    var saves by remember { mutableStateOf(emptyList<Ps3Storage.Save>()) }
    var backups by remember { mutableStateOf(emptyList<Ps3Storage.Backup>()) }
    var advanced by remember { mutableStateOf(false) }
    var receipt by remember { mutableStateOf("") }
    var firmware by remember { mutableStateOf("Checking") }
    var allEnginesInstalled by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf(0L) }
    var readiness by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var exportName by remember { mutableStateOf<String?>(null) }
    var restoreName by remember { mutableStateOf<String?>(null) }
    val active = profiles.firstOrNull { it.selected }?.id

    fun mutate(action: () -> Unit) {
        scope.launch {
            busy = true
            runCatching {
                withContext(Dispatchers.IO) {
                    check(
                        !GameProcessLock.isHeldByAnotherProcess(context),
                    ) { "Exit the game before changing PS3 profiles or saves." }
                    action()
                }
            }.onFailure { message = it.message ?: "Operation failed; original data was retained." }
            busy = false
            revision++
        }
    }
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val name = exportName
            val user = active
            if (uri != null && name != null && user != null) {
                mutate {
                    context.contentResolver.openOutputStream(uri)?.let {
                        storage.export(user, name, it)
                    } ?: error("Export destination cannot be written")
                }
            }
        }
    val restore =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val name = restoreName
            val user = active
            if (uri != null && name != null && user != null) {
                mutate {
                    context.contentResolver.openInputStream(uri)?.let {
                        storage.restore(user, name, it, true)
                    } ?: error("Save backup cannot be opened")
                }
            }
        }
    val licence =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val user = active
            if (uri != null && user != null) {
                mutate {
                    val name =
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                            ?: error("Licence filename is unavailable")
                    val bytes =
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val data = ByteArray(17)
                            var size = 0
                            while (size < data.size) {
                                val count = input.read(data, size, data.size - size)
                                if (count < 0) break
                                size += count
                            }
                            data.copyOf(size)
                        } ?: error("Licence cannot be opened")
                    storage.importRap(user, name, bytes)
                    message = "Licence imported for the selected PS3 user."
                }
            }
        }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) revision++
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(engine, revision) {
        withContext(Dispatchers.IO) {
            profiles = storage.profiles()
            saves = profiles.firstOrNull { it.selected }?.let { storage.saves(it.id) }.orEmpty()
            backups = profiles.firstOrNull { it.selected }?.let { storage.savedBackups(it.id) }.orEmpty()
            firmware = storage.firmwareStatus()
            val statuses =
                listOf("armsx3", "rpcs3-libretro").map { id ->
                    val status = Ps3Storage(context.filesDir, id).firmwareStatus()
                    val unavailable = Ps3Engine.readiness(context, id)
                    (if (unavailable == null) status else "Engine unavailable") to
                        "$id · ${unavailable ?: status}"
                }
            allEnginesInstalled = statuses.all { it.first == "Installed" }
            receipt = statuses.joinToString("\n") { it.second }
            usage = storage.usage()
            readiness = Ps3Engine.readiness(context, engine)
        }
    }
    LemuroidCardSettingsGroup(title = { Text("PlayStation 3 setup") }) {
        val selectedInstalled = firmware == "Installed" && readiness == null
        val ready = allEnginesInstalled && readiness == null
        com.swordfish.lemuroid.app.mobile.feature.settings.bios.GuidedSetup(
            included = "Two PS3 engines included · Experimental (off by default)",
            required = "Download official PS3UPDAT.PUP from PlayStation Support. One file serves both engines.",
            receipt = receipt,
            ready = ready,
            next =
                when {
                    readiness != null -> "Check engine availability under Advanced."
                    ready -> "Try a cartridge from Shelf. Compatibility varies by game."
                    selectedInstalled ->
                        "Selected engine has installed firmware. " +
                            "Switch engines in Advanced to complete the other option."
                    firmware.startsWith("Selected") ||
                        firmware.startsWith("Update") ||
                        firmware.startsWith("Pending") ->
                        "Open firmware setup to finish installation without launching a game."
                    else -> "Select the official update file below. Your game saves stay in place."
                },
        )
        TextButton(onClick = {
            val url = "https://www.playstation.com/en-us/support/hardware/ps3/system-software/"
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                .onFailure { message = "Open PlayStation Support in your browser and choose PS3 system software." }
        }) { Text("Get official PS3 firmware") }
        LemuroidSettingsMenuLink(title = {
            Text("Import / replace PS3 firmware")
        }, subtitle = {
            Text(
                "Install the selected engine independently. " +
                    "A missing second engine can reuse the selected PUP from its own setup.",
            )
        }, enabled = readiness == null && !busy, onClick = {
            scope.launch {
                val allowed = authorise?.invoke() ?: true
                if (!allowed) {
                    message = "Manager authorisation required."
                } else {
                    context.startActivity(
                        Intent().setClassName(
                            context,
                            Ps3Engine.ACTIVITY,
                        ).putExtra("cartdeck.engine", engine).putExtra("cartdeck.setup", true),
                    )
                }
            }
        })
        TextButton(onClick = { advanced = !advanced }) {
            Text(if (advanced) "Hide advanced settings" else "Advanced · engine, licences and saved games")
        }
        if (advanced) {
            Text(
                "$engine · Firmware $firmware · ${usage / 1048576} MiB",
                Modifier.padding(16.dp),
            )
            Text(
                storage.firmwareEvidenceSummary(),
                Modifier.padding(16.dp),
            )
            Text(
                readiness ?: "PS3 engine is installed (Experimental). Compatibility varies by game.",
                Modifier.padding(16.dp),
            )
            LemuroidSettingsMenuLink(title = {
                Text("Storage: $engine")
            }, subtitle = {
                Text("Switch view; each engine retains independent firmware, users and saves.")
            }, onClick = { engine = if (engine == "armsx3") "rpcs3-libretro" else "armsx3" })
            LemuroidSettingsMenuLink(
                title = { Text("Import user-supplied RAP licence") },
                subtitle = { Text("Original 16-byte file; stored only for the selected user and engine.") },
                enabled = active != null && !busy,
                onClick = { licence.launch(arrayOf("*/*")) },
            )
            Text("PS3 virtual users", Modifier.padding(16.dp))
            profiles.forEach { profile ->
                LemuroidSettingsMenuLink(title = {
                    Text("${profile.name}${if (profile.selected) " (selected)" else ""}")
                }, subtitle = {
                    Text(
                        "User ${profile.id}",
                    )
                }, enabled = !busy, onClick = { mutate { storage.select(profile.id) } })
                TextButton(onClick = {
                    rename = profile.id
                    text = profile.name
                    editing = true
                }, enabled = !busy) { Text("Rename ${profile.name}") }
                if (profiles.size > 1) {
                    TextButton(onClick = {
                        deleting = profile.id to true
                    }, enabled = !busy) { Text("Remove ${profile.name}") }
                }
            }
            Button(onClick = {
                rename = null
                text = ""
                editing = true
            }, enabled = !busy) { Text("Create PS3 user") }
            Text("Save Management", Modifier.padding(16.dp))
            if (saves.isEmpty()) Text("No saves found for the selected engine and user.", Modifier.padding(16.dp))
            saves.forEach { save ->
                Column(Modifier.padding(16.dp)) {
                    Text("${save.title} · ${save.bytes} bytes")
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(save.modified)))
                    TextButton(onClick = {
                        exportName = save.name
                        export.launch("${save.name}.zip")
                    }, enabled = !busy) { Text("Backup / Export") }
                    TextButton(onClick = { deleting = save.name to false }, enabled = !busy) { Text("Delete save") }
                    TextButton(onClick = { restoreName = save.name }, enabled = !busy) { Text("Restore / Import") }
                }
            }
            backups.forEach { backup ->
                TextButton(onClick = { deleting = backup.directory to false }, enabled = !busy) {
                    Text("Restore backup: ${backup.saveName}")
                }
            }
            Text(
                "PS3 save imports require complete PARAM.SFO and PARAM.PFD data. " +
                    "Account-bound saves may need their original user. Engine switches never copy saves automatically.",
                Modifier.padding(16.dp),
            )
        }
        if (message.isNotBlank()) Text(message, Modifier.padding(16.dp))
    }
    if (editing) {
        AlertDialog(onDismissRequest = {
            editing = false
        }, title = {
            Text(if (rename == null) "Create PS3 user" else "Rename PS3 user")
        }, text = {
            OutlinedTextField(value = text, onValueChange = {
                text = it.take(64)
            }, label = { Text("Display name") })
        }, confirmButton = {
            TextButton(onClick = {
                val name = text
                val id = rename
                editing = false
                mutate { if (id == null) storage.create(name) else storage.rename(id, name) }
            }, enabled = text.isNotBlank()) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
    }
    deleting?.let { (name, profile) ->
        AlertDialog(onDismissRequest = {
            deleting = null
        }, title = {
            Text(
                when {
                    profile -> "Remove PS3 user?"
                    backups.any { it.directory == name } -> "Restore backup?"
                    else -> "Delete PS3 save?"
                },
            )
        }, text = {
            Text("The original data will be retained in an automatic backup. This affects only $engine.")
        }, confirmButton = {
            TextButton(onClick = {
                deleting = null
                mutate {
                    if (profile) {
                        storage.removeProfile(
                            name,
                            true,
                        )
                    } else if (backups.any { it.directory == name }) {
                        storage.restoreBackup(requireNotNull(active), name, true)
                    } else {
                        storage.deleteSave(requireNotNull(active), name, true)
                    }
                }
            }) { Text("Confirm") }
        }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
    restoreName?.let {
            name ->
        AlertDialog(onDismissRequest = {
            restoreName = null
        }, title = {
            Text("Restore $name?")
        }, text = {
            Text(
                "Your current save is backed up before replacement. " +
                    "Import only a complete save for the selected PS3 user.",
            )
        }, confirmButton = {
            TextButton(onClick = {
                restore.launch(arrayOf("application/zip", "application/octet-stream"))
            }) { Text("Choose backup") }
        }, dismissButton = { TextButton(onClick = { restoreName = null }) { Text("Cancel") } })
    }
}
