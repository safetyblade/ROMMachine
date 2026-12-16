package com.swordfish.lemuroid.app.mobile.feature.cartvault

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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VaultSourceBrowser(enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("cartvault-source-v1", 0) }
    var source by remember { mutableStateOf(prefs.getString("tree", null)?.let(Uri::parse)) }
    var trail by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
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
        "Browse source folders",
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
