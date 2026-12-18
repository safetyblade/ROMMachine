package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipException

internal data class VitaDocument(val name: String, val uri: Uri)

internal fun vitaFolder(
    context: Context,
    uri: Uri,
): Pair<VitaDocument, List<VitaDocument>> {
    val directory = requireNotNull(DocumentFile.fromTreeUri(context, uri)) { "Select a readable game folder." }
    val files = directory.listFiles().filter { it.isFile }.map { VitaDocument(it.name.orEmpty(), it.uri) }
    return selectVitaPackage(files)
}

internal fun selectVitaPackage(files: List<VitaDocument>): Pair<VitaDocument, List<VitaDocument>> {
    val vpk =
        requireNotNull(files.singleOrNull { it.name.endsWith(".vpk", true) }) {
            "Choose a folder with exactly one VPK, or use Install Game and add the ZIP from Cartridge management."
        }
    return vpk to files.filter { it.name.endsWith(".zip", true) }.sortedBy { it.name }
}

private val VitaGameData.Plan.fileCount: String get() = if (count == 1) "1 file" else "$count files"

private data class Review(val document: VitaDocument, val zip: File, val plan: VitaGameData.Plan)

private fun explanation(error: Throwable): String =
    when (error) {
        is ZipException -> "Could not validate the ZIP. Select a complete, unencrypted archive."
        is SecurityException -> "Android file access expired. Choose the ZIP again."
        is java.io.IOException -> "Could not read or stage the ZIP. Check storage and select the file again."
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
                            document.name.ifEmpty {
                                DocumentFile.fromSingleUri(context, document.uri)?.name.orEmpty()
                            }
                        require(name.endsWith(".zip", true)) { "Choose a supplementary ZIP file." }
                        val zip = File.createTempFile("vita-data-", ".zip", context.cacheDir)
                        activeFile.set(zip)
                        val limit = minOf(zip.usableSpace - VitaGameData.RESERVE, 8L * 1024 * 1024 * 1024)
                        requireNotNull(context.contentResolver.openInputStream(document.uri)).use { input ->
                            zip.outputStream().use { output ->
                                val buffer = ByteArray(128 * 1024)
                                var bytes = 0L
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val size = input.read(buffer)
                                    if (size < 0) break
                                    bytes += size
                                    if (bytes % (4 * 1024 * 1024) < size) {
                                        status = "Reading ZIP · ${bytes / 1048576} MiB"
                                    }
                                    require(
                                        bytes <= limit,
                                    ) { "Free space for the ZIP or select an archive under 8 GiB." }
                                    output.write(buffer, 0, size)
                                }
                            }
                        }
                        Review(document.copy(name = name), zip, VitaGameData.inspect(zip, name, id))
                    }
                destination = ready.plan.folder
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
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) select(VitaDocument("", uri))
        }
    if (review == null) {
        Column {
            TextButton(enabled = enabled && !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
                Text("Install Additional Game Data")
            }
            suggestions.forEach { file ->
                TextButton(enabled = enabled && !busy, onClick = { select(file) }) { Text("Review ${file.name}") }
            }
            if (status.isNotEmpty()) Text(status)
        }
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
                OutlinedTextField(
                    value = destination,
                    onValueChange = { destination = it },
                    singleLine = true,
                    label = { Text("Destination folder") },
                )
                Text("ux0:app/$id/$destination")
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
                                    val installed = "Verified ${selected.plan.fileCount} in ux0:app/$id/$folder."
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
