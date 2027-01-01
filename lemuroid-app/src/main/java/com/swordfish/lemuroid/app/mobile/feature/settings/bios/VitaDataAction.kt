package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome
import com.swordfish.lemuroid.app.shared.game.StorageOperationKind
import com.swordfish.lemuroid.app.shared.game.vita.VitaDependencies
import com.swordfish.lemuroid.app.shared.game.vita.VitaGameData
import com.swordfish.lemuroid.app.shared.game.vita.VitaPort
import com.swordfish.lemuroid.app.shared.game.vita.VitaPortMapping
import com.swordfish.lemuroid.app.shared.game.vita.VitaTitleFiles
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipException

internal data class VitaDocument(val name: String, val uri: Uri, val directory: DocumentFile? = null)

private suspend fun packDirectory(
    context: Context,
    root: DocumentFile,
    target: File,
    limit: Long,
    progress: (Long) -> Unit,
) {
    var total = 0L
    var entries = 0
    val buffer = ByteArray(128 * 1024)
    java.util.zip.ZipOutputStream(target.outputStream().buffered()).use { output ->
        output.setLevel(0)

        suspend fun visit(
            file: DocumentFile,
            path: String,
            depth: Int,
        ) {
            currentCoroutineContext().ensureActive()
            require(depth <= 32 && ++entries <= 50000) { "Too many files or subfolders." }
            val name = path + VitaGameData.segment(requireNotNull(file.name))
            if (file.isDirectory) {
                val children = file.listFiles()
                require(children.isNotEmpty()) { "Empty or unreadable directory: $name. Choose a complete folder." }
                children.forEach { visit(it, "$name/", depth + 1) }
            } else {
                require(file.isFile && file.canRead()) { "Cannot read $name. Choose the folder again." }
                output.putNextEntry(java.util.zip.ZipEntry(name))
                var written = 0L
                requireNotNull(context.contentResolver.openInputStream(file.uri)).use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        total += size
                        written += size
                        require(total <= limit) { "Free space to stage the folder before installation." }
                        if (total % 4194304 < size) progress(total)
                        output.write(buffer, 0, size)
                    }
                }
                require(file.length() == 0L || written == file.length()) { "Incomplete file: $name" }
                output.closeEntry()
            }
        }
        visit(root, "", 1)
    }
}

internal fun vitaFolder(
    context: Context,
    uri: Uri,
): Pair<VitaDocument, List<VitaDocument>> {
    val directory = requireNotNull(DocumentFile.fromTreeUri(context, uri)) { "Select a readable game folder." }
    val files = directory.listFiles().map { VitaDocument(it.name.orEmpty(), it.uri, it.takeIf { d -> d.isDirectory }) }
    return selectVitaPackage(files)
}

// Some stores append their own extension to the ZIP. This is a routing hint only.
// The ordinary resource inspector still verifies the central directory and rejects application code.
private fun resourceName(raw: String): String {
    val suffix = Regex("[.]zip(?:_[a-zA-Z0-9_-]+)?[.]vpk$", RegexOption.IGNORE_CASE)
    return raw.replace(suffix, ".zip")
}

private fun VitaDocument.route() = if (directory == null) copy(name = resourceName(name)) else this

internal fun selectInstallSet(selection: List<VitaDocument>): Pair<VitaDocument, List<VitaDocument>> {
    val files = selection.map { it.route() }
    val packages = files.filter { it.name.substringAfterLast('.').lowercase() in setOf("pkg", "vpk") }
    val game =
        requireNotNull(packages.singleOrNull() ?: files.singleOrNull()?.takeIf { it.name.endsWith(".zip", true) }) {
            "Select one VPK or PKG with data archives, or one game ZIP. Add data later for a game ZIP."
        }
    val archives = files - game
    require(archives.all { it.name.substringAfterLast('.').lowercase() in setOf("zip", "7z", "apk", "obb") }) {
        "Choose ZIP or 7z game data. Import modules in Firmware and Dependencies."
    }
    return game to archives
}

internal fun selectVitaPackage(selection: List<VitaDocument>): Pair<VitaDocument, List<VitaDocument>> {
    val files = selection.map { it.route() }
    val vpk =
        requireNotNull(files.singleOrNull { it.directory == null && it.name.endsWith(".vpk", true) }) {
            "Choose a folder with exactly one VPK, or use Install Game and add the ZIP from Cartridge management."
        }
    return vpk to
        files.filter {
            it.directory != null || ArchiveReader.isArchiveName(it.name) ||
                it.name.substringAfterLast('.').lowercase() in setOf("apk", "obb")
        }.sortedBy { it.name }
}

