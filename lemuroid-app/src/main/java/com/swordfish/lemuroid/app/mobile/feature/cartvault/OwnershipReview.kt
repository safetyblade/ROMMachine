package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.library.OwnershipKind
import com.swordfish.lemuroid.app.shared.library.OwnershipPair
import com.swordfish.lemuroid.app.shared.library.confirmOwnership
import com.swordfish.lemuroid.app.shared.library.ownershipPairs
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun OwnershipReview(
    database: RetrogradeDatabase,
    enabled: Boolean,
    approve: suspend () -> Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revision by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<OwnershipPair?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val pairs by produceState(emptyList<OwnershipPair>(), database, revision) {
        value = withContext(Dispatchers.IO) { database.ownershipPairs(context) }
    }
    if (status.isNotEmpty()) Text(status)
    if (pairs.isEmpty()) return
    OutlinedButton(enabled = enabled && !busy, onClick = { expanded = !expanded }) {
        Text("Review protected cartridges · ${pairs.size}")
    }
    if (!expanded) return
    Text("Two registrations share an identity. Other games can refresh. If unsure, keep both protected.")
    pairs.forEach { pair ->
        val (live, old, reason) = pair
        Card {
            Column(Modifier.padding(12.dp)) {
                Text(live.displayName(), style = MaterialTheme.typography.titleMedium)
                Text(reason.reason)
                Text("Current · ${live.systemId.uppercase()} · ${live.fileName}")
                Text("Earlier · ${old.systemId.uppercase()} · ${old.fileName}")
                if (reason.proven) {
                    Text("Refresh to reconcile this matching registration.")
                } else if (reason == OwnershipKind.DETACHED || reason == OwnershipKind.SYSTEM ||
                    reason == OwnershipKind.METADATA
                ) {
                    Text("Kept separate. Copy the refresh report for Support. Do not uninstall either copy.")
                } else if (selected != pair) {
                    OutlinedButton(enabled = enabled && !busy, onClick = { selected = pair }) {
                        Text("These are the same cartridge")
                    }
                } else {
                    Text(
                        "Only confirm if you recognise both sources. The current file and identity stay in place. " +
                            "Earlier favourites, play date and missing custom details will be restored. No files move.",
                    )
                    OutlinedButton(enabled = enabled && !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                if (!approve()) {
                                    status = "Manager approval required."
                                    return@launch
                                }
                                val done =
                                    withContext(Dispatchers.IO) {
                                        LibraryIndexWork.refreshLock.withLock {
                                            GameProcessLock.withIdleAccess(context) {
                                                database.confirmOwnership(context, pair)
                                            }
                                        }
                                    }
                                status = if (done) "Confirmed. Refresh now." else "Close the game first."
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                status = "Could not confirm this pair. Refresh and check the registrations again."
                            } finally {
                                selected = null
                                busy = false
                                revision++
                            }
                        }
                    }) { Text("Confirm matching cartridge") }
                    OutlinedButton(enabled = !busy, onClick = { selected = null }) { Text("Keep both protected") }
                }
            }
        }
    }
}
