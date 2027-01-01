package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
    com.swordfish.lemuroid.app.mobile.feature.shelf.Celebration(
        installed.isNotEmpty() && installed.size == chosen.size,
        com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent.INSTALL,
    )
    var review by remember { mutableStateOf(false) }
    var document by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<Uri?>(null) }
    var destination by remember { mutableStateOf("") }
    var free by remember { mutableStateOf(0L) }
    DisposableEffect(session) {
        onDispose {
            val active = job
            if (active == null) session.close() else active.invokeOnCompletion { session.close() }
        }
    }

    fun start(uri: Uri?) {
        failed = false
        if (job != null) return
        job =
            scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    if (!approve()) {
                        status = "Manager approval required."
                        return@launch
                    }
                    status = if (uri != null) "Inspecting archive…" else "Installing games…"
                    if (uri != null) {
                        source = uri
                        review = false
                        installed = emptyList()
                        document = "Selected archive"
                        document =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    val info = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)
                                    val size = info?.length() ?: 0L
                                    val name = info?.name ?: "Selected archive"
                                    if (size > 0) {
                                        name + " · " + android.text.format.Formatter.formatShortFileSize(context, size)
                                    } else {
                                        name
                                    }
                                }.getOrDefault("Selected archive")
                            }
                        chosen = emptyMap()
                        options = emptyList()
                        options = withContext(Dispatchers.IO) { session.inspect(uri) { status = it } }
                        free = context.filesDir.usableSpace
                        status = if (session.skipped > 0) "Skipped · ${session.skipped}" else "Choose games."
                    } else {
                        installed = withContext(Dispatchers.IO) { session.install(chosen) { status = it } }
                        status = "Installed ${installed.size} · Original archive unchanged"
                        if (session.retentionWarning) status += " · Recovery copy unavailable. Keep original."
                    }
                } catch (e: CancellationException) {
                    status = "Cancelled"
                    throw e
                } catch (e: Exception) {
                    failed = true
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
    val step =
        when {
            installed.isNotEmpty() -> "Installed"
            review -> "3 / 3 · Review"
            options.isNotEmpty() -> "2 / 3 · Select games"
            else -> "1 / 3 · Choose archive"
        }
    val list = androidx.compose.runtime.key(step) { androidx.compose.foundation.lazy.rememberLazyListState() }
    androidx.compose.runtime.LaunchedEffect(busy, step) { list.scrollToItem(0) }
    val needed = chosen.keys.sumOf { it.bytes } + StoragePolicy(context).reserve

    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)

    fun cancelPending() {
        job?.cancel()
    }

    fun previous() {
        if (review && installed.isEmpty()) review = false else back()
    }
    BackHandler {
        if (!busy) {
            previous()
        } else if (!publishing) {
            job?.cancel()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InstallHeader(
            if (installed.isEmpty())"Install from archive" else "Installed",
            listOf("Archive", "Games", "Review"),
            when {
                installed.isNotEmpty() -> 4
                review -> 3
                options.isNotEmpty() -> 2
                else -> 1
            },
            if (review && installed.isEmpty())"‹ Games" else "‹ Library",
            ::previous,
            busy,
        )
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                if (installed.isEmpty()) {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors =
                            androidx.compose.material3.CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                if (document.isBlank()) "ORIGINAL ARCHIVE" else "SELECTED ARCHIVE",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            if (document.isBlank()) {
                                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp("guide_5", "Archive help")
                                Text("Choose your archive", style = MaterialTheme.typography.titleLarge)
                                Text("Choose a ZIP or 7z. Keep each disc with its tracks.")
                                Text(
                                    "Your original archive stays unchanged.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                Text(document, style = MaterialTheme.typography.titleMedium)
                            }
                            if (review)Text("Original archive retained · ${chosen.size} selected")
                        }
                    }
                }
                if (failed && !busy) {
                    com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                        "guide_17",
                        "Check access, files and space",
                    )
                }
                if (!busy && status.isNotBlank()) {
                    Text(
                        status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (installed.isNotEmpty()) {
                item {
                    Text("Installation successful", style = MaterialTheme.typography.headlineSmall)
                    Text("Installed. Open each game to check compatibility.")
                    OutlinedButton(onClick = shelf) { Text("Show on Shelf") }
                }
                items(installed) { game ->
                    Text(game.title)
                    Row {
                        OutlinedButton(onClick = { play(game) }) { Text("Play") }
                        TextButton(onClick = { manage(game) }) { Text("Manage") }
                    }
                }
            } else if (options.isEmpty()) {
                item {
                    if (!busy) source?.let { uri -> TextButton(onClick = { start(uri) }) { Text("Retry inspection") } }
                }
            } else {
                item {
                    if (review) {
                        Text("Review installation", style = MaterialTheme.typography.titleLarge)
                        Text(
                            destination + " · " + size(needed) + " more with reserve",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(size(free) + " available. All selected games install together.")
                        Text(
                            "Peak files · " + size(session.stagedBytes + chosen.keys.sumOf { it.bytes }) +
                                " including " + size(session.stagedBytes) + " already staged internally.",
                        )
                    } else if (!busy) {
                        Text("Select games", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Change archive") }
                    }
                    if (session.skipped > 0) {
                        Text(
                            "Skipped ${session.skipped} incomplete disc groups. Check descriptors and tracks.",
                        )
                    }
                }
                items(if (review) chosen.keys.toList() else options, key = { it.name }) { game ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                game.name.substringAfterLast('/').substringBeforeLast('.'),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                game.name.substringAfterLast('.').uppercase() + " · " + size(game.bytes) +
                                    " · ${game.sources.size} files",
                            )
                            if (review) {
                                Text(context.getString(game.systems.first { it.id.dbname == chosen[game] }.titleResId))
                            } else {
                                if (game.systems.size > 1) Text("Choose the matching console")
                                for (system in game.systems) {
                                    val selected = chosen[game] == system.id.dbname
                                    androidx.compose.material3.FilterChip(
                                        selected = selected,
                                        enabled = !busy,
                                        onClick = {
                                            chosen =
                                                if (selected) {
                                                    chosen - game
                                                } else {
                                                    chosen + (game to system.id.dbname)
                                                }
                                        },
                                        label = {
                                            Text(
                                                (if (selected) "✓ " else "Select · ") +
                                                    context.getString(system.titleResId),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (busy) {
                InstallProgress(
                    status.ifBlank { if (review) "Installing games…" else "Inspecting archive…" },
                    !publishing,
                    ::cancelPending,
                )
            } else {
                if (installed.isEmpty()) TextButton(onClick = ::previous) { Text("Back") }
                when {
                    installed.isNotEmpty() || options.isEmpty() ->
                        Button(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (installed.isEmpty()) "Choose ZIP or 7z" else "Install another") }
                    !review ->
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            val target = StoragePolicy(context).destination(chosen.values)
                                            target.name to target.folder.usableSpace
                                        }
                                    }.onSuccess {
                                        destination = it.first
                                        free = it.second
                                        review = true
                                        status = ""
                                    }.onFailure {
                                        failed = true
                                        status = it.message.orEmpty()
                                    }
                                }
                            },
                            enabled = chosen.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) { Text("Review selected · ${chosen.size}") }
                    else ->
                        Button(onClick = { start(null) }, enabled = free >= needed, modifier = Modifier.weight(1f)) {
                            Text(
                                if (free < needed) {
                                    "Free " + size(needed - free) + " and review again"
                                } else {
                                    if (failed)"Retry installation" else "Install · ${chosen.size}"
                                },
                            )
                        }
                }
            }
        }
    }
}