private val VitaGameData.Plan.fileCount: String get() = if (count == 1) "1 file" else "$count files"

private data class Review(val document: VitaDocument, val zip: File, val plan: VitaGameData.Plan)

private fun explanation(error: Throwable): String =
    when (error) {
        is kotlinx.coroutines.CancellationException -> "Stopped. Check installed components before retrying."
        is ZipException -> "Could not validate the ZIP. Select a complete, unencrypted archive."
        is SecurityException -> "Android file access expired. Choose the ZIP again."
        is java.io.IOException -> "Could not read archive. Check storage or select an extracted folder."
        else -> error.message ?: "Check storage and choose a valid data ZIP."
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VitaDataAction(
    id: String,
    authorise: suspend () -> Boolean,
    enabled: Boolean = true,
    suggestions: List<VitaDocument> = emptyList(),
    onInstalled: suspend () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(id) { mutableStateOf(false) }
    var status by remember(id) { mutableStateOf("") }
    var replaceMedia by remember(id) { mutableStateOf(false) }
    var done by remember(id, suggestions) { mutableStateOf(emptySet<Uri>()) }
    var review by remember(id) { mutableStateOf<Review?>(null) }
    val root = context.filesDir.canonicalFile
    val nativeName =
        remember(id) {
            com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue.read(context)
                ?.singleOrNull { it.id == id }?.name.orEmpty()
        }
    val sonic = VitaGameData.mania(nativeName)
    val doom = VitaGameData.isDoom(nativeName)
    var shared by remember(id) { mutableStateOf(false) }
    val parent = if (shared) "ux0:data" else "ux0:app/$id"
    var destination by remember(id) { mutableStateOf("") }
    val activeFile = remember(id) { java.util.concurrent.atomic.AtomicReference<File>() }
    DisposableEffect(id) {
        onDispose { if (!busy) activeFile.getAndSet(null)?.delete() }
    }

    val recipe = VitaPort.recipe(id)
    val flexible = recipe == null && !sonic && !doom && id != VitaGameData.GTA && id != VitaGameData.DOUBLE_DRAGON
    var custom by remember(id) { mutableStateOf<VitaPortMapping?>(null) }
    var subfolder by remember(id) { mutableStateOf("") }
    var keep by remember(id) { mutableStateOf(false) }
    var advanced by remember(id) { mutableStateOf(false) }
    val recipePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !busy && enabled) {
                busy = true
                scope.launch {
                    try {
                        custom =
                            withContext(Dispatchers.IO) {
                                requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                    VitaPortMapping.read(it, id)
                                }
                            }
                        status = "Recipe ready. Choose resources to review."
                    } catch (e: Exception) {
                        custom = null
                        status = "Invalid recipe. Check the version, title ID and resource paths."
                    } finally {
                        busy = false
                    }
                }
            }
        }
    var task by remember(id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var locations by remember(id) { mutableStateOf(emptyList<File>()) }
    androidx.compose.runtime.LaunchedEffect(id, busy) {
        if (!busy) {
            locations =
                withContext(Dispatchers.IO) {
                    runCatching {
                        VitaGameData.receipts(File(root, "cartdeck/vita-owner/vita"), id)
                    }.getOrDefault(emptyList())
                }
        }
    }

    fun select(
        document: VitaDocument,
        loose: List<Uri> = emptyList(),
    ) {
        replaceMedia = false
        if (busy || !enabled) return
        busy = true
        status = "Inspecting supplementary data…"
        task =
            scope.launch {
                try {
                    val ready =
                        withContext(Dispatchers.IO) {
                            val rawName =
                                if (document.directory != null) {
                                    document.name + ".zip"
                                } else {
                                    document.name.ifEmpty {
                                        DocumentFile.fromSingleUri(context, document.uri)?.name.orEmpty()
                                    }
                                }
                            val name = resourceName(rawName)
                            val androidData = name.substringAfterLast('.').lowercase() in setOf("apk", "obb")
                            require(ArchiveReader.isArchiveName(name) || (id == VitaGameData.GTA && androidData)) {
                                "Choose supported game data for this title."
                            }
                            val seven = name.endsWith(".7z", true)
                            val zip = File.createTempFile("vita-data-", ".zip", context.cacheDir)
                            activeFile.set(zip)
                            val limit = minOf(zip.usableSpace - VitaGameData.RESERVE, 8L * 1024 * 1024 * 1024)
                            if (loose.isNotEmpty()) {
                                packLoose(context, loose, zip, limit) {
                                    status = "Reading files · " + it / 1048576 + " MiB"
                                }
                            } else if (document.directory != null) {
                                packDirectory(context, document.directory, zip, limit) {
                                    status = "Reading folder · ${it / 1048576} MiB"
                                }
                            } else {
                                val source =
                                    if (seven) File.createTempFile("vita-data-", ".7z", context.cacheDir) else zip
                                try {
                                    requireNotNull(context.contentResolver.openInputStream(document.uri)).use { input ->
                                        source.outputStream().use { output ->
                                            val buffer = ByteArray(128 * 1024)
                                            var bytes = 0L
                                            while (true) {
                                                currentCoroutineContext().ensureActive()
                                                val size = input.read(buffer)
                                                if (size < 0) break
                                                bytes += size
                                                if (bytes % (4 * 1024 * 1024) < size) {
                                                    status = "Reading archive · ${bytes / 1048576} MiB"
                                                }
                                                require(
                                                    bytes <= limit,
                                                ) { "Free space for the ZIP or select an archive under 8 GiB." }
                                                output.write(buffer, 0, size)
                                            }
                                        }
                                    }
                                    if (seven) {
                                        val job = currentCoroutineContext()
                                        ArchiveReader.stageSevenZip(
                                            source,
                                            zip,
                                            minOf(limit, zip.usableSpace - VitaGameData.RESERVE),
                                        ) {
                                            job.ensureActive()
                                            if (it % 4194304 < 65536) status = "Checking 7z · ${it / 1048576} MiB"
                                        }
                                    }
                                } finally {
                                    if (seven) source.delete()
                                }
                            }
                            Review(document.copy(name = name), zip, VitaGameData.inspect(zip, name, id, nativeName))
                        }
                    val prior = locations.singleOrNull()?.takeIf { loose.isNotEmpty() && flexible }
                    val proposal = if (flexible && loose.isNotEmpty()) "" else ready.plan.folder
                    destination = custom?.folder ?: prior?.name ?: proposal
                    shared = custom?.shared ?: prior?.let { it.parentFile?.name == "data" }
                        ?: (ready.plan.shared || sonic || id == VitaGameData.GTA || (doom && destination == "dhewm3"))
                    subfolder = custom?.subfolder.orEmpty()
                    keep = false
                    review = ready
                    status = ""
                } catch (error: Exception) {
                    activeFile.getAndSet(null)?.delete()
                    status = explanation(error)
                } finally {
                    busy = false
                }
            }
    }
    var removeData by remember(id) { mutableStateOf(false) }
    var removeName by remember(id) {
        mutableStateOf(
            if (id == VitaGameData.GTA) {
                "gtasa"
            } else if (doom) {
                "dhewm3"
            } else {
                "Media"
            },
        )
    }
    var removeShared by remember(id) { mutableStateOf(sonic || doom || id == VitaGameData.GTA) }
    var queue by remember(id) { mutableStateOf(emptyList<VitaDocument>()) }
    val picker =
        rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenMultipleDocuments() }) { uris ->
            if (uris.size == 1) {
                select(VitaDocument("", uris.single()))
            } else if (uris.size > 32) {
                status = "Choose at most 32 archives at once."
            } else if (uris.isNotEmpty()) {
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            uris.map { uri ->
                                VitaDocument(requireNotNull(DocumentFile.fromSingleUri(context, uri)?.name), uri)
                            }
                        }
                    }.onSuccess {
                        queue = it
                        done = done - uris.toSet()
                    }.onFailure { status = explanation(it) }
                }
            }
        }
    val resources =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) select(VitaDocument("Resources.zip", uris.first()), uris)
        }
    val directoryPicker =
        rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenDocumentTree() }) { uri ->
            val tree = uri?.let { DocumentFile.fromTreeUri(context, it) }
            if (tree != null) select(VitaDocument(tree.name.orEmpty(), tree.uri, tree))
        }
    if (review == null) {
        Column {
            TextButton(enabled = enabled && !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
                Text("Install Additional Game Data")
            }
            TextButton(enabled = enabled && !busy, onClick = { directoryPicker.launch(null) }) {
                Text("Import extracted data folder")
            }
            TextButton(enabled = enabled && !busy, onClick = {
                resources.launch(arrayOf("*/*"))
            }) { Text("Add loose files or keep a ZIP intact") }
            if (flexible) {
                TextButton(enabled = enabled && !busy, onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Hide recipes" else "Installation recipe")
                }
                if (advanced) {
                    Text("Load a VITA-DATA-1 file for $id. Review the destination before installing.")
                    TextButton(enabled = enabled && !busy, onClick = { recipePicker.launch(arrayOf("*/*")) }) {
                        Text("Load recipe")
                    }
                }
                custom?.let {
                    Text(it.guest)
                    TextButton(enabled = !busy, onClick = {
                        custom = null
                        status = ""
                    }) { Text("Clear recipe") }
                }
            }
            recipe?.let { Text("Required · ux0:/data/" + it.folder + "/" + it.archive + " · Keep compressed") }
            locations.forEach {
                    file ->
                Text("Recorded · ux0:/" + file.relativeTo(File(root, "cartdeck/vita-owner/vita/ux0")).path)
            }
            if (busy && task?.isActive == true) TextButton(onClick = { task?.cancel() }) { Text("Cancel transfer") }
            if (sonic) {
                Text(
                    "Select SonicMania or Mania with Data.rsdk. Exclude optional plugins.",
                )
            }
            if (id == VitaGameData.DOUBLE_DRAGON) {
                Text(
                    "Extract the outer package and select Media.zip after installing the VPK.",
                )
            }
            if (doom) Text(VitaGameData.dependency(root))
            if (id == VitaGameData.GTA) {
                Text("Use your own Android v2.00 APK, main.8 OBB, patch.8 OBB and the port’s gamefiles.zip in order.")
                Text("Only assets and the ARMv7 game library are read from the APK. No Android app is installed.")
            }
            (suggestions + queue).distinctBy { it.uri }.filterNot { it.uri in done }.forEach { file ->
                TextButton(enabled = enabled && !busy, onClick = { select(file) }) { Text("Review ${file.name}") }
                if (file.directory == null && file.name.endsWith(".zip", true)) {
                    TextButton(enabled = enabled && !busy, onClick = { select(file, listOf(file.uri)) }) {
                        Text("Keep ${file.name} compressed")
                    }
                }
            }
            TextButton(enabled = enabled && !busy, onClick = {
                locations.firstOrNull()?.let {
                    removeShared = it.parentFile?.name == "data"
                    removeName = it.name
                }
                removeData = true
            }) {
                Text("Remove added media")
            }
            if (status.isNotEmpty()) Text(status)
        }
    }
    if (removeData) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { removeData = false },
            title = { Text("Remove added media?") },
            text = {
                Column {
                    Text("Only unchanged media installed through CARTDECK will be removed. Saves and settings stay.")
                    OutlinedTextField(
                        value = removeName,
                        onValueChange = { removeName = it },
                        label = { Text("Installed folder") },
                        singleLine = true,
                    )
                    TextButton(onClick = {
                        removeShared = !removeShared
                        removeName =
                            if (!removeShared) {
                                "Media"
                            } else if (doom) {
                                "dhewm3"
                            } else {
                                id
                            }
                    }) {
                        Text(if (removeShared) "Use application folder" else "Use ux0:data")
                    }
                    Text(if (removeShared) "ux0:data/$removeName" else "ux0:app/$id/$removeName")
                }
            },
            dismissButton = { TextButton(onClick = { removeData = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = enabled && !busy, onClick = {
                    removeData = false
                    busy = true
                    status = "Verifying installed files…"
                    scope.launch {
                        try {
                            check(authorise()) { "Manager authorisation is required." }
                            var removed = 0
                            withContext(Dispatchers.IO) {
                                val result =
                                    GameProcessLock.withMaintenanceLease(
                                        context,
                                        StorageOperationKind.GAME_INSTALL,
                                    ) {
                                        removed =
                                            VitaGameData.removeAssets(
                                                root,
                                                id,
                                                removeName,
                                                removeShared,
                                                nativeName,
                                            )
                                    }
                                check(result == MaintenanceLeaseOutcome.ACQUIRED) {
                                    "Finish the running game or storage operation and retry."
                                }
                            }
                            status = "Removed $removed unchanged media files."
                            onInstalled()
                        } catch (error: Exception) {
                            status = explanation(error)
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Remove media") }
            },
        )
    }
    review?.let { selected ->
        fun cancel() {
            activeFile.getAndSet(null)?.delete()
            review = null
        }
        androidx.activity.compose.BackHandler(onBack = ::cancel)
        Card {
            Column(Modifier.padding(12.dp)) {
                Text("Review additional game data")
                Text("${selected.document.name} · ${selected.plan.fileCount} · ${selected.plan.bytes} bytes")
                (custom?.strip ?: selected.plan.wrapper)?.let { Text("Source folder · $it") }
                val route =
                    if (flexible) {
                        runCatching {
                            custom ?: VitaPortMapping(id, shared, destination, subfolder)
                        }.getOrNull()
                    } else {
                        null
                    }
                custom?.let { spec ->
                    Text("Recipe · " + spec.guest)
                    if (spec.required.isNotEmpty()) Text("Required · " + spec.required.joinToString())
                    TextButton(onClick = { custom = null }) { Text("Use manual mapping instead") }
                }
                if (custom == null && (flexible || doom)) {
                    OutlinedTextField(
                        value = destination,
                        onValueChange = { destination = it },
                        singleLine = true,
                        label = { Text("Destination folder") },
                    )
                    TextButton(onClick = {
                        shared = !shared
                        if (doom) destination = if (shared) "dhewm3" else selected.plan.folder
                    }) { Text(if (shared) "Use application folder" else "Use ux0:data") }
                }
                if (flexible && custom == null) {
                    if (locations.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            locations.forEach { file ->
                                TextButton(onClick = {
                                    destination = file.name
                                    shared = file.parentFile?.name == "data"
                                }) { Text("Use " + file.name) }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = subfolder,
                        onValueChange = { subfolder = it },
                        singleLine = true,
                        label = { Text("Optional subfolder") },
                        placeholder = { Text("iwads or pwads/doom") },
                    )
                }
                if (flexible && route == null) {
                    Text("Choose a dedicated game folder and a safe relative subfolder.")
                } else {
                    Text(route?.guest ?: "$parent/$destination")
                }
                if (flexible) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = keep, onCheckedChange = {
                            keep = it
                            if (it) replaceMedia = false
                        })
                        Text("Keep existing files and add only missing resources")
                    }
                }
                recipe?.let { Text("Keep " + it.archive + " intact · Internal checksums verified during import.") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = replaceMedia, onCheckedChange = {
                        replaceMedia = it
                        if (it) keep = false
                    })
                    Text("Replace unchanged media previously imported by CARTDECK")
                }
                Text("Saves, modified files and untracked content are protected.")
                Row {
                    TextButton(onClick = ::cancel) { Text("Cancel") }
                    TextButton(
                        enabled =
                            enabled && !busy && (!flexible || route != null) &&
                                runCatching { VitaGameData.folder(destination) }.isSuccess,
                        onClick = {
                            val folder = destination
                            var kept = 0
                            review = null
                            busy = true
                            task =
                                scope.launch {
                                    try {
                                        check(authorise()) { "Manager authorisation is required." }
                                        status = "Validating data for $id…"
                                        withContext(Dispatchers.IO) {
                                            val job = currentCoroutineContext()
                                            val result =
                                                GameProcessLock.withMaintenanceLease(
                                                    context,
                                                    StorageOperationKind.GAME_INSTALL,
                                                ) {
                                                    var percent = -1
                                                    val published =
                                                        VitaGameData.install(
                                                            context.filesDir.canonicalFile,
                                                            id,
                                                            selected.zip,
                                                            selected.document.name,
                                                            folder,
                                                            shared,
                                                            nativeName,
                                                            replaceMedia,
                                                            mapping = route,
                                                            keepExisting = keep,
                                                        ) { bytes, total ->
                                                            job.ensureActive()
                                                            val next = (bytes * 100 / total).toInt()
                                                            if (percent != next) {
                                                                percent = next
                                                                status =
                                                                    if (next == 100) {
                                                                        "Verifying resources…"
                                                                    } else {
                                                                        "Installing $id · $next%"
                                                                    }
                                                            }
                                                        }
                                                    kept = published.kept
                                                }
                                            check(result == MaintenanceLeaseOutcome.ACQUIRED) {
                                                "A game, SafeSave or another install is active. Finish it and retry."
                                            }
                                        }
                                        val location = route?.guest ?: "$parent/$folder"
                                        val installed =
                                            if (kept > 0) {
                                                "Added ${selected.plan.count - kept} · Kept $kept in $location"
                                            } else {
                                                "Verified ${selected.plan.fileCount} in $location."
                                            }
                                        status = installed
                                        done = done + selected.document.uri
                                        runCatching { onInstalled() }.onFailure {
                                            status = "$installed Refresh the Vita catalogue."
                                        }
                                    } catch (error: Exception) {
                                        status = explanation(error)
                                    } finally {
                                        activeFile.getAndSet(null)?.delete()
                                        busy = false
                                    }
                                }
                        },
                    ) { Text("Install") }
                }
            }
        }
    }
}

