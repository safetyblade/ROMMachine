package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance

internal val LocalFightButtons = compositionLocalOf { emptyMap<String, String>() }

// Match FightDEX tokenResolver's SCII positions before applying the player's hardware remap.
internal fun fightNotation(
    raw: String,
    sc2: Boolean,
    buttons: Map<String, String>,
): String {
    if (!sc2) return raw
    return Regex("""\[([ABGK])]""").replace(soulcaliburCommand(raw)) {
        val action = it.groupValues[1]
        val face = mapOf("A" to "X", "B" to "Y", "K" to "B", "G" to "A").getValue(action)
        "[${buttons[face] ?: action}]"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FightCommand(
    raw: String,
    sc2: Boolean,
) {
    val palette = rememberGameplayAppearance().controllerPalette
    val text = fightNotation(raw, sc2, LocalFightButtons.current)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Regex("""\[[^\]]+]|[←↑→↓↙↖↘↗+]|[^\s\[←↑→↓↙↖↘↗+]+""").findAll(text).forEach { match ->
            val symbol = match.value
            val button = symbol.startsWith("[") || symbol in listOf("LP", "MP", "HP", "LK", "MK", "HK", "P", "K")
            Box(
                if (button) {
                    Modifier.sizeIn(minWidth = 30.dp, minHeight = 30.dp)
                        .background(palette.button, CircleShape).border(1.dp, palette.accent, CircleShape)
                        .padding(horizontal = 6.dp)
                } else {
                    Modifier.heightIn(min = 30.dp)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    symbol.removeSurrounding("[", "]"),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (button) palette.onButton else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FightReference(
    card: CartlinkReference,
    interactive: CartlinkCard,
    docked: Boolean,
    train: () -> Unit,
) {
    val playlist = interactive as? CartlinkCard.Playlist
    val combos = playlist?.entries?.map { it.combo } ?: listOf(interactive as CartlinkCard.Combo)
    val store = LocalCartlinkCardPreferences.current
    val key =
        remember(card) { CartlinkCardState.key(card.companionId, interactive, requireNotNull(card.interactiveCard)) }
    val progress = playlist?.let { CartlinkPlaylistProgress.decode(CartlinkCardState.read(store, key).orEmpty(), it) }
    val viewKey = "view-$key"
    var index by remember(key, progress?.index) {
        mutableStateOf((store?.getInt(viewKey, progress?.index ?: 0) ?: 0).coerceIn(combos.indices))
    }

    fun browse(i: Int) {
        index = i
        store?.edit()?.putInt(viewKey, i)?.apply()
    }
    val combo = combos[index]
    val sc2 = playlist?.edition == "sc2" || combo.id.startsWith("sc2-")
    val fighter =
        if (sc2) {
            combo.id.removePrefix("sc2-").substringBefore("-").replaceFirstChar { it.uppercase() }
        } else {
            card.subtitle?.substringBefore(" · ").orEmpty()
        }
    val reps = playlist?.entries?.get(index)?.target

    @Composable
    fun progressLabel() {
        Text(
            listOfNotNull(
                fighter.takeIf { it.isNotBlank() },
                "${index + 1}/${combos.size}",
                reps?.let {
                    "Reps ${when {
                        progress == null || index > progress.index -> 0
                        index < progress.index -> it
                        else -> progress.repetitions
                    }}/$it"
                },
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    val single = combo.steps.singleOrNull()?.takeIf { !docked && it.input.length <= 2 }
    if (single != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FightCommand(single.input, sc2)
            Column {
                progressLabel()
                Text(single.note.removeSuffix(" (${single.input})"), style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        progressLabel()
        combo.steps.forEach {
            val name = it.note.removeSuffix(" (${it.input})")
            if (it.input.length <= 2) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FightCommand(it.input, sc2)
                    Text(name, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(name, style = MaterialTheme.typography.bodySmall)
                FightCommand(it.input, sc2)
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (combos.size > 1) {
            TextButton(enabled = index > 0, onClick = {
                browse(index - 1)
            }, contentPadding = PaddingValues(3.dp)) { Text("Previous", style = MaterialTheme.typography.labelMedium) }
            TextButton(enabled = index < combos.lastIndex, onClick = {
                browse(index + 1)
            }, contentPadding = PaddingValues(3.dp)) { Text("Next") }
        }
        TextButton(onClick = train, contentPadding = PaddingValues(2.dp)) { Text("Train") }
    }
    if (docked && index < combos.lastIndex) {
        androidx.compose.material3.HorizontalDivider()
        Text("Up next", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        combos[index + 1].steps.firstOrNull()?.let { next ->
            Text(next.note.removeSuffix(" (${next.input})"), style = MaterialTheme.typography.bodySmall)
            FightCommand(next.input, sc2)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PokemonReference(card: CartlinkReference) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (card.imageUrl != null) {
            AsyncImage(
                model = card.imageUrl,
                contentDescription = card.title,
                modifier = Modifier.size(54.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                card.tags.forEach { type ->
                    Text(
                        type,
                        modifier =
                            Modifier.background(colors.primaryContainer, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onPrimaryContainer,
                    )
                }
            }
            if (card.body.isNotBlank()) {
                Text(
                    card.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
    card.attributes.forEach { (label, value) ->
        val tone =
            when {
                label.startsWith("Weak") -> Color(0xffffac93)
                label.startsWith("Resist") -> Color(0xff79e7ce)
                else -> colors.primary
            }
        if (value.length < 12) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = tone)
                Text(value, style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Text(label, style = MaterialTheme.typography.labelMedium, color = tone)
            Text(value, style = MaterialTheme.typography.bodySmall)
        }
    }
    card.items.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
}
