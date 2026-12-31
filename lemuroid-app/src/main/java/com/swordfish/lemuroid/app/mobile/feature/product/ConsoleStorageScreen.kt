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
import com.swordfish.lemuroid.app.shared.cartvault.CemuAddonInstall
import com.swordfish.lemuroid.app.shared.cartvault.CemuBaseEvidence
import com.swordfish.lemuroid.app.shared.cartvault.CitraCiaActivity
import com.swordfish.lemuroid.app.shared.cartvault.CitraCiaInstall
import com.swordfish.lemuroid.app.shared.cartvault.DolphinWadActivity
import com.swordfish.lemuroid.app.shared.cartvault.NativeAddonStore
import com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory
import com.swordfish.lemuroid.app.shared.cartvault.NintendoInstallEvidence
import com.swordfish.lemuroid.app.shared.cartvault.Ps3PackageInstall
import com.swordfish.lemuroid.app.shared.cartvault.WiiChannelStore
import com.swordfish.lemuroid.app.shared.cartvault.XeniaAddonInstall
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2BiosRecovery
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360Activity
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class ConsoleDocument(
    val uri: Uri,
    val packageFile: Boolean,
    val xeniaFile: Boolean = false,
)

@Composable
internal fun ConsoleStorageScreen(
    biosManager: BiosManager,
    games: List<Game>,
    initialDocument: ConsoleDocument? = null,
    contentId: String? = null,
    onBack: () -> Unit,
    onSafeSave: () -> Unit,
) {
    val context = LocalContext.current
    if (!LegacySafeSaveAccess.permitted(context)) {
        Text("Console storage is locked for the current profile.")
        return
    }
    val target = games.singleOrNull { it.cartridgeId == contentId }
    if (contentId != null && target == null) {
        Column {
            Text("Cartridge unavailable. Check the library before adding content.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    val scope = rememberCoroutineScope()
    var bios by remember { mutableStateOf(emptyList<BiosManager.ManualEntry>()) }
    var biosArchives by remember { mutableStateOf(emptyList<BiosManager.ArchivedBios>()) }
    var volumes by remember { mutableStateOf(emptyList<NativeConsoleInventory.Volume>()) }
    var titles by remember { mutableStateOf(emptyList<NativeConsoleInventory.Ps3Title>()) }
    var archives by remember { mutableStateOf(emptyList<NativeConsoleInventory.ArchivedTitle>()) }
    var recovery by remember { mutableStateOf(emptySet<String>()) }
    var ps3Engine by remember { mutableStateOf("armsx3") }
    var addons by remember { mutableStateOf(emptyList<NativeAddonStore.Receipt>()) }
    var nintendoTitles by remember { mutableStateOf(emptyList<NintendoInstallEvidence.Observed>()) }
    var wiiChannels by remember { mutableStateOf(emptyList<WiiChannelStore.Channel>()) }
    var wiiRecovery by remember { mutableStateOf(false) }
    var ciaAvailable by remember { mutableStateOf(false) }
    var nintendoFormat by remember { mutableStateOf(NintendoInstallEvidence.Format.CIA) }
    var nintendoSource by remember { mutableStateOf<Uri?>(null) }
    var xeniaSource by remember { mutableStateOf(initialDocument?.takeIf { it.xeniaFile }?.uri) }
    var cemuChooser by remember { mutableStateOf(false) }
    var cemuGame by remember { mutableStateOf<Game?>(null) }
    var cemuSource by remember { mutableStateOf<Uri?>(null) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(initialDocument?.takeUnless { it.xeniaFile }) }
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
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            it.data?.getStringExtra("cartdeck.storage-result")?.let { result -> message = result }
            revision++
        }
    val xeniaPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { xeniaSource = it }
    val cemuPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { cemuSource = it }
    val nintendoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { nintendoSource = it }

    LaunchedEffect(revision, games) {
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    LegacySafeSaveAccess.requireOwner(context)
                    bios = biosManager.manualEntries()
                    biosArchives = biosManager.archivedBios()
                    volumes = NativeConsoleInventory.volumes(context, games)
                    if (NativeGameSystems.ps3Active) {
                        titles = NativeConsoleInventory.ps3Titles(context.filesDir)
                        archives = NativeConsoleInventory.archivedPs3Titles(context.filesDir)
                        recovery =
                            listOf("armsx3", "rpcs3-libretro").filter {
                                Ps3PackageInstall.pending(Ps3Storage(context.filesDir, it))
                            }.toSet()
                    }
                    addons = NativeAddonStore(context).receipts() + NativeAddonStore(context, citra = true).receipts()
                    ciaAvailable = CitraCiaInstall.verifiedLibrary(context) != null
                    nintendoTitles = NintendoInstallEvidence.observed(context)
                    val wii = WiiChannelStore(context)
                    wiiChannels = wii.channels()
                    wiiRecovery = wii.needsRecovery()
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
                        Text("$ps3Engine installs the original package. Existing title files are backed up first.")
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
                                        .putExtra("cartdeck.engine", ps3Engine)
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

    xeniaSource?.let { source ->
        var identity by remember(source) { mutableStateOf<XeniaAddonInstall.Identity?>(null) }
        var inspected by remember(source) { mutableStateOf(false) }
        LaunchedEffect(source) {
            identity =
                withContext(Dispatchers.IO) {
                    runCatching {
                        requireNotNull(context.contentResolver.openInputStream(source)).use(XeniaAddonInstall::identify)
                    }.getOrNull()
                }
            inspected = true
        }
        AlertDialog(
            onDismissRequest = { xeniaSource = null },
            title = { Text("Install Xbox 360 add-on?") },
            text = {
                Column {
                    val status = if (inspected) "Invalid package" else "Checking…"
                    Text(identity?.let { "${it.kind} · title ${it.title}" } ?: status)
                    Text("The native installer verifies and extracts the package. Confirm the displayed title ID.")
                    Text("Existing packages are not overwritten. Guest recognition and ownership are not inferred.")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = identity != null && !busy,
                    onClick = {
                        val selectedIdentity = identity ?: return@TextButton
                        xeniaSource = null
                        runCatching {
                            LegacySafeSaveAccess.requireOwner(context)
                            nativeSetup.launch(
                                Intent(context, Xbox360Activity::class.java)
                                    .setData(source)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    .putExtra("cartdeck.addon-install", true)
                                    .putExtra("cartdeck.addon-title", selectedIdentity.title)
                                    .putExtra("cartdeck.addon-type", selectedIdentity.type)
                                    .putExtra("cartdeck.gameTitle", "Install Xbox 360 add-on"),
                            )
                        }.onFailure { message = it.message ?: "Native installer unavailable" }
                    },
                ) { Text("Install") }
            },
            dismissButton = { TextButton(onClick = { xeniaSource = null }) { Text("Cancel") } },
        )
    }

    if (cemuChooser) {
        val compatible =
            games.filter {
                (target == null || it.cartridgeId == contentId) && it.systemId == "wiiu" &&
                    it.fileName.substringAfterLast('.').lowercase() in
                    (CemuAddonInstall.extractedBaseFormats + CemuBaseEvidence.formats)
            }
        AlertDialog(
            onDismissRequest = { cemuChooser = false },
            title = { Text("Choose Wii U base cartridge") },
            text = {
                LazyColumn {
                    if (compatible.isEmpty()) {
                        item {
                            Text("No compatible Wii U base cartridge. Packaged media must have native title evidence.")
                        }
                    }
                    items(compatible, key = { it.cartridgeId }) { game ->
                        TextButton(onClick = {
                            cemuGame = game
                            cemuChooser = false
                            cemuPicker.launch(null)
                        }) { Text(game.displayName()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { cemuChooser = false }) { Text("Cancel") } },
        )
    }
    cemuSource?.let { source ->
        val game = cemuGame
        AlertDialog(
            onDismissRequest = { cemuSource = null },
            title = { Text("Install Wii U extracted add-on?") },
            text = {
                Text(
                    "Selected base: ${game?.displayName()}. Select only decrypted code/content/meta files. " +
                        "The title IDs must match. Existing installed content will not be overwritten.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = game != null && game in games && !busy,
                    onClick = {
                        val base = game ?: return@TextButton
                        cemuSource = null
                        mutate {
                            val receipt = CemuAddonInstall.install(context, source, base)
                            "Installed ${receipt.kind} ${receipt.title}; guest recognition remains unverified."
                        }
                    },
                ) { Text("Verify and install") }
            },
            dismissButton = { TextButton(onClick = { cemuSource = null }) { Text("Cancel") } },
        )
    }

    nintendoSource?.let { source ->
        var evidence by remember(source) { mutableStateOf<NintendoInstallEvidence.Title?>(null) }
        var checked by remember(source) { mutableStateOf(false) }
        LaunchedEffect(source, nintendoFormat) {
            evidence =
                withContext(Dispatchers.IO) {
                    NintendoInstallEvidence.inspect(context, source, nintendoFormat)
                }
            checked = true
        }
        AlertDialog(
            onDismissRequest = { nintendoSource = null },
            title = { Text("${nintendoFormat.name} package inspection") },
            text = {
                Column {
                    val result = evidence
                    when {
                        result != null ->
                            Text(
                                "Title ${result.id} · version ${result.version} · " +
                                    "${result.contents} metadata entries",
                            )
                        checked -> Text("Unrecognised, malformed, or protected system title.")
                        else -> Text("Inspecting…")
                    }
                    if (nintendoFormat == NintendoInstallEvidence.Format.WAD) {
                        Text(
                            "Install into an initialised Wii NAND using Dolphin. " +
                                "Existing saves are checked and retained.",
                        )
                    } else {
                        Text(
                            if (ciaAvailable) {
                                "Native CIA installation verifies every title content checksum."
                            } else {
                                "Metadata evidence only. The verified CIA installer is not included in this build."
                            },
                        )
                    }
                    Text("No changes have been made to console storage.")
                }
            },
            confirmButton = {
                if (nintendoFormat == NintendoInstallEvidence.Format.WAD) {
                    TextButton(
                        enabled = evidence != null && !busy && !wiiRecovery,
                        onClick = {
                            val title = evidence ?: return@TextButton
                            nintendoSource = null
                            runCatching {
                                LegacySafeSaveAccess.requireOwner(context)
                                nativeSetup.launch(
                                    Intent(context, DolphinWadActivity::class.java)
                                        .setData(source)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        .putExtra("cartdeck.wad-title", title.id),
                                )
                            }.onFailure { message = it.message ?: "Dolphin maintenance unavailable" }
                        },
                    ) { Text("Verify and install") }
                } else if (ciaAvailable) {
                    TextButton(
                        enabled = evidence != null && !busy,
                        onClick = {
                            val title = evidence ?: return@TextButton
                            nintendoSource = null
                            nativeSetup.launch(
                                Intent(context, CitraCiaActivity::class.java)
                                    .setData(source)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    .putExtra("cartdeck.cia-title", title.id),
                            )
                        },
                    ) { Text("Verify and install") }
                } else {
                    TextButton(onClick = { nintendoSource = null }) { Text("Close") }
                }
            },
            dismissButton = { TextButton(onClick = { nintendoSource = null }) { Text("Cancel") } },
        )
    }

    confirmation?.let { (label, action) ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(label) },
            text = {
                Text("Archive or restore the selected item only. Existing saves and other consoles are excluded.")
            },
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
            if (target != null) {
                Text("Extra content · " + target.displayName())
                Text("Check the title and region. Shared console content may apply to other players.")
                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                    "guide_6",
                    "Check the package and required files",
                )
            }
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
            if (NativeGameSystems.ps3Active) {
                TextButton(enabled = !busy, onClick = {
                    nativeSetup.launch(
                        Intent().setClassName(context, "com.swordfish.lemuroid.app.debug.ps3.Ps3ManagementActivity"),
                    )
                }) { Text("PS3 firmware setup") }
                for (engine in listOf("armsx3", "rpcs3-libretro")) {
                    TextButton(
                        enabled = !busy && engine !in recovery,
                        onClick = {
                            ps3Engine = engine
                            packagePicker.launch(arrayOf("*/*"))
                        },
                    ) { Text("Install PS3 game / update / DLC · $engine") }
                    if (engine in recovery) {
                        TextButton(enabled = !busy, onClick = {
                            nativeSetup.launch(
                                Intent().setClassName(context, Ps3Engine.ACTIVITY)
                                    .putExtra("cartdeck.engine", engine).putExtra("cartdeck.package-recover", true),
                            )
                        }) { Text("Recover interrupted PS3 package · $engine") }
                    }
                }
            }
            if (target == null || target.systemId == "xbox360") {
                TextButton(enabled = !busy, onClick = { xeniaPicker.launch(arrayOf("*/*")) }) {
                    Text("Install Xbox 360 DLC / title update")
                }
            }
            if (target == null || target.systemId == "wiiu") {
                TextButton(enabled = !busy, onClick = { cemuChooser = true }) {
                    Text("Install extracted Wii U DLC / update")
                }
            }
            for (format in NintendoInstallEvidence.Format.entries) {
                val system = if (format == NintendoInstallEvidence.Format.CIA) "3ds" else "wii"
                if (target != null && target.systemId != system) continue
                TextButton(enabled = !busy, onClick = {
                    nintendoFormat = format
                    nintendoPicker.launch(arrayOf("*/*"))
                }) { Text("Inspect ${format.name} package") }
            }
            if (wiiRecovery) {
                TextButton(enabled = !busy, onClick = {
                    nativeSetup.launch(
                        Intent(context, DolphinWadActivity::class.java).putExtra("cartdeck.wad-recover", true),
                    )
                }) { Text("Recover interrupted Wii channel operation") }
            }
            Text("Raw NAND writes are disabled. CIA installation requires the separately verified installer.")
            Text("Firmware and BIOS")
        }
        items(bios) { entry ->
            Text("${entry.bios.description} · ${if (entry.verified) "Verified" else "Missing or unverified"}")
            if (entry.verified) {
                TextButton(enabled = !busy, onClick = {
                    confirmation =
                        "Archive ${entry.bios.description}?" to
                        suspend {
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
                confirmation =
                    "Restore ${archive.bios.description}?" to
                    suspend {
                        val restored = biosManager.restoreArchived(archive)
                        "Verified and restored ${restored.description}"
                    }
            }) { Text("Restore BIOS") }
        }
        item { Text("Virtual storage") }
        items(volumes.filter { NativeGameSystems.ps3Active || !it.label.startsWith("PS3 ") }) { volume ->
            Text("${volume.label} · ${volume.owner}")
            Text(
                when {
                    !volume.present -> "Not initialised"
                    volume.bytes == null -> "Usage unavailable or incomplete"
                    else -> "${volume.bytes} bytes · ${volume.kind.name.lowercase().replace('_', ' ')}"
                },
            )
        }
        if (NativeGameSystems.ps3Active) {
            item { Text("PS3 installed titles · metadata evidence, not guest verification") }
            items(titles) { title ->
                Text("${title.title} · ${title.id} · ${title.engine}")
                val version = title.version ?: "unknown"
                val executable = if (title.executablePresent) "present" else "absent"
                Text("Version $version · executable $executable")
                TextButton(enabled = !busy && title.bytes != null, onClick = {
                    confirmation =
                        "Archive entire installed title ${title.title}?" to
                        suspend {
                            val name = NativeConsoleInventory.archivePs3Title(context.filesDir, title)
                            "Installed title archived: $name. Saves and user data retained."
                        }
                }) { Text("Archive installed title") }
            }
        }
        item { Text("Managed Wii channels · original WAD retained") }
        items(wiiChannels, key = { it.title }) { channel ->
            val status = if (channel.installed) "installed" else "archived"
            Text("${channel.title} · version ${channel.version} · $status")
            val label = if (channel.installed) "Archive channel" else "Restore channel"
            var confirm by remember(channel.title) { mutableStateOf(false) }
            TextButton(enabled = !busy && !wiiRecovery, onClick = { confirm = true }) { Text(label) }
            if (confirm) {
                AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("$label ${channel.title}?") },
                    text = {
                        Text("Dolphin checks the selected title against a staged NAND; player saves are preserved.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            confirm = false
                            nativeSetup.launch(
                                Intent(context, DolphinWadActivity::class.java)
                                    .putExtra("cartdeck.wad-title", channel.title)
                                    .putExtra("cartdeck.wad-restore", !channel.installed),
                            )
                        }) { Text(label) }
                    },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
                )
            }
        }
        item { Text("Citra / Dolphin observed titles · read-only unless managed above") }
        items(nintendoTitles) { observed ->
            Text("${observed.storage} · ${observed.title.id} · version ${observed.title.version}")
            Text("${observed.contentFiles} local content files; integrity and guest recognition unverified.")
        }
        item { Text("Managed native add-ons · guest recognition unverified") }
        items(addons, key = { it.id }) { receipt ->
            Text("${receipt.engine} · ${receipt.kind} · ${receipt.title} · ${receipt.phase.name.lowercase()}")
            val label =
                when (receipt.phase) {
                    NativeAddonStore.Phase.INSTALLED -> "Archive add-on"
                    NativeAddonStore.Phase.ARCHIVED -> "Restore add-on"
                    else -> "Recover interrupted add-on into archive"
                }
            TextButton(enabled = !busy, onClick = {
                confirmation =
                    "$label ${receipt.title}?" to
                    suspend {
                        val store = NativeAddonStore(context, citra = receipt.engine == "citra")
                        val result =
                            when (receipt.phase) {
                                NativeAddonStore.Phase.INSTALLED -> store.archive(receipt)
                                NativeAddonStore.Phase.ARCHIVED -> store.restore(receipt)
                                else -> store.recover(receipt)
                            }
                        "${result.kind} ${result.title}: ${result.phase.name.lowercase()}"
                    }
            }) { Text(label) }
        }
        item { Text("Retained installed-title archives") }
        items(archives) { archive ->
            Text("${archive.title.title} · ${archive.engine}")
            TextButton(enabled = !busy, onClick = {
                confirmation =
                    "Restore ${archive.title.title}?" to
                    suspend {
                        NativeConsoleInventory.restorePs3Title(context.filesDir, archive)
                        "Installed title restored; guest recognition is unverified."
                    }
            }) { Text("Restore without overwriting") }
        }
    }
}