@Composable
internal fun VitaTitleActions(
    id: String,
    database: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase,
    authorise: suspend () -> Boolean,
    enabled: Boolean,
    revision: Int = 0,
    dataContent: @Composable (Boolean) -> Unit = {},
    onManageSaves: (() -> Unit)? = null,
    onChanged: suspend (removed: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vita = remember(context) { File(context.filesDir.canonicalFile, "cartdeck/vita-owner/vita") }
    val nativeName =
        remember(id) {
            com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue.read(context)
                ?.singleOrNull { it.id == id }?.name.orEmpty()
        }
    var status by remember(id) { mutableStateOf<VitaGameData.SetupStatus?>(null) }
    var verificationError by remember(id) { mutableStateOf("") }
    var dependencies by remember(id) { mutableStateOf(false) }
    var dataExpanded by remember(id) { mutableStateOf(false) }
    var checkNumber by remember(id) { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(id, checkNumber, revision) {
        verificationError = ""
        val result = withContext(Dispatchers.IO) { runCatching { VitaGameData.setupStatus(vita, id, nativeName) } }
        verificationError = result.exceptionOrNull()?.message.orEmpty()
        status = result.getOrNull()
    }
    var pending by remember(id) { mutableStateOf(false) }
    var removeImportedMedia by remember(id) { mutableStateOf(false) }
    var saveUser by remember(id) { mutableStateOf<String?>(null) }
    var users by remember(id) { mutableStateOf(emptyList<String>()) }
    var removing by remember(id) { mutableStateOf(false) }
    var detail by remember(id) { mutableStateOf("") }
    val contract = com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
    val host =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            pending = false
            detail = result.data?.getStringExtra(contract.EXTRA_RECEIPT)
                ?: "Installation interrupted. Refresh Vita games."
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                scope.launch {
                    checkNumber++
                    runCatching { onChanged(false) }.onFailure { detail += " Refresh the installed games catalogue." }
                }
            }
        }
    val source =
        rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenDocument() }) { uri ->
            if (uri != null && enabled && !pending) {
                scope.launch {
                    pending = true
                    runCatching {
                        check(authorise()) { "Manager authorisation required." }
                        host.launch(
                            android.content.Intent().setClassName(context, contract.ACTIVITY)
                                .putExtra(contract.EXTRA_OPERATION, contract.GAME)
                                .putExtra(contract.EXTRA_REPLACE, id)
                                .setData(uri)
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        )
                    }.onFailure {
                        pending = false
                        detail = it.message ?: "Could not open the Vita installer."
                    }
                }
            }
        }
    val verifyRemoval =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            detail = result.data?.getStringExtra(contract.EXTRA_RECEIPT) ?: "Refresh to verify removal in Vita3K."
            scope.launch { runCatching { onChanged(true) } }
        }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Game setup", style = MaterialTheme.typography.titleMedium)
            val current = status
            if (current == null) {
                Text(verificationError.ifEmpty { "Checking installed files…" })
            } else {
                VitaSetupStatusRow("Game application", if (current.installed) "Installed" else "Repair required")
                VitaSetupStatusRow(
                    "Additional game data",
                    when {
                        current.dataReadable -> "Readable · completeness unverified"
                        current.dataRequired -> "Required · not found"
                        else -> "Optional / no data detected"
                    },
                )
                VitaSetupStatusRow(
                    "Required components",
                    if (current.needsDependencies) {
                        "${current.requirements.count { !it.available }} need attention"
                    } else {
                        if (current.requirements.isEmpty()) "None registered" else "Files found · loading unverified"
                    },
                )
                VitaPort.recipe(id)?.let { Text("Required · ux0:/data/" + it.folder + "/" + it.archive) }
                VitaSetupStatusRow("Compatibility", "Not verified by this file check")
                if (!current.installed || current.needsData || current.needsDependencies) {
                    Button(
                        enabled = enabled && !pending,
                        onClick = {
                            when {
                                !current.installed -> source.launch(arrayOf("*/*"))
                                current.needsData -> dataExpanded = true
                                else -> dependencies = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Continue setup") }
                }
            }
        }
    }
    TextButton(onClick = { dataExpanded = !dataExpanded }, enabled = enabled && !pending) {
        Text(if (dataExpanded) "Close game data" else "Add or manage game data")
    }
    if (dataExpanded) {
        dataContent(enabled && !pending)
    }
    TextButton(onClick = { dependencies = !dependencies }) {
        Text(if (dependencies) "Close dependencies" else "Manage dependencies")
    }
    if (dependencies) {
        val requirements = status?.requirements.orEmpty()
        if (requirements.isEmpty()) {
            Text("No additional components registered for this title. Check Vita Setup for firmware and fonts.")
        }
        if (requirements.isNotEmpty()) {
            VitaDependencyManager(authorise, enabled && !pending, id) { checkNumber++ }
            requirements.firstOrNull { it.name == "ARMv7 libGTASA.so" }?.let {
                Text(if (it.available) "ARMv7 game library found" else it.explanation)
            }
        }
    }
    TextButton(enabled = !pending, onClick = {
        status = null
        checkNumber++
    }) { Text("Verify installation") }
    TextButton(enabled = enabled && !pending, onClick = { source.launch(arrayOf("*/*")) }) {
        Text("Repair, update or reinstall game")
    }
    onManageSaves?.let { open ->
        TextButton(enabled = !pending, onClick = open) { Text("Manage saves") }
    }
    TextButton(enabled = enabled && !pending, onClick = {
        saveUser = null
        removeImportedMedia = false
        users = emptyList()
        removing = true
        scope.launch {
            users =
                withContext(Dispatchers.IO) {
                    runCatching {
                        VitaTitleFiles.saveUsers(context.filesDir.canonicalFile, id)
                    }.getOrDefault(emptyList())
                }
        }
    }) {
        Text("Uninstall game")
    }
    if (detail.isNotEmpty()) Text(detail)
    if (removing) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Uninstall ${nativeName.ifBlank { id }}?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Remove the application and its internal media. " +
                            "Licences and separately imported data are kept by default.",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = removeImportedMedia, onCheckedChange = { removeImportedMedia = it })
                        Text("Also remove updates, add-ons, app metadata and separately imported media")
                    }
                    Text(
                        "For shared media, only recorded, unchanged imports exclusive to this title are removed. " +
                            "Shared and modified files stay.",
                    )
                    TextButton(onClick = { saveUser = null }) { Text("Keep all saves") }
                    users.forEach { user ->
                        TextButton(onClick = { saveUser = user }) { Text("Also delete $id saves for Vita user $user") }
                    }
                    Text(
                        saveUser?.let { "Permanently delete $id saves for Vita user $it? Other users are unaffected." }
                            ?: "All Vita saves will be kept.",
                    )
                }
            },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = enabled && !pending, onClick = {
                    removing = false
                    pending = true
                    detail = "Removing $id…"
                    scope.launch {
                        try {
                            check(authorise()) { "Manager authorisation required." }
                            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                                com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
                                    .uninstall(context, database, id, saveUser, removeImportedMedia)
                            }
                            detail = saveUser?.let { "Removed $id and user $it saves." } ?: "Removed $id. Saves kept."
                            verifyRemoval.launch(
                                android.content.Intent().setClassName(context, contract.ACTIVITY)
                                    .putExtra(contract.EXTRA_DISCOVER, true)
                                    .putExtra(contract.EXTRA_VERIFY_REMOVED, id),
                            )
                        } catch (e: Exception) {
                            detail = e.message ?: "Check storage and refresh the Vita catalogue."
                            if (removeImportedMedia) detail += " Selected media removal may already have completed."
                        } finally {
                            pending = false
                        }
                    }
                }) { Text(saveUser?.let { "Remove and delete user $it saves" } ?: "Uninstall and keep saves") }
            },
        )
    }
}

