package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemAchievementReview
import com.swordfish.lemuroid.app.gemrating.GemMilestones
import com.swordfish.lemuroid.app.gemrating.GemShelfPresentation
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
    var result by remember(games) { mutableStateOf<GemAchievementReview.Result?>(null) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf("Library") }
    var filter by remember { mutableStateOf("All") }
    var selected by remember { mutableStateOf<String?>(null) }
    var console by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val revision = GemShelfPresentation.revision.collectAsState().value
    LaunchedEffect(context, games, refresh, revision) {
        val loaded =
            withContext(Dispatchers.IO) {
                runCatching { GemAchievementReview.review(context, games) }
            }
        loaded.onSuccess {
            result = it
            failed = false
        }.onFailure { failed = true }
    }
    val reviewed = result
    val rows = reviewed?.receipts.orEmpty()
    val grouped = rows.groupBy { it.cartridge }
    val systems = rows.groupBy { it.system }
    val duration = rows.sumOf { it.millis }
    val milestones = reviewed?.progress.orEmpty()
    val earned = reviewed?.snapshot?.earned.orEmpty()
    val library = milestones.filter { it.system == null }
    val mastery = milestones.filter { it.system != null }.groupBy { requireNotNull(it.system) }
    val recent = milestones.filter { it.id in earned }.sortedByDescending { earned[it.id] }.take(3)
    val filtered =
        (if (category == "Library") library else mastery[console].orEmpty()).filter {
            when (filter) {
                "Earned" -> it.id in earned
                "In progress" -> it.available && it.id !in earned
                else -> true
            }
        }
    LazyColumn(
        modifier.fillMaxWidth().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Achievements", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("GEM library milestones and console mastery", style = MaterialTheme.typography.titleMedium)
            if (failed) {
                if (com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.MULTI_PLAYER_ENABLED) {
                    Text("Connect your player profile to see achievements.")
                } else {
                    Text("Achievements unavailable. Existing progress is safe.")
                    TextButton(onClick = { refresh++ }) { Text("Try again") }
                }
            } else if (reviewed == null) {
                Text("Loading gameplay records…")
            } else {
                if (games.isEmpty()) {
                    Text("Add games to your shelf to start tracking play.")
                } else if (rows.isEmpty()) {
                    Text("No recorded play yet. Play a game with session tracking to begin.")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Recorded time", durationText(duration), Modifier.weight(1f))
                    StatTile(
                        "Sessions",
                        rows.count { it.millis >= GemMilestones.QUALIFYING_MS }.toString(),
                        Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Cartridges", grouped.size.toString(), Modifier.weight(1f))
                    StatTile("Consoles", systems.size.toString(), Modifier.weight(1f))
                }
                Text(
                    "Measured host activity only. Earlier playtime and unsupported hosts are not tracked.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (!failed && reviewed != null) {
            if (recent.isNotEmpty()) {
                item { Text("Recently earned", style = MaterialTheme.typography.titleMedium) }
                items(recent, key = { "recent:${it.id}" }) { milestone ->
                    AchievementRow(
                        milestone,
                        earned[milestone.id],
                        expanded = selected == milestone.id,
                        onSelect = { selected = if (selected == milestone.id) null else milestone.id },
                    )
                }
            }
            item {
                val available = library.count { it.available || it.id in earned }
                Text(
                    "Library achievements · ${library.count { it.id in earned }} / $available",
                    style = MaterialTheme.typography.titleMedium,
                )
                val unavailable = library.count { !it.available && it.id !in earned }
                if (unavailable > 0) Text("$unavailable milestones await tracking support.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = category == "Library",
                        onClick = { category = "Library" },
                        label = { Text("Library") },
                        modifier = Modifier.gemFocusTarget(),
                    )
                    FilterChip(
                        selected = category == "Console",
                        onClick = { category = "Console" },
                        label = { Text("Console mastery") },
                        modifier = Modifier.gemFocusTarget(),
                    )
                }
            }
            if (category == "Console") {
                items(
                    mastery.entries.sortedBy { cartridgeSystemLabel(it.key) },
                    key = { "console:${it.key}" },
                ) { entry ->
                    val count = entry.value.count { it.id in earned }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(cartridgeSystemLabel(entry.key), style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                entry.value.forEach {
                                    GemAchievementBadge(
                                        it.tier,
                                        it.id in earned,
                                        modifier = Modifier.size(40.dp),
                                        category = it.category,
                                    )
                                }
                            }
                            Text("$count / ${entry.value.size} earned")
                            TextButton(
                                onClick = { console = if (console == entry.key) null else entry.key },
                                modifier = Modifier.gemFocusTarget(),
                            ) { Text(if (console == entry.key) "Hide milestones" else "View milestones") }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("All", "Earned", "In progress").forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option) },
                            modifier = Modifier.gemFocusTarget(),
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        when {
                            category == "Console" && mastery.isEmpty() -> "No console milestones available yet."
                            category == "Console" && console == null -> "Choose a console to see its milestones."
                            filter == "Earned" -> "No achievements earned in this selection yet."
                            else -> "No matching milestones."
                        },
                    )
                }
            }
            items(filtered, key = { "badge:${it.id}" }) { milestone ->
                AchievementRow(
                    milestone,
                    earned[milestone.id],
                    expanded = selected == milestone.id,
                    onSelect = { selected = if (selected == milestone.id) null else milestone.id },
                )
            }
            item { Text("Playtime by console", style = MaterialTheme.typography.titleMedium) }
            items(
                systems.entries.sortedByDescending {
                        row ->
                    row.value.sumOf { it.millis }
                },
                key = { "time:${it.key}" },
            ) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(cartridgeSystemLabel(row.key))
                    Text(durationText(row.value.sumOf { it.millis }))
                }
            }
            item { Text("Games with recorded activity", style = MaterialTheme.typography.titleMedium) }
            items(
                games.filter { it.cartridgeId in grouped }.sortedByDescending { game ->
                    grouped[game.cartridgeId].orEmpty().sumOf { it.millis }
                },
                key = { "game:${it.cartridgeId}" },
            ) { game ->
                val records = grouped[game.cartridgeId].orEmpty()
                val sessions = records.count { it.millis >= GemMilestones.QUALIFYING_MS }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(game.displayName(), style = MaterialTheme.typography.titleMedium)
                        Text("${durationText(records.sumOf { it.millis })} · $sessions qualifying sessions")
                        if (sessions > 0) {
                            val complete = game.cartridgeId in reviewed.snapshot.completed
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val saved =
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    GemAchievementLedger(context, reviewed.player)
                                                        .setCompleted(game.cartridgeId, !complete)
                                                }
                                            }
                                        if (saved.isSuccess) refresh++ else failed = true
                                    }
                                },
                                modifier = Modifier.gemFocusTarget(),
                            ) {
                                Text(
                                    if (complete) {
                                        "Completed (self-reported) · Undo"
                                    } else {
                                        "Mark complete (self-reported)"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Card(modifier.padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AchievementRow(
    milestone: GemMilestones.Progress,
    earnedAt: Long?,
    expanded: Boolean,
    onSelect: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GemAchievementBadge(milestone.tier, earnedAt != null, category = milestone.category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    milestone.system?.let { "${cartridgeSystemLabel(it)} · ${milestone.title}" } ?: milestone.title,
                    style = MaterialTheme.typography.titleMedium,
                )
                val state =
                    when {
                        earnedAt != null -> "Earned"
                        !milestone.available -> "Tracking unavailable"
                        else -> "${milestone.value.coerceAtMost(milestone.target)} / ${milestone.target}"
                    }
                Text("${milestone.tier.label()} · $state", style = MaterialTheme.typography.bodySmall)
                if (expanded) {
                    Text(milestone.description, style = MaterialTheme.typography.bodySmall)
                    earnedAt?.let {
                        Text(
                            java.text.DateFormat.getDateInstance().format(java.util.Date(it)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                TextButton(onClick = onSelect, modifier = Modifier.gemFocusTarget()) {
                    Text(if (expanded) "Hide details" else "Details")
                }
            }
        }
    }
}

private fun durationText(millis: Long): String {
    val minutes = millis / 60_000
    return if (minutes == 0L && millis > 0) "< 1m" else "${minutes / 60}h ${minutes % 60}m"
}
