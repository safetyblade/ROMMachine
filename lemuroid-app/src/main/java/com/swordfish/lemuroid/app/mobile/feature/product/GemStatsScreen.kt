package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemMilestones
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun GemStatsScreen(
    games: List<Game>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    var receipts by remember { mutableStateOf<List<GemActivityStats.Receipt>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(context, games) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val player = GemRatingLocalStore.open(context).session.profileId
                GemActivityStats(context).receipts(player)
            }
        }
        result.onSuccess { receipts = it }.onFailure { failed = true }
    }
    val tracked = receipts
    val visible = remember(games, tracked) {
        val allowed = games.map { it.cartridgeId }.toSet()
        tracked.orEmpty().filter { it.cartridge in allowed }
    }
    val grouped = remember(visible) { visible.groupBy { it.cartridge } }
    val systems = remember(visible) { visible.groupBy { it.system } }
    val duration = visible.sumOf { it.millis }
    val milestones = GemMilestones.evaluate(grouped.size, visible.size, systems.size, duration)
    LazyColumn(modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("GEM Stats", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("Recorded active Libretro gameplay only. Native engines and earlier playtime are not yet tracked.")
            Text("${games.size} on shelf · ${games.count { it.lastPlayedAt != null }} with play history")
            if (failed) Text("Statistics unavailable. Existing data retained.")
            else if (tracked == null) Text("Loading gameplay records…")
            else Text("${durationText(duration)} recorded · ${visible.size} sessions · ${grouped.size} cartridges")
        }
        if (!failed && tracked != null) {
            item {
                Text("Library achievements", style = MaterialTheme.typography.titleMedium)
                Text("Local play milestones, not in-game or RetroAchievements unlocks.")
            }
            items(milestones, key = { it.id }) { milestone ->
                Column {
                    Text(milestone.title, color = MaterialTheme.colorScheme.primary)
                    Text(milestone.description, style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (milestone.unlocked) "Achieved" else "${milestone.value.coerceAtMost(milestone.target)} / ${milestone.target}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item { Text("By console", style = MaterialTheme.typography.titleMedium) }
            items(systems.entries.sortedByDescending { row -> row.value.sumOf { it.millis } }, key = { it.key }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(cartridgeSystemLabel(row.key))
                    Text(durationText(row.value.sumOf { it.millis }))
                }
            }
            item { Text("Most played cartridges", style = MaterialTheme.typography.titleMedium) }
            items(games.filter { it.cartridgeId in grouped }.sortedByDescending { game ->
                grouped[game.cartridgeId].orEmpty().sumOf { it.millis }
            }, key = { it.cartridgeId }) { game ->
                val records = grouped[game.cartridgeId].orEmpty()
                Column {
                    Text(game.displayName(), style = MaterialTheme.typography.titleMedium)
                    Text("${durationText(records.sumOf { it.millis })} · ${records.size} sessions")
                }
            }
        }
    }
}

private fun durationText(millis: Long): String {
    val minutes = millis / 60_000
    return if (minutes == 0L && millis > 0) "< 1m" else "${minutes / 60}h ${minutes % 60}m"
}
