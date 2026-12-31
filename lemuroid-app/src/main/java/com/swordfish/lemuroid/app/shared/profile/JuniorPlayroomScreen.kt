package com.swordfish.lemuroid.app.shared.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Stage 3C.03 / Commission 003 (B2): Dedicated themed JUNIOR Playroom.
 *
 * Replaces generic administrative cards with a warm, focused Playroom stage:
 * - Deep velvet-amethyst Playroom backdrop with warm antique-gold accents.
 * - One approved cartridge as the visual centrepiece with bold title & large Play button.
 * - Tactile Previous / Next directional navigation for touch & controllers.
 * - Exactly ONE authenticated Parent / Manager access route (zero competing exit buttons).
 * - Session-limit enforcement remains disabled per register.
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
    consoleLabelLookup: ((String) -> String?)? = null,
    authNotice: String? = null,
    identityContent: (@Composable () -> Unit)? = null,
    identityDetailContent: (@Composable () -> Unit)? = null,
) {
    val allItems =
        remember(model.shelf, model.recentlyPlayed, model.favourites) {
            (model.shelf + model.recentlyPlayed + model.favourites).distinctBy { it.cartridgeId }
        }
    var currentIndex by androidx.compose.runtime.saveable.rememberSaveable(playerName) { mutableIntStateOf(0) }
    val safeIndex = if (allItems.isEmpty()) 0 else currentIndex.coerceIn(0, allItems.lastIndex)
    val focusedItem = allItems.getOrNull(safeIndex)

    // Inherit the active player's selected CARTDECK appearance while keeping Playroom clear and approachable.
    val scheme = MaterialTheme.colorScheme
    val playroomBackdropTop = scheme.background
    val playroomBackdropMid = scheme.surface
    val playroomBackdropBottom = scheme.background
    val stageCardColor = scheme.surfaceVariant
    val goldAccent = scheme.primary
    val onGoldInk = scheme.onPrimary
    val creamInk = scheme.onBackground
    val mutedInk = scheme.onSurfaceVariant
    val subtleBorder = scheme.outline.copy(alpha = 0.65f)

    val parentAccessAction = onRequestManagerExit ?: onOpenManagerSettings
    var showIdentity by remember(playerName) { mutableStateOf(false) }
    if (showIdentity && identityContent != null) {
        BackHandler { showIdentity = false }
        Column(
            Modifier
                .fillMaxSize()
                .background(playroomBackdropTop)
                .statusBarsPadding()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "My Playroom identity",
                style = MaterialTheme.typography.headlineSmall,
                color = goldAccent,
            )
            Surface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = stageCardColor,
                border = BorderStroke(1.dp, subtleBorder),
            ) {
                Column(
                    Modifier.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (identityDetailContent ?: identityContent).invoke()
                }
            }
            Button(
                onClick = { showIdentity = false },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = goldAccent, contentColor = onGoldInk),
            ) { Text("Back to Playroom") }
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 600.dp || com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(playroomBackdropTop, playroomBackdropMid, playroomBackdropBottom),
                        ),
                    )
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(if (compact) 4.dp else 14.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Single clean Playroom header + ONE authenticated Parent / Manager lock route
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = stageCardColor,
                        border = BorderStroke(1.dp, subtleBorder),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (identityContent != null) {
                                TextButton(onClick = { showIdentity = true }) {
                                    identityContent()
                                }
                            }
                            Text(
                                text = if (playerName != null) "$playerName's Playroom" else "JUNIOR Playroom",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = goldAccent,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = parentAccessAction,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, subtleBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = creamInk),
                    ) {
                        Text(
                            text = "Parent / Manager",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                if (!authNotice.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.errorContainer,
                        border = BorderStroke(1.dp, goldAccent.copy(alpha = 0.7f)),
                    ) {
                        Text(
                            text = authNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                if (!model.available) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = stageCardColor,
                        border = BorderStroke(1.dp, subtleBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = model.unavailableText.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = creamInk,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = parentAccessAction,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = goldAccent,
                                        contentColor = onGoldInk,
                                    ),
                            ) {
                                Text("Open Profiles", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    if (focusedItem == null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = stageCardColor,
                            border = BorderStroke(1.dp, subtleBorder),
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Ready for your first game",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = goldAccent,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Ask a Parent or Manager to approve cartridges for this Playroom.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = mutedInk,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        // Centrepiece Cartridge Stage
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(26.dp),
                            color = stageCardColor,
                            border = BorderStroke(1.5.dp, subtleBorder),
                            shadowElevation = 8.dp,
                        ) {
                            Column(
                                modifier = Modifier.padding(if (compact) 6.dp else 24.dp),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Cartridge ${safeIndex + 1} of ${allItems.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = mutedInk,
                                )

                                Box(
                                    modifier =
                                        Modifier
                                            .widthIn(
                                                max =
                                                    if (compact) {
                                                        (this@BoxWithConstraints.maxHeight * 0.20f).coerceIn(
                                                            52.dp,
                                                            92.dp,
                                                        )
                                                    } else {
                                                        176.dp
                                                    },
                                            ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    artworkContent?.invoke(focusedItem.cartridgeId)
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = focusedItem.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = creamInk,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    consoleLabelLookup?.invoke(focusedItem.cartridgeId)?.let { console ->
                                        Text(
                                            text = console,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = goldAccent,
                                        )
                                    }
                                }

                                Spacer(Modifier.height(2.dp))

                                Button(
                                    onClick = { onPlay(focusedItem.cartridgeId) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors =
                                        ButtonDefaults.buttonColors(
                                            containerColor = goldAccent,
                                            contentColor = onGoldInk,
                                        ),
                                ) {
                                    Text(
                                        text = "Play",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }

                                if (allItems.size > 1) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                currentIndex =
                                                    if (safeIndex > 0) safeIndex - 1 else allItems.lastIndex
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, subtleBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = creamInk),
                                        ) {
                                            Text("Previous")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                currentIndex =
                                                    if (safeIndex < allItems.lastIndex) safeIndex + 1 else 0
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, subtleBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = creamInk),
                                        ) {
                                            Text("Next")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    model.firstUseNote?.let { note ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = stageCardColor.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, subtleBorder),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mutedInk,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onDismissFirstUseNote) {
                                    Text("Got it", color = goldAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
