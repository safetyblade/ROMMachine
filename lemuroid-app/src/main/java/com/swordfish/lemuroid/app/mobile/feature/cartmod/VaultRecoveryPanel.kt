package com.swordfish.lemuroid.app.mobile.feature.cartmod

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun VaultRecoveryPanel(
    games: List<Game>,
    visibility: VaultVisibility,
    enabled: Boolean,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hidden by visibility.hidden.collectAsState()
    var removed by remember { mutableStateOf<List<PcCartridgeStore.RemovedMedia>>(emptyList()) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var purgeCandidate by remember { mutableStateOf<PcCartridgeStore.RemovedMedia?>(null) }
    LaunchedEffect(revision, games) {
        try {
            removed = withContext(Dispatchers.IO) { PcCartridgeStore(context.filesDir).removedMedia() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Recovery list could not be read. No files changed."
        }
    }
    WorkshopPanel(
        "Hidden cartridges & Recently deleted",
        "Restore without deleting saved progress",
        initiallyExpanded = true,
    ) {
        val removedIds = removed.map { it.id.toString() }.toSet()
        val hiddenGames = games.filter { it.cartridgeId in hidden && it.cartridgeId !in removedIds }
        if (hiddenGames.isEmpty()) Text("No hidden cartridges.")
        hiddenGames.forEach { game ->
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && !busy,
                onClick = {
                    if (!visibility.setHidden(game.cartridgeId, false)) message = "Could not restore visibility."
                },
            ) { Text("Show on Shelf · " + game.displayName()) }
        }
        if (removed.isEmpty()) Text("No recently deleted managed PC media.")
        removed.filter { !it.verified }.forEach { item ->
            Text(
                "Unverified recovery record · " + item.title +
                    " — it could not be verified as managed media, so it cannot be restored or permanently" +
                    " deleted. It is shown here rather than hidden, and no files have been changed.",
            )
        }
        removed.filter { it.verified }.forEach { item ->
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                LibraryIndexWork.refreshLock.withLock {
                                    check(
                                        GameProcessLock.withIdleAccess(context.applicationContext) {
                                            PcCartridgeStore(context.filesDir).restoreMedia(item.id)
                                        },
                                    )
                                }
                            }
                            val shown = visibility.setHidden(item.id.toString(), false)
                            onRefresh()
                            revision++
                            message =
                                if (shown) {
                                    "Media restored. Refreshing Shelf."
                                } else {
                                    "Media restored. Use Hidden cartridges to show it after refresh."
                                }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = "Restore failed. Recovery media retained if not already restored."
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Restore · " + item.title) }
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && !busy,
                onClick = { purgeCandidate = item },
            ) { Text("Delete permanently · " + item.title) }
        }
        Text(
            "Recently deleted retains the original media and does not reclaim space until it is restored or " +
                "permanently deleted. Permanent deletion frees the media storage and cannot be undone. " +
                "It deletes only the quarantined media: the installed environment and saves are not touched.",
        )
        if (message.isNotBlank()) Text(message)
    }
    purgeCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { if (!busy) purgeCandidate = null },
            title = { Text("Permanently delete this media?") },
            text = {
                Text(
                    candidate.title + " and its quarantined media files will be permanently deleted. " +
                        "This frees the media storage and cannot be undone. " +
                        "The game's installed environment and saves will not be deleted.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    LibraryIndexWork.refreshLock.withLock {
                                        check(
                                            GameProcessLock.withIdleAccess(context.applicationContext) {
                                                PcCartridgeStore(context.filesDir).purgeMedia(candidate.id)
                                            },
                                        )
                                    }
                                }
                                purgeCandidate = null
                                onRefresh()
                                revision++
                                message = "Media permanently deleted. Storage freed."
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                purgeCandidate = null
                                message = "Permanent delete failed. Recovery media retained if not already deleted."
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Delete permanently") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { purgeCandidate = null }) { Text("Cancel") }
            },
        )
    }
}
