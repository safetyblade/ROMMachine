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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Stage 3C.03 / B3-05f: Compose renderer for the JUNIOR Playroom screen.
 * Presents one approved cartridge at a time (touch + D-pad/controller Prev/Next
 * navigation), keeps session-limit enforcement disabled per register, and surfaces
 * Manager exit only when authorised by the model.
 */
@Composable
fun JuniorPlayroomScreen(
    model: JuniorPlayroomScreenModel,
    onPlay: (String) -> Unit,
    onOpenManagerSettings: () -> Unit,
    onDismissFirstUseNote: () -> Unit,
    playerName: String? = null,
    artworkContent: (@Composable (String) -> Unit)? = null,
    onRequestManagerExit: (() -> Unit)? = null,
) {
    val allItems =
        remember(model.shelf, model.recentlyPlayed, model.favourites) {
            (model.shelf + model.recentlyPlayed + model.favourites).distinctBy { it.cartridgeId }
        }
    var currentIndex by remember(allItems) { mutableIntStateOf(0) }
    val safeIndex = if (allItems.isEmpty()) 0 else currentIndex.coerceIn(0, allItems.lastIndex)
    val focusedItem = allItems.getOrNull(safeIndex)

    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (playerName != null) "JUNIOR Playroom · $playerName" else "Playroom",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Approved cartridges only · safe play session",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onRequestManagerExit != null) {
                        TextButton(onClick = onRequestManagerExit) {
                            Text("Exit JUNIOR")
                        }
                    }
                }
                if (!model.available) {
                    Text(model.unavailableText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    if (onRequestManagerExit != null) {
                        Button(onClick = onRequestManagerExit, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Profiles")
                        }
                    }
                } else {
                    model.firstUseNote?.let { note ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = onDismissFirstUseNote) { Text("Got it") }
                        }
                    }
                    model.sessionLimitText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    if (focusedItem == null) {
                        Text(
                            "No approved cartridges yet. Ask a Manager to approve cartridges in Profile Manager.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            tonalElevation = 6.dp,
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "Cartridge ${safeIndex + 1} of ${allItems.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                artworkContent?.invoke(focusedItem.cartridgeId)
                                Text(
                                    focusedItem.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Button(
                                    onClick = { onPlay(focusedItem.cartridgeId) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Play")
                                }
                                if (allItems.size > 1) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        TextButton(
                                            onClick = {
                                                currentIndex =
                                                    if (safeIndex > 0) safeIndex - 1 else allItems.lastIndex
                                            },
                                        ) { Text("Previous") }
                                        TextButton(
                                            onClick = {
                                                currentIndex =
                                                    if (safeIndex < allItems.lastIndex) safeIndex + 1 else 0
                                            },
                                        ) { Text("Next") }
                                    }
                                }
                            }
                        }
                    }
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
