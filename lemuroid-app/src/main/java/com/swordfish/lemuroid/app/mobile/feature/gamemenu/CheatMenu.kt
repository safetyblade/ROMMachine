package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.swordfish.lemuroid.app.shared.game.cheats.CheatEntry
import com.swordfish.lemuroid.app.shared.game.cheats.CheatSession
import com.swordfish.lemuroid.app.shared.game.cheats.CwCheat
import com.swordfish.lemuroid.app.shared.game.cheats.PspCheats
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CheatMenu(cartridge: String) {
    var open by remember(cartridge) { mutableStateOf(false) }
    GameMenuLink("Cheats") { open = true }
    if (!open) return
    val session = PspCheats.session?.takeIf { it.cartridge == cartridge }
    Dialog(onDismissRequest = { open = false }) {
        Surface(shape = MaterialTheme.shapes.large) {
            if (session == null) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        PspCheats.problem ?: "No verified session. Check the game ID and INI.",
                    )
                    TextButton(onClick = { open = false }) { Text("Back") }
                }
            } else {
                CheatPanel(session) { open = false }
            }
        }
    }
}

@Composable
internal fun CheatPanel(
    session: CheatSession,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selection = session.selection
    var rows by remember(session) { mutableStateOf<List<CheatEntry>>(emptyList()) }
    var query by remember(session) { mutableStateOf("") }
    var busy by remember(session) { mutableStateOf(true) }
    var notice by remember(session) { mutableStateOf("") }
    var loaded by remember(session) { mutableStateOf(false) }

    fun authorised(): Boolean {
        val player = ProfileRuntimeResolver.activeIdentity(context)
        return session === PspCheats.session && player.profileId == session.player && player.kind != ProfileKind.JUNIOR
    }
    LaunchedEffect(session) {
        try {
            rows = withContext(Dispatchers.IO) { selection.read() ?: session.boot }
            loaded = true
        } catch (
            e: java.io.IOException,
        ) {
            notice = "Cannot read choices."
        } catch (
            e: IllegalArgumentException,
        ) {
            notice = "Invalid saved definitions."
        } finally {
            busy = false
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !busy && loaded) {
                busy = true
                scope.launch {
                    try {
                        rows =
                            withContext(Dispatchers.IO) {
                                check(authorised())
                                val resolver = context.contentResolver
                                val name =
                                    resolver.query(
                                        uri,
                                        arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
                                    )?.use {
                                        if (it.moveToFirst()) it.getString(0) else null
                                    }.orEmpty()
                                require(name.endsWith(".ini", true))
                                val text =
                                    checkNotNull(resolver.openInputStream(uri)).use { input ->
                                        val bytes = ByteArray(CwCheat.LIMIT + 1)
                                        var n = 0
                                        while (n < bytes.size) {
                                            val count = input.read(bytes, n, bytes.size - n)
                                            if (count < 0) break
                                            require(count > 0)
                                            n += count
                                        }
                                        require(n in 1..CwCheat.LIMIT)
                                        String(bytes, 0, n, Charsets.UTF_8)
                                    }
                                selection.append(rows, text, name != "${selection.disc}.ini")
                            }
                        query = ""
                        notice = "Imported entries are off. Save to keep them."
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        notice = "Check disc ID, duplicates, INI format and the 1 MiB limit."
                    } finally {
                        busy = false
                    }
                }
            }
        }
    val active = remember(session) { session.boot.filter { session.enabled && it.enabled }.map { it.name }.toSet() }
    val filtered = remember(rows, query) { rows.filter { it.name.contains(query.trim(), true) } }
    Column(Modifier.padding(12.dp)) {
        Text("Cheats", style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item {
                Text(selection.adapter.capabilities.format)
                Text("${selection.disc} · ${rows.size} entries · ${active.size} requested at launch")
                Text(
                    "Save, exit to Shelf and launch fresh. Back up progress first. " +
                        "Follow the author’s timing and use one alternative at a time.",
                )
                if (session.blocked) Text("Enable the edition and its cheats in CARTPATCH before relaunching.")
                Row {
                    TextButton(
                        enabled = loaded && !busy,
                        onClick = { picker.launch(arrayOf("*/*")) },
                    ) { Text("Import INI") }
                    TextButton(enabled = loaded && !busy, onClick = {
                        rows = rows.map { it.copy(enabled = false) }
                        notice = "All off in draft."
                    }) { Text("Disable all") }
                }
                if (selection.defaults.isNotEmpty()) {
                    TextButton(enabled = loaded && !busy, onClick = {
                        rows = selection.defaults + rows.drop(selection.defaults.size).map { it.copy(enabled = false) }
                        query = ""
                        notice = "Defaults restored in draft. Save and launch fresh."
                    }) { Text("Restore original defaults") }
                }
                if (rows.isNotEmpty()) {
                    OutlinedTextField(
                        query,
                        { query = it },
                        label = { Text("Find a cheat") },
                        singleLine = true,
                    )
                }
            }
            itemsIndexed(filtered, key = { _, row -> row.name }) { _, row ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(row.enabled, enabled = !busy) { next ->
                        val conflict = if (next) rows.firstOrNull { it.enabled && row.conflicts(it) } else null
                        if (conflict != null) {
                            notice = "Switch off ${conflict.name} first."
                        } else {
                            rows = rows.map { if (it.name == row.name) it.copy(enabled = next) else it }
                            notice = "Unsaved changes"
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(row.enabled, onCheckedChange = null)
                    Column(Modifier.padding(8.dp)) {
                        Text(row.name)
                        if (row.name in active) Text("On at launch", style = MaterialTheme.typography.labelSmall)
                        if (row.notes.isNotEmpty()) {
                            Text(
                                row.notes.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        if (notice.isNotEmpty()) Text(notice, maxLines = 3)
        Row {
            TextButton(onClick = close) { Text("Back") }
            Button(enabled = loaded && !busy && rows.isNotEmpty(), onClick = {
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            check(authorised())
                            selection.save(rows)
                        }
                        notice = "Saved for next fresh launch."
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        notice = "Could not save. Check player and storage."
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Save choices") }
        }
    }
}
