package com.swordfish.lemuroid.app.gemrating

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverPicture
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeArtworkRequest
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.coverPlacement
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.shelfPresentationTitle
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PlayerActivityRoute(
    games: List<Game>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val result by produceState<Result<PlayerActivitySummary>?>(null, games) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { PlayerActivityService(context).load(games) } }
    }
    val summary = result?.getOrNull()
    val covers = remember(games) { games.associateBy { it.cartridgeId } }
    val now = remember(summary) { System.currentTimeMillis() }
    val format = PlayerActivityPresentation
    val days = remember(summary) { format.dailyTotals(summary?.history.orEmpty()) }
    val query = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val groups =
        remember(summary, covers, query.value) {
            if (summary == null) emptyList() else activityGroups(summary, covers.keys, query.value)
        }
    LazyColumn(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { TextButton(onClick = onBack) { Text("‹ GEM") } }
        if (summary == null) {
            item { Text(if (result == null) "Loading play history…" else "Play history unavailable for this profile.") }
        } else if (summary.perCartridge.isEmpty()) {
            item { Text(format.EMPTY_MESSAGE) }
        } else {
            item {
                Surface(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Total play time", style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (summary.totalPlayMillis > 0) {
                                format.formatPlayTime(summary.totalPlayMillis)
                            } else {
                                "Time unavailable"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        val count = summary.cartridgesPlayed
                        val gamesLabel = if (count == 1) "1 game" else "$count games"
                        Text("$gamesLabel played · ${format.formatSessions(summary.totalSessions)}")
                    }
                }
            }
            if (days.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth().focusable()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Recent active days", style = MaterialTheme.typography.titleMedium)
                            val peak = days.maxOf { it.value }
                            days.forEach { (day, millis) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(format.formatLastPlayed(day, now))
                                    Text(format.formatPlayTime(millis))
                                }
                                Box(
                                    Modifier.fillMaxWidth(millis.toFloat() / peak).height(5.dp)
                                        .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small),
                                )
                            }
                        }
                    }
                }
            }
            if (groups.isEmpty()) item { Text("No played games remain in your library. Your history is saved.") }
            groups.forEach { (title, rows) ->
                if (title == "All games") {
                    item {
                        androidx.compose.material3.OutlinedTextField(
                            value = query.value,
                            onValueChange = { query.value = it.take(100) },
                            label = { Text("Search all games") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item { Text(title, style = MaterialTheme.typography.titleLarge) }
                if (rows.isEmpty()) item { Text("No matching games. Try another title or console.") }
                items(rows, key = { "$title-${it.cartridgeId}" }) { row ->
                    Card(Modifier.fillMaxWidth().focusable()) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val console = cartridgeSystemLabel(row.systemId).ifBlank { "Game" }
                            val art = covers[row.cartridgeId]
                            Surface(Modifier.size(56.dp, 72.dp), shape = MaterialTheme.shapes.small) {
                                if (art?.displayCoverUrl() != null) {
                                    val request = remember(art) { cartridgeArtworkRequest(context, art, 0, true) }
                                    CoverPicture(request, coverPlacement(art.cartridgeId), art.systemId) {}
                                } else {
                                    Box(contentAlignment = Alignment.Center) { Text(console) }
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    shelfPresentationTitle(format.displayTitle(row)),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "$console · ${format.formatLastPlayed(row.lastPlayedAt, now)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                val time =
                                    if (row.playMillis > 0) {
                                        format.formatPlayTime(row.playMillis)
                                    } else {
                                        "Time unavailable"
                                    }
                                Text(
                                    "$time · ${format.formatSessions(row.sessions)}",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun activityGroups(
    summary: PlayerActivitySummary,
    library: Set<String>,
    query: String,
): List<Pair<String, List<CartridgeActivity>>> {
    val visible = summary.perCartridge.filter { it.cartridgeId in library }
    if (visible.isEmpty()) return emptyList()

    fun title(row: CartridgeActivity) = shelfPresentationTitle(PlayerActivityPresentation.displayTitle(row))
    val term = query.trim()
    val matches =
        visible.filter {
            title(it).contains(term, true) ||
                it.systemId.contains(term, true) ||
                cartridgeSystemLabel(it.systemId).contains(term, true)
        }
    return listOf(
        "Recently played" to visible.take(10),
        "Most played" to PlayerActivityPresentation.mostPlayed(summary.copy(perCartridge = visible)),
        "Favourites" to visible.filter { it.isFavorite },
        "All games" to matches.sortedBy { title(it).lowercase() },
    ).filter { it.first == "All games" || it.second.isNotEmpty() }
}
