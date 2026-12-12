package com.swordfish.lemuroid.app.gemrating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.lib.library.db.entity.Game

// B3-02 Player Activity screen: a read-only panel over the B2-07 summary.
// All formatting, section building and empty-state decisions live in the pure
// PlayerActivityPresentation core; this file only renders its model. The
// screen never writes anything — PlayerActivityService.load is read-only and
// no ledger or milestone write path is reachable from here.
//
// NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
// .PLAYER_ACTIVITY ("gem/activity", parent GEM) renders PlayerActivityRoute
// with the host's shelf roster; the GEM Menu grid carries the "Player
// Activity" entry (GemLibraryScreen's onOpenPlayerActivity).

/**
 * Host route: loads the summary for the caller's [games] through the read-only
 * B2-07 service and renders it. The library query itself belongs to the host;
 * this route only receives its result.
 */
@Composable
fun PlayerActivityRoute(
    games: List<Game>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val summary = remember(games) { PlayerActivityService(context).load(games) }
    PlayerActivityScreen(summary = summary, onBack = onBack)
}

/** Scrollable Player Activity panel for an already-loaded [summary]. */
@Composable
fun PlayerActivityScreen(
    summary: PlayerActivitySummary,
    onBack: () -> Unit,
) {
    val model = remember(summary) { PlayerActivityPresentation.build(summary, System.currentTimeMillis()) }
    val screenHeight = LocalConfiguration.current.screenHeightDp
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Player Activity",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Column(
                    Modifier.heightIn(max = (screenHeight * 0.62f).dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (model.isEmpty) {
                        Text(
                            model.emptyMessage ?: PlayerActivityPresentation.EMPTY_MESSAGE,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text(
                            "${model.sessionsLabel} · ${model.totalPlayTimeLabel} total",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        model.sections.forEach { section -> PlayerActivitySectionView(section) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    TextButton(onClick = onBack) { Text("Back") }
                }
            }
        }
    }
}

@Composable
private fun PlayerActivitySectionView(section: PlayerActivitySection) {
    Text(section.heading, style = MaterialTheme.typography.titleMedium)
    section.summaryLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    section.rows.forEach { row ->
        Column {
            Text(row.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${row.sessionsLabel} · ${row.playTimeLabel} · Last played: ${row.lastPlayedLabel}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    section.achievementRows.forEach { achievement ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(achievement.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                achievement.statusLabel,
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (achievement.unlocked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}
