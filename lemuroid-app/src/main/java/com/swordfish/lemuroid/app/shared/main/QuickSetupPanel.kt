package com.swordfish.lemuroid.app.shared.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal object QuickSetupStyles {
    val dualStickShooters = setOf("Shooter", "First-person shooter", "Third-person shooter")
    val racers = setOf("Racing", "Arcade racing", "Simulation racing")
    val options =
        listOf(
            "General", "Action", "Adventure", "Shooter", "First-person shooter", "Third-person shooter",
            "Arcade / rail shooter", "Racing", "Arcade racing", "Simulation racing", "Platform", "Fighting",
            "Sports", "Role-Playing", "Strategy", "Card / Board", "Puzzle", "Simulation", "Music",
            "Horror / Stealth", "Party", "Roguelike", "Collection", "Educational", "Other",
        )
}

@Composable
internal fun QuickSetupPanel(
    game: Game,
    gameStyle: String,
    styles: List<String>,
    controller: String,
    controllers: List<String>,
    recommendedController: String,
    offerTouchPressure: Boolean,
    reducedTouchPressure: Boolean,
    onTouchPressure: (Boolean) -> Unit,
    suggestion: Triple<String, String, String>?,
    selectedSource: String,
    error: String?,
    onStyle: (String) -> Unit,
    onUseSuggestion: () -> Unit,
    onController: (String) -> Unit,
    onApply: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
) {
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
                    "Intelligent Quick Setup",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Column(
                    Modifier.heightIn(max = (screenHeight * 0.49f).dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CartridgeFront(game, Modifier.width(78.dp), offline = true, showWordmark = false)
                        Column(Modifier.weight(1f)) {
                            Text(
                                game.displayName().replace(
                                    Regex(
                                        "\\.(?:iso|xiso|chd|rvz|gcm|bin|cue|wbfs|cso|zip|7z)$",
                                        RegexOption.IGNORE_CASE,
                                    ),
                                    "",
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(cartridgeSystemLabel(game.systemId), style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (gameStyle == "General" && selectedSource == "player") {
                                    "No confirmed game type · general controls"
                                } else {
                                    if (selectedSource == "player") "Your selection" else selectedSource
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (suggestion != null && suggestion.first != gameStyle) {
                        TextButton(onClick = onUseSuggestion) {
                            Text("Use ${suggestion.first} · ${suggestion.second}")
                        }
                    }
                    Text("Game style", style = MaterialTheme.typography.titleMedium)
                    styles.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { style ->
                                FilterChip(
                                    selected = style == gameStyle,
                                    onClick = { onStyle(style) },
                                    label = { Text(if (style == "Platform") "Platformer" else style) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    Text("Controller layout", style = MaterialTheme.typography.titleMedium)
                    controllers.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { option ->
                                FilterChip(
                                    selected = option == controller,
                                    onClick = { onController(option) },
                                    label = {
                                        Text(if (option == recommendedController) "$option · Recommended" else option)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    if (offerTouchPressure) {
                        Text("Trigger pressure", style = MaterialTheme.typography.titleMedium)
                        FilterChip(
                            selected = !reducedTouchPressure,
                            onClick = { onTouchPressure(false) },
                            label = { Text("Keep current pressure · Recommended") },
                        )
                        FilterChip(
                            selected = reducedTouchPressure,
                            onClick = { onTouchPressure(true) },
                            label = { Text("50% on touch triggers") },
                        )
                        Text("Physical trigger travel stays available.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Pressure: retain current settings", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        if (recommendedController.startsWith("MotionARC")) {
                            "A compatible engine and controller route is available for this style."
                        } else {
                            "Standard is the safe general-purpose choice. Other supported layouts remain optional."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("Play with setup") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCancel) { Text("Cancel") }
                    TextButton(onClick = onSkip) { Text("Skip and play") }
                }
            }
        }
    }
}
