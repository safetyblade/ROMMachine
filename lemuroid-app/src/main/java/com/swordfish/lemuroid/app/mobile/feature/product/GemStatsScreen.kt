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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemMilestones
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GemStatsScreen(
    games: List<Game>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    var receipts by remember { mutableStateOf<List<GemActivityStats.Receipt>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var playerId by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(emptyList<GemMilestones.Progress>()) }
    var snapshot by remember { mutableStateOf(GemAchievementLedger.Snapshot()) }
    var category by remember { mutableStateOf("Library") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(context, games, refresh) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val local = GemRatingLocalStore.open(context)
                val player = local.session.profileId
                val all = GemActivityStats(context).receipts(player)
                val allowed = games.map { it.cartridgeId }.toSet()
                val visible = all.filter { it.cartridge in allowed }
                val ledger = GemAchievementLedger(context, player)
                val completed = ledger.snapshot().completed.intersect(visible.filter { it.millis >= GemMilestones.QUALIFYING_MS }.map { it.cartridge }.toSet())
                val ratings = local.repository.snapshot(local.session).records.count { it.score != null }
                val current = GemMilestones.evaluate(
                    GemMilestones.fromReceipts(visible, ratings, completed.size, games.map { it.systemId }.toSet()),
                )
                Triple(player, visible, current to ledger.reconcile(current))
            }
        }
        result.onSuccess {
            playerId = it.first
            receipts = it.second
            progress = it.third.first
            snapshot = it.third.second
            failed = false
        }.onFailure { failed = true }
    }
    val tracked = receipts
    val visible = remember(games, tracked) {
        val allowed = games.map { it.cartridgeId }.toSet()
        tracked.orEmpty().filter { it.cartridge in allowed }
    }
    val grouped = remember(visible) { visible.groupBy { it.cartridge } }
    val systems = remember(visible) { visible.groupBy { it.system } }
    val duration = visible.sumOf { it.millis }
    val milestones = progress.filter { (it.system == null) == (category == "Library") }
    LazyColumn(modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("GEM Stats", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("Recorded host activity: Libretro, ARMSX2, Cemu and Xenia. Other hosts and earlier playtime are not tracked.")
            Text("${games.size} on shelf · ${games.count { it.lastPlayedAt != null }} with play history")
            if (failed) Text("Statistics unavailable. Existing data retained.")
            else if (tracked == null) Text("Loading gameplay records…")
            else Text("${durationText(duration)} recorded · ${visible.count { it.millis >= GemMilestones.QUALIFYING_MS }} qualifying sessions · ${grouped.size} cartridges")
        }
        if (!failed && tracked != null) {
            item {
                Text("Achievements", style = MaterialTheme.typography.titleMedium)
                Text("Local milestones · one minute of recorded activity qualifies a session.")
                Row {
                    TextButton(onClick = { category = "Library" }) { Text("Library") }
                    TextButton(onClick = { category = "Console" }) { Text("Console mastery") }
                }
                Text("${milestones.count { it.id in snapshot.earned }} / ${milestones.size} earned")
            }
            items(milestones, key = { it.id }) { milestone ->
                Column {
                    Text(
                        milestone.system?.let { "${cartridgeSystemLabel(it)} · ${milestone.title}" } ?: milestone.title,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text("${milestone.tier.name.lowercase().replaceFirstChar { it.uppercase() }} · ${milestone.description}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        when {
                            milestone.id in snapshot.earned -> "Achieved"
                            !milestone.available -> "Tracking not available yet"
                            else -> "${milestone.value.coerceAtMost(milestone.target)} / ${milestone.target}"
                        },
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
                    Text("${durationText(records.sumOf { it.millis })} · ${records.count { it.millis >= GemMilestones.QUALIFYING_MS }} qualifying sessions")
                    val owner = playerId
                    if (owner != null && records.any { it.millis >= GemMilestones.QUALIFYING_MS }) {
                        val complete = game.cartridgeId in snapshot.completed
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        runCatching { GemAchievementLedger(context, owner).setCompleted(game.cartridgeId, !complete) }
                                    }
                                    if (saved.isSuccess) refresh++ else failed = true
                                }
                            },
                        ) { Text(if (complete) "Completed (self-reported) · Undo" else "Mark complete (self-reported)") }
                    }
                }
            }
        }
    }
}

private fun durationText(millis: Long): String {
    val minutes = millis / 60_000
    return if (minutes == 0L && millis > 0) "< 1m" else "${minutes / 60}h ${minutes % 60}m"
}
