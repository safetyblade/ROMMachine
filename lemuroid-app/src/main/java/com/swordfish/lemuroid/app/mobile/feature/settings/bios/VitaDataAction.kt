package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome
import com.swordfish.lemuroid.app.shared.game.StorageOperationKind
import com.swordfish.lemuroid.app.shared.game.vita.VitaGameData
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

internal fun selectVitaPackage(files: List<VitaDocument>): Pair<VitaDocument, List<VitaDocument>> {
    val vpk =
        requireNotNull(files.singleOrNull { it.directory == null && it.name.endsWith(".vpk", true) }) {
            "Choose a folder with exactly one VPK, or use Install Game and add the ZIP from Cartridge management."
        }
    return vpk to files.filter { it.directory != null || ArchiveReader.isArchiveName(it.name) }.sortedBy { it.name }
}

private val VitaGameData.Plan.fileCount: String get() = if (count == 1) "1 file" else "$count files"

private data class Review(val document: VitaDocument, val zip: File, val plan: VitaGameData.Plan)

private fun explanation(error: Throwable): String =
    when (error) {
        is ZipException -> "Could not validate the ZIP. Select a complete, unencrypted archive."
        is SecurityException -> "Android file access expired. Choose the ZIP again."
        is java.io.IOException -> "Could not read archive. Check storage or select an extracted folder."
        else -> error.message ?: "Check storage and choose a valid data ZIP."
    }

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
    var review by remember(id) { mutableStateOf<Review?>(null) }
    val root = context.filesDir.canonicalFile
    val nativeName =
        remember(id) {
            com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue.read(context)
                ?.singleOrNull { it.id == id }?.name.orEmpty()
        }
    val doom = VitaGameData.isDoom(nativeName)
    var shared by remember(id) { mutableStateOf(false) }
    val parent = if (shared) "ux0:data" else "ux0:app/$id"
    var destination by remember(id) { mutableStateOf("") }
    val activeFile = remember(id) { java.util.concurrent.atomic.AtomicReference<File>() }
    DisposableEffect(id) {
        onDispose { if (!busy) activeFile.getAndSet(null)?.delete() }
    }

    fun select(document: VitaDocument) {
        if (busy || !enabled) return
        busy = true
        status = "Inspecting supplementary data…"
        scope.launch {
            try {
                val ready =
                    withContext(Dispatchers.IO) {
                        val name =
                            if (document.directory != null) {
                                document.name + ".zip"
                            } else {
                                document.name.ifEmpty {
                                    DocumentFile.fromSingleUri(context, document.uri)?.name.orEmpty()
                                }
                            }
                        require(ArchiveReader.isArchiveName(name)) { "Choose supplementary ZIP or 7z data." }
                        val seven = name.endsWith(".7z", true)
                        val zip = File.createTempFile("vita-data-", ".zip", context.cacheDir)
                        activeFile.set(zip)
                        val limit = minOf(zip.usableSpace - VitaGameData.RESERVE, 8L * 1024 * 1024 * 1024)
                        if (document.directory != null) {
                            packDirectory(context, document.directory, zip, limit) {
                                status = "Reading folder · ${it / 1048576} MiB"
                            }
                        } else {
                            val source = if (seven) File.createTempFile("vita-data-", ".7z", context.cacheDir) else zip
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
                        Review(document.copy(name = name), zip, VitaGameData.inspect(zip, name, id))
                    }
                destination = ready.plan.folder
                shared = id == VitaGameData.GTA || (doom && destination == "dhewm3")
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
    var removeShared by remember(id) { mutableStateOf(doom || id == VitaGameData.GTA) }
    val picker =
        rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenDocument() }) { uri ->
            if (uri != null) select(VitaDocument("", uri))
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
            Text("Choose ZIP or 7z in Files, or select an extracted folder.")
            if (doom) Text(VitaGameData.dependency(root))
            suggestions.forEach { file ->
                TextButton(enabled = enabled && !busy, onClick = { select(file) }) { Text("Review ${file.name}") }
            }
            TextButton(enabled = enabled && !busy, onClick = { removeData = true }) {
                Text("Remove added media")
            }
            if (status.isNotEmpty()) Text(status)
        }
    }
    if (removeData) {
        androidx.compose.material3.AlertDialog(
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
                selected.plan.wrapper?.let { Text("Contents inside $it will be installed once.") }
                if (id != VitaGameData.GTA && id != VitaGameData.DOUBLE_DRAGON) {
                    OutlinedTextField(
                        value = destination,
                        onValueChange = { destination = it },
                        singleLine = true,
                        label = { Text("Destination folder") },
                    )
                    TextButton(onClick = {
                        shared = !shared
                        destination =
                            if (shared) {
                                if (doom) "dhewm3" else id
                            } else {
                                selected.plan.folder
                            }
                    }) { Text(if (shared) "Use application folder" else "Use ux0:data") }
                }
                Text("$parent/$destination")
                Text(
                    "Check the game instructions. Conflicting files block installation. Saves are preserved.",
                )
                Row {
                    TextButton(onClick = ::cancel) { Text("Cancel") }
                    TextButton(
                        enabled = enabled && !busy && runCatching { VitaGameData.folder(destination) }.isSuccess,
                        onClick = {
                            val folder = destination
                            review = null
                            busy = true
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
                                                VitaGameData.install(
                                                    context.filesDir.canonicalFile,
                                                    id,
                                                    selected.zip,
                                                    selected.document.name,
                                                    folder,
                                                    shared,
                                                    nativeName,
                                                ) { bytes, total ->
                                                    job.ensureActive()
                                                    val next = (bytes * 100 / total).toInt()
                                                    if (percent != next) {
                                                        percent = next
                                                        status = "Checking and installing $id · $next%"
                                                    }
                                                }
                                            }
                                        check(result == MaintenanceLeaseOutcome.ACQUIRED) {
                                            "A game, SafeSave or another install is active. Finish it and retry."
                                        }
                                    }
                                    val installed = "Verified ${selected.plan.fileCount} in $parent/$folder."
                                    status = installed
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
    onChanged: suspend (removed: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vita = remember(context) { File(context.filesDir.canonicalFile, "cartdeck/vita-owner/vita") }
    var verification by remember(id) { mutableStateOf("") }
    var dependencies by remember(id) { mutableStateOf(false) }
    var checkNumber by remember(id) { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(id, checkNumber, revision) {
        verification =
            withContext(Dispatchers.IO) {
                runCatching {
                    listOfNotNull(VitaGameData.verify(vita, id), VitaGameData.launchIssue(vita, id)).joinToString(" ")
                }.getOrElse { it.message ?: "Cannot verify this installation." }
            }
    }
    Text(verification)
    TextButton(onClick = {
        verification = "Verifying…"
        checkNumber++
    }) { Text("Verify installation") }
    TextButton(onClick = { dependencies = !dependencies }) { Text("Manage dependencies") }
    if (dependencies) {
        Text(
            when (id) {
                VitaGameData.GTA ->
                    "Use your Android v2.00 files and ARMv7 libGTASA.so in a gtasa folder. " +
                        "Import the gtasa folder. Vita3K also needs kubridge, FdFix or rePatch and libshacccg. " +
                        "CARTDECK cannot install global plugins. Compatibility is unverified."
                VitaGameData.DOUBLE_DRAGON -> "Add Media.zip or the extracted Media folder from your copy."
                else -> "Check firmware and fonts in Vita Setup. Only add data required by this title."
            },
        )
    }
    var pending by remember(id) { mutableStateOf(false) }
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
    TextButton(enabled = enabled && !pending, onClick = { source.launch(arrayOf("*/*")) }) {
        Text("Update or reinstall game")
    }
    TextButton(enabled = enabled && !pending, onClick = {
        saveUser = null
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
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Uninstall $id?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Remove the application and its internal media. Licences and separate data are kept. " +
                            "To delete separate imports, use Remove added media before uninstalling.",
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
                                    .uninstall(context, database, id, saveUser)
                            }
                            detail = saveUser?.let { "Removed $id and user $it saves." } ?: "Removed $id. Saves kept."
                            onChanged(true)
                        } catch (e: Exception) {
                            detail = e.message ?: "Check storage and refresh the Vita catalogue."
                        } finally {
                            pending = false
                        }
                    }
                }) { Text(saveUser?.let { "Remove and delete user $it saves" } ?: "Uninstall and keep saves") }
            },
        )
    }
}
