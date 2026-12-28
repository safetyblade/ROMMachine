package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.library.DiscReview
import com.swordfish.lemuroid.app.shared.library.LibraryHealth
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.library.inspectOrphan
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun HealthReview(
    db: RetrogradeDatabase,
    rows: List<StorageGame>,
    ready: Boolean,
    scan: (() -> Unit)?,
    choose: (() -> Unit)?,
    open: (StorageGame) -> Unit,
    remove: (DiscReview) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val discs = LibraryIndexWork.lastDiscs
    val notes = LibraryIndexWork.lastReview
    var checking by remember(discs) { mutableStateOf(false) }
    var message by remember(discs) { mutableStateOf("") }
    var plan by remember(discs, ready) { mutableStateOf<DiscReview?>(null) }
    VaultSection("Last library refresh")
    var revision by remember(notes) { mutableStateOf(0) }
    androidx.compose.runtime.key(revision) { Text(LibraryHealth.latest(context)) }
    scan?.let { OutlinedButton(enabled = ready && !checking, onClick = it) { Text("Refresh library") } }
    choose?.let { OutlinedButton(enabled = ready && !checking, onClick = it) { Text("Choose original game folder") } }
    if (discs.isNotEmpty()) {
        VaultSection("Disc recovery")
        Text(
            "Restore missing tracks beside their descriptor, then refresh. " +
                "Only unowned descriptors with no remaining tracks can be cleaned separately.",
        )
        if (checking) Text("Checking the folder and other cartridges…")
        if (message.isNotEmpty()) Text(message)
        discs.forEach { (source, name) ->
            val owner = rows.firstOrNull { CartridgeSourceMatch.sameDocument(it.game.fileUri, source) }
            OutlinedButton(onClick = {
                if (owner != null) {
                    open(owner)
                } else {
                    checking = true
                    message = ""
                    scope.launch {
                        try {
                            plan = withContext(Dispatchers.IO) { inspectOrphan(context, db, source) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message =
                                when (e) {
                                    is IllegalStateException -> e.message ?: "Check disc files."
                                    is SecurityException -> "Restore original folder access."
                                    else -> "Check your drive and refresh. No files changed."
                                }
                        } finally {
                            checking = false
                        }
                    }
                }
            }, enabled = !checking && ready) {
                Text(if (owner != null) "Review ${owner.game.displayName()}" else "Inspect $name")
            }
        }
    }
    val missing = rows.filter { InventoryFilter.LOST.matches(it) }
    if (missing.isNotEmpty()) {
        VaultSection("Cartridges needing attention · ${missing.size}")
        missing.forEach { row ->
            SystemToolRow(row.game.displayName(), row.recovery ?: "Inspect location and permissions") { open(row) }
        }
    }
    if (notes.isEmpty()) Text("Refresh to check current folders and see file details.")
    notes.groupBy(LibraryHealth::group).toSortedMap().forEach { (group, entries) ->
        androidx.compose.runtime.key(group, notes) {
            var limit by remember { mutableStateOf(0) }
            OutlinedButton(onClick = { limit = if (limit == 0) 10 else 0 }) {
                Text("$group · ${entries.size} " + if (limit == 0) "▾" else "▴")
            }
            if (limit > 0) {
                val grouped = entries.groupingBy { it }.eachCount()
                grouped.entries.take(limit).forEach { (item, count) ->
                    Text(
                        item.first.substringAfterLast('/') + if (count > 1) " × $count" else "",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (!LibraryHealth.ignored(item)) Text(item.second)
                    if (count == 1 && LibraryHealth.canReview(item) && LibraryHealth.needsAttention(item)) {
                        val acknowledged = remember(revision, item) { LibraryHealth.reviewed(context, item) }
                        TextButton(enabled = ready, onClick = {
                            LibraryHealth.toggle(context, item, notes)
                            revision++
                        }) { Text(if (acknowledged) "Reviewed · undo" else "Mark as reviewed") }
                    }
                }
                if (limit < grouped.size) TextButton(onClick = { limit += 10 }) { Text("More files") }
            }
        }
    }
    plan?.let { reviewed ->
        AlertDialog(
            onDismissRequest = { plan = null },
            title = { Text("Remove orphaned descriptor?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Delete only ${reviewed.name} for all players. No owner or remaining tracks found. " +
                            "Saves stay. Restore from your own copy if needed.",
                    )
                    Text("Missing tracks")
                    reviewed.missing.forEach { Text(it) }
                }
            },
            confirmButton = {
                Button(enabled = ready, onClick = {
                    plan = null
                    remove(reviewed)
                }) { Text("Delete descriptor") }
            },
            dismissButton = { TextButton(onClick = { plan = null }) { Text("Cancel") } },
        )
    }
}
