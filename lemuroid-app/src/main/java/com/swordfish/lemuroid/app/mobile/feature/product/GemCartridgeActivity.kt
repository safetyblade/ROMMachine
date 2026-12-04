package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemMilestones
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.GemShelfPresentation
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Read-only projection of the same receipts used by My Gems. Never counts launch history as playtime. */
@Composable
internal fun GemCartridgeActivity(game: Game) {
    val context = LocalContext.current.applicationContext
    val revision = GemShelfPresentation.revision.collectAsState().value
    var recorded by remember(game.cartridgeId) { mutableStateOf<List<GemActivityStats.Receipt>?>(null) }
    var completed by remember(game.cartridgeId) { mutableStateOf(false) }
    var failed by remember(game.cartridgeId) { mutableStateOf(false) }
    LaunchedEffect(game.cartridgeId, revision) {
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    check(!PlayerProfile.MULTI_PLAYER_ENABLED)
                    val player = GemRatingLocalStore.open(context).session.profileId
                    val rows = GemActivityStats(context).receipts(player).filter { it.cartridge == game.cartridgeId }
                    rows to (game.cartridgeId in GemAchievementLedger(context, player).snapshot().completed)
                }
            }
        result.onSuccess {
            recorded = it.first
            completed = it.second
            failed = false
        }.onFailure { failed = true }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Your activity",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            val rows = recorded
            when {
                failed -> Text("Personal statistics unavailable.")
                rows == null -> Text("Loading recorded activity…")
                rows.isEmpty() -> Text("No recorded gameplay yet. Earlier playtime is not tracked.")
                else -> {
                    val total = rows.sumOf { it.millis }
                    val minutes = total / 60_000
                    val time = if (minutes == 0L && total > 0) "Under 1m" else "${minutes / 60}h ${minutes % 60}m"
                    val sessions = rows.count { it.millis >= GemMilestones.QUALIFYING_MS }
                    Text("$time recorded · $sessions qualifying sessions")
                    Text(
                        "Last recorded: ${DateFormat.getDateTimeInstance().format(Date(rows.maxOf { it.lastPlayed }))}",
                    )
                    if (completed) Text("Completed · self-reported")
                }
            }
        }
    }
}