@Composable
private fun VitaSetupStatusRow(
    label: String,
    detail: String,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text(detail, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VitaDependencyManager(
    authorise: suspend () -> Boolean,
    enabled: Boolean,
    title: String? = null,
    changed: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = remember(context) { File(context.filesDir.canonicalFile, "cartdeck/vita-owner/vita") }
    val modules =
        VitaDependencies.modules.filter {
            title == null || title == VitaGameData.GTA || it == VitaDependencies.shader
        }
    var ready by remember { mutableStateOf(emptyMap<String, String>()) }
    var kernel by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<VitaDependencies.Module?>(null) }
    var remove by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var revision by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(revision, title) {
        if (title == VitaGameData.GTA) {
            kernel =
                withContext(Dispatchers.IO) {
                    val checks = VitaGameData.requirements(root, VitaGameData.GTA).take(2)
                    when {
                        checks.all { it.available } -> "GTA guest modules configured · loading unverified"
                        else -> "GTA needs " + checks.filterNot { it.available }.joinToString { it.name }
                    }
                }
        }
        ready =
            withContext(Dispatchers.IO) {
                modules.associate { module ->
                    module.name to
                        when {
                            module == VitaDependencies.fix && !File(root, module.path).exists() -> "Handled by engine"
                            VitaDependencies.valid(root, module) ->
                                if (module.digest == null) "Header checked" else "Hash verified"
                            File(root, module.path).exists() -> "Invalid file"
                            module == VitaDependencies.shader && VitaDependencies.externalShader(root) ->
                                if (title == VitaGameData.GTA) "External · GTA only" else "External · specific ports"
                            else -> "Missing"
                        }
                }
            }
    }

    fun apply(
        files: List<Uri>,
        delete: Boolean,
    ) {
        if (!enabled || busy) return
        val target = selected
        busy = true
        status = "Checking files…"
        scope.launch {
            try {
                check(authorise()) { "Manager authorisation required." }
                status =
                    withContext(Dispatchers.IO) {
                        val results = mutableListOf<String>()
                        val lease =
                            GameProcessLock.withMaintenanceLease(context, StorageOperationKind.GAME_INSTALL) {
                                if (delete) {
                                    VitaDependencies.change(root, requireNotNull(target), null, true)
                                    results += "${target.name} removed."
                                } else {
                                    val choices =
                                        files.map { uri ->
                                            val name = DocumentFile.fromSingleUri(context, uri)?.name
                                            val spec =
                                                requireNotNull(modules.singleOrNull { it.name == name }) {
                                                    "Select only the listed Vita modules with their original filenames."
                                                }
                                            require(target == null || spec == target) { "Choose ${target?.name}." }
                                            spec to uri
                                        }
                                    require(choices.distinctBy { it.first }.size == choices.size) {
                                        "Select one copy per module."
                                    }
                                    for ((spec, uri) in choices) {
                                        val result =
                                            runCatching {
                                                requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                                    VitaDependencies.change(root, spec, it, target != null)
                                                }
                                            }
                                        val action = if (result.isSuccess) "Imported" else "Failed"
                                        val message = result.exceptionOrNull()?.message ?: action
                                        results += "${spec.name} · $message"
                                    }
                                }
                            }
                        check(lease == MaintenanceLeaseOutcome.ACQUIRED) { "Finish gameplay or SafeSave first." }
                        results.joinToString("\n")
                    }
            } catch (e: Exception) {
                status = e.message ?: "Cannot update dependencies."
            } finally {
                busy = false
                revision++
                changed()
            }
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
            if (files.isNotEmpty()) apply(files, false)
        }
    var showDependencies by remember(title) { mutableStateOf(false) }
    TextButton(onClick = { showDependencies = !showDependencies }) {
        Text(if (showDependencies) "Hide dependencies" else "Dependencies")
    }
    if (ready.containsValue("Invalid file")) Text("Invalid dependency. Open Dependencies to replace it.")
    if (title != null && ready.containsValue("Missing")) Text("Missing files. Check Dependencies for this game.")
    if (status.isNotEmpty()) Text(status)
    if (!showDependencies && !remove) return

    Text("File checks only. Runtime loading requires a game session.", style = MaterialTheme.typography.bodySmall)
    FlowRow {
        TextButton(enabled = enabled && !busy, onClick = {
            selected = null
            picker.launch(arrayOf("*/*"))
        }) { Text("Import files") }
        TextButton(enabled = !busy, onClick = {
            revision++
            changed()
        }) { Text("Validate") }
    }
    if (kernel.isNotEmpty()) Text(kernel, style = MaterialTheme.typography.bodySmall)
    modules.forEach { module ->
        var expanded by remember(module) { mutableStateOf(false) }
        TextButton(onClick = { expanded = !expanded }) {
            Text("${if (expanded) "−" else "+"} ${module.name} · ${ready[module.name] ?: "Checking"}")
        }
        if (expanded) {
            Text("${module.version} · ${module.path.replaceFirst("/",":")}")
            Text(
                if (title == VitaGameData.GTA) {
                    module.guide
                } else {
                    when (module) {
                        VitaDependencies.shader -> "Extract the shader library from your own Vita."
                        VitaDependencies.bridge -> "Some ports require a guest module."
                        else -> module.guide
                    }
                },
            )
            if (module == VitaDependencies.fix) {
                Text(
                    "Vita3K lacks the physical mount hook. This module stays inactive.",
                )
            }
            val exists = ready[module.name] in setOf("Header checked", "Hash verified", "Invalid file")
            FlowRow {
                TextButton(enabled = enabled && !busy, onClick = {
                    selected = module
                    picker.launch(arrayOf("*/*"))
                }) { Text(if (exists) "Replace" else "Import") }
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(module.url)),
                        )
                    }.onFailure { status = "Open ${module.url} in a browser." }
                }) { Text(if (module.digest == null) "Extraction guide" else "Official download") }
                if (exists) {
                    TextButton(enabled = enabled && !busy, onClick = {
                        selected = module
                        remove = true
                    }) { Text("Remove") }
                }
            }
        }
    }
    if (remove) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { remove = false },
            title = { Text("Remove ${selected?.name}?") },
            text = { Text("Other Vita ports may require this file. Game data and saves will stay.") },
            confirmButton = {
                TextButton(onClick = {
                    remove = false
                    apply(emptyList(), true)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { remove = false }) { Text("Cancel") } },
        )
    }
}
