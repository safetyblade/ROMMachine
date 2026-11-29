package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VaultSourceBrowser(
    enabled: Boolean,
    onPrepare: ((DocumentFile) -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("cartvault-source-v1", 0) }
    var source by remember { mutableStateOf(prefs.getString("tree", null)?.let(Uri::parse)) }
    var trail by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var candidates by remember { mutableStateOf<List<Pair<String, DocumentFile>>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(0) }
    val current = trail.lastOrNull()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    check(prefs.edit().putString("tree", uri.toString()).commit())
                    source = uri
                    trail = emptyList()
                    entries = emptyList()
                    candidates = emptyList()
                    message = ""
                } catch (_: Exception) {
                    message = "Folder access could not be saved. Choose a readable folder."
                }
            }
        }

    LaunchedEffect(source) {
        val uri = source ?: return@LaunchedEffect
        try {
            val root =
                withContext(Dispatchers.IO) {
                    check(context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission })
                    checkNotNull(DocumentFile.fromTreeUri(context, uri)).also { check(it.isDirectory && it.canRead()) }
                }
            trail = listOf(root)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            trail = emptyList()
            message = "Source unavailable. Reconnect the folder; existing cartridges are unchanged."
        }
    }

    LaunchedEffect(current) {
        entries = emptyList()
        candidates = emptyList()
        page = 0
        val directory = current ?: return@LaunchedEffect
        busy = true
        try {
            entries =
                withContext(Dispatchers.IO) {
                    check(directory.canRead())
                    val ordering = compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name }
                    directory.listFiles().sortedWith(ordering)
                }
            message = if (entries.isEmpty()) "No visible files in this folder." else ""
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Folder cannot be read. Reconnect the source."
        } finally {
            busy = false
        }
    }

    WorkshopPanel(
        "Browse & discover",
        "Read-only source folders · no automatic imports",
        initiallyExpanded = true,
    ) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && !busy,
            onClick = { picker.launch(null) },
        ) { Text(if (source == null) "Choose source folder" else "Reconnect / change folder") }
        if (current != null) {
            Text(trail.joinToString(" / ") { it.name ?: "Folder" })
            if (trail.size > 1) {
                OutlinedButton(enabled = !busy, onClick = { trail = trail.dropLast(1) }) { Text("Parent folder") }
            }
            if (onPrepare != null) {
                OutlinedButton(enabled = enabled && !busy, onClick = { onPrepare(current) }) {
                    Text("Review this PC game folder")
                }
            }
            OutlinedButton(enabled = enabled && !busy, onClick = {
                busy = true
                candidates = emptyList()
                scope.launch {
                    try {
                        val scan =
                            withContext(Dispatchers.IO) {
                                val found = mutableListOf<Pair<String, DocumentFile>>()
                                val visited = mutableSetOf<Uri>()
                                var nodes = 0
                                var truncated = false

                                fun walk(
                                    folder: DocumentFile,
                                    label: String,
                                    depth: Int,
                                ) {
                                    coroutineContext.ensureActive()
                                    if (depth > 8 || nodes >= 8192 || found.size >= 128) {
                                        truncated = true
                                        return
                                    }
                                    if (!visited.add(folder.uri)) return
                                    check(folder.canRead())
                                    val children = folder.listFiles()
                                    nodes += children.size
                                    if (nodes > 8192) {
                                        truncated = true
                                        return
                                    }
                                    if (children.any { it.isFile && it.name?.endsWith(".exe", true) == true }) {
                                        found += label to folder
                                    }
                                    children.filter { it.isDirectory }.forEach { child ->
                                        walk(child, label + "/" + (child.name ?: "Folder"), depth + 1)
                                    }
                                }

                                walk(current, current.name ?: "Folder", 0)
                                found to truncated
                            }
                        candidates = scan.first
                        message =
                            when {
                                scan.second -> "Discovery limit reached. Scan a smaller folder."
                                candidates.isEmpty() -> "No executable candidates found."
                                else -> "Review the candidate folders."
                            }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        message = "Discovery failed. Reconnect the source."
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Discover PC game folders") }
            candidates.forEach { (label, folder) ->
                if (onPrepare != null) {
                    OutlinedButton(enabled = enabled && !busy, onClick = { onPrepare(folder) }) { Text(label) }
                } else {
                    Text(label + " · Windows executable candidate")
                }
            }
            Text("Files and folders: " + entries.size)
            entries.drop(page * 40).take(40).forEach { entry ->
                if (entry.isDirectory) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = { trail = trail + entry },
                    ) { Text("Folder · " + (entry.name ?: "Unnamed")) }
                } else {
                    Text((entry.name ?: "Unnamed") + " · " + entry.length() + " bytes")
                }
            }
            if (page > 0) {
                OutlinedButton(onClick = { page-- }) { Text("Previous files") }
            }
            if ((page + 1) * 40 < entries.size) {
                OutlinedButton(onClick = { page++ }) { Text("More files") }
            }
        }
        if (busy) Text("Reading source…")
        if (message.isNotBlank()) Text(message)
    }
}
