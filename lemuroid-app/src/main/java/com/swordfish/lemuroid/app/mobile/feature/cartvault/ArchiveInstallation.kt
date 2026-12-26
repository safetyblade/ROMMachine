package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ArchiveInstallation(
    db: RetrogradeDatabase,
    approve: suspend () -> Boolean,
    play: (Game) -> Unit,
    manage: (Game) -> Unit,
    shelf: () -> Unit,
    back: () -> Unit,
) {
    val context = LocalContext.current
    val session = remember { ManagedArchive(context, db) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var options by remember { mutableStateOf(emptyList<ArchiveGame>()) }
    var chosen by remember { mutableStateOf(emptyMap<ArchiveGame, String>()) }
    var installed by remember { mutableStateOf(emptyList<Game>()) }
    var status by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<Uri?>(null) }
    var free by remember { mutableStateOf(0L) }
    DisposableEffect(session) {
        onDispose {
            val active = job
            if (active == null) session.close() else active.invokeOnCompletion { session.close() }
        }
    }

    fun start(uri: Uri?) {
        if (job != null) return
        job =
            scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    if (!approve()) {
                        status = "Manager approval required."
                        return@launch
                    }
                    if (uri != null) {
                        source = uri
                        chosen = emptyMap()
                        options = emptyList()
                        options = withContext(Dispatchers.IO) { session.inspect(uri) { status = it } }
                        free = context.filesDir.usableSpace
                        status = if (session.skipped > 0) "Skipped · ${session.skipped}" else "Choose games."
                    } else {
                        installed = withContext(Dispatchers.IO) { session.install(chosen) { status = it } }
                        status = "Installed ${installed.size} · Original archive unchanged"
                    }
                } catch (e: CancellationException) {
                    status = "Cancelled"
                    throw e
                } catch (e: Exception) {
                    status =
                        when (e) {
                            is ArchiveReader.Failure -> "Failed · ${e.stage}. Check file and space."
                            is SecurityException -> "Permission expired. Choose the archive again."
                            is IllegalStateException -> e.message ?: "Installation could not finish."
                            else -> "$status · Check space and archive integrity."
                        }
                } finally {
                    job = null
                }
            }
        job?.start()
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { start(it) } }
    val busy = job != null
    val publishing = status == "Registering cartridges"
    BackHandler {
        if (!busy) {
            back()
        } else if (!publishing) {
            job?.cancel()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            TextButton(onClick = back, enabled = !busy) { Text("‹ Library") }
            if (!busy && installed.isEmpty()) {
                OutlinedButton(onClick = {
                    picker.launch(arrayOf("*/*"))
                }) { Text("Choose ZIP or 7z") }
            }
            if (busy && !publishing) TextButton(onClick = { job?.cancel() }) { Text("Cancel") }
        }
        if (busy) LinearProgressIndicator()
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (installed.isNotEmpty()) {
                item { Button(onClick = shelf) { Text("View on Shelf") } }
                items(installed) { game ->
                    Text(game.title)
                    Row {
                        Button(onClick = { play(game) }) { Text("Play") }
                        TextButton(onClick = { manage(game) }) { Text("Manage") }
                    }
                }
            } else {
                if (options.isEmpty() && !busy) {
                    item {
                        Text("Install from archive", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Keep tracks beside the disc descriptor. Copies stay on this device.",
                        )
                        source?.let { uri -> TextButton(onClick = { start(uri) }) { Text("Retry inspection") } }
                    }
                }
                items(options, key = { it.name }) { game ->
                    Text(game.name, style = MaterialTheme.typography.titleMedium)
                    Text("${(game.bytes + 1048575) / 1048576} MiB · ${game.sources.size} file(s)")
                    for (system in game.systems) {
                        val selected = chosen[game] == system.id.dbname
                        OutlinedButton(enabled = !busy, onClick = {
                            chosen = if (selected) chosen - game else chosen + (game to system.id.dbname)
                        }) { Text((if (selected) "✓ " else "") + context.getString(system.titleResId)) }
                    }
                }
            }
        }
        if (installed.isEmpty() && chosen.isNotEmpty() && !busy) {
            val needed = chosen.keys.sumOf { it.bytes } + 67108864L
            Button(onClick = { start(null) }, enabled = free >= needed) {
                Text(
                    if (free < needed) {
                        "Free ${(needed - free) / 1048576 + 1} MiB"
                    } else {
                        "Install ${chosen.size} · Internal storage · ${needed / 1048576} MiB incl. reserve"
                    },
                )
            }
        }
    }
}
