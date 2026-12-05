package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05f: thin Compose renderer for the JUNIOR Playroom screen, in the B2
 * panel pattern. It draws exactly what [JuniorPlayroomScreenCore] derived
 * from the B2-11 surface: the curated shelf, Recently Played and Favourites.
 *
 * Manager affordances render ONLY when the model says they are visible. The
 * session limit, when present, is plain information text — there is no
 * countdown and nothing here can block play (enforcement is on owner-policy
 * hold). A non-Junior profile gets the surface's own truthful unavailable
 * message, not an empty shelf.
 *
 * // NAV HOOK — WIRED as a destination on integration/wave3-consolidated
 * (Phase B): MainRoute.JUNIOR_PLAYROOM ("junior/playroom", parent HOME)
 * renders this screen via Wave3Hosts.JuniorPlayroomDestination, reached
 * from the Profile Manager. NOT mounted as the literal home surface: the
 * missing piece is ProfileSessionCoordinator's activation policy, which is
 * deliberately { false } in-tree — no new session can be activated until
 * per-profile storage and all launch guards exist. Junior content
 * approvals also have no store yet, so the policy config runs empty and
 * default-denies, as PREP-08 designed.
 */
@Composable
fun JuniorPlayroomScreen(
    model: JuniorPlayroomScreenModel,
    onPlay: (String) -> Unit,
    onOpenManagerSettings: () -> Unit,
    onDismissFirstUseNote: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Playroom",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!model.available) {
                    Text(model.unavailableText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                } else {
                    model.firstUseNote?.let { note ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(note, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = onDismissFirstUseNote) { Text("Got it") }
                        }
                    }
                    model.sessionLimitText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    PlayroomSection(title = "Shelf", items = model.shelf, onPlay = onPlay)
                    PlayroomSection(title = "Recently Played", items = model.recentlyPlayed, onPlay = onPlay)
                    PlayroomSection(title = "Favourites", items = model.favourites, onPlay = onPlay)
                    if (model.showManagerAffordances) {
                        Button(onClick = onOpenManagerSettings, modifier = Modifier.fillMaxWidth()) {
                            Text("Manager settings")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayroomSection(
    title: String,
    items: List<PlayroomItemModel>,
    onPlay: (String) -> Unit,
) {
    if (items.isEmpty()) return
    Text(title, style = MaterialTheme.typography.bodyMedium)
    items.forEach { item ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onPlay(item.cartridgeId) }) { Text("Play") }
        }
    }
}
