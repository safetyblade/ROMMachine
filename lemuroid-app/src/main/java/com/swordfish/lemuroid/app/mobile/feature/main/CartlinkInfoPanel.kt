package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal class CartlinkInfoOptions(
    val editing: Boolean,
    val edit: () -> Unit,
    val hideAll: () -> Unit,
    val turned: Boolean,
    val turn: () -> Unit,
    val compact: Boolean,
    val tier: Int,
    val cycling: Boolean,
    val otherPins: List<CartlinkReference>,
    val toggleCompact: () -> Unit,
    val toggleCycle: () -> Unit,
    val resize: () -> Unit,
)

// Measure in reading coordinates. The outer placement, hit region and drag deltas stay
// in screen coordinates, including the first frame after the player turns the panel.
internal fun Modifier.turnInformation(turned: Boolean): Modifier =
    if (!turned) {
        this
    } else {
        layout { measurable, available ->
            val child =
                measurable.measure(
                    Constraints(
                        minWidth = available.minHeight,
                        maxWidth = available.maxHeight,
                        minHeight = available.minWidth,
                        maxHeight = available.maxWidth,
                    ),
                )
            layout(child.height, child.width) {
                child.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    rotationZ = 90f
                    translationX = child.height.toFloat()
                }
            }
        }
    }

internal val LocalCartlinkInfo = compositionLocalOf<CartlinkInfoOptions?> { null }

internal data class CartlinkInfoPage(val title: String, val detail: String)

internal fun infoPages(
    reference: CartlinkReference,
    additional: List<CartlinkReference>,
    live: List<String> = emptyList(),
): List<CartlinkInfoPage> =
    buildList {
        for (pin in listOf(reference) + additional) {
            fun addDetail(detail: String) {
                if (detail.isBlank()) return
                val title = if (pin.body.startsWith("Manual estimate")) "Estimate · " + pin.title else pin.title
                detail.chunked(56).forEach { add(CartlinkInfoPage(title, it)) }
            }
            if (pin === reference && live.isNotEmpty()) {
                live.forEach(::addDetail)
                continue
            }
            // Other pins are read-only previews. Never advance training or select a different card.
            val before = size
            val interactive = pin.interactiveCard?.let { CartlinkCardContract.parse(it) }
            when (interactive) {
                is CartlinkCard.Combo -> interactive.steps.forEach { addDetail(it.input + " · " + it.note) }
                is CartlinkCard.Playlist -> addDetail("Playlist · ${interactive.entries.size} entries")
                is CartlinkCard.Checklist -> interactive.entries.forEach { addDetail(it.label) }
                is CartlinkCard.MapCard ->
                    interactive.markers.forEach {
                        addDetail(
                            interactive.region + " · " + it.label,
                        )
                    }
                is CartlinkCard.Comparison ->
                    interactive.values.forEach {
                        addDetail("${it.label} · ${it.value} ${interactive.unit}")
                    }
                else -> Unit
            }
            pin.attributes.forEach { (k, v) -> addDetail("$k · $v") }
            pin.sequences.forEach { (move, command) -> addDetail("$move · $command") }
            pin.items.forEach(::addDetail)
            pin.tableRows.forEach { row -> addDetail(row.joinToString(" · ")) }
            addDetail(pin.body)
            if (before == size) addDetail(pin.subtitle?.takeIf { it.isNotBlank() } ?: pin.title)
        }
    }

@Composable
internal fun CartlinkInfoPanel(
    reference: CartlinkReference,
    live: List<String> = emptyList(),
) {
    val options = LocalCartlinkInfo.current ?: return
    val pages = remember(reference, options.otherPins, live) { infoPages(reference, options.otherPins, live) }
    if (pages.isEmpty()) return
    var index by remember(pages) { mutableStateOf(0) }
    val view = LocalView.current
    val current = pages[index]

    fun next() {
        index = (index + 1) % pages.size
    }
    LaunchedEffect(pages, options.cycling, index, view) {
        if (options.cycling && pages.size > 1) {
            do {
                delay(6000)
            } while (!view.isShown || !view.hasWindowFocus())
            next()
        }
    }
    val label = MaterialTheme.typography.labelSmall
    Column(
        Modifier.fillMaxWidth().heightIn(max = (66 + 22 * options.tier).dp)
            .clickable(enabled = pages.size > 1, onClickLabel = "Next information", onClick = ::next),
    ) {
        Text(
            "${index + 1}/${pages.size} › " + current.title,
            style = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            current.detail,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3 + options.tier,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (!options.editing) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = options.toggleCompact) { Text("Full", style = label) }
            TextButton(onClick = options.edit) { Text("Tools", style = label) }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(
            modifier = Modifier.weight(1f),
            onClick = options.toggleCompact,
            contentPadding = PaddingValues(0.dp),
        ) {
            Text("Full", style = label)
        }
        TextButton(modifier = Modifier.weight(1f), onClick = options.resize, contentPadding = PaddingValues(0.dp)) {
            Text(listOf("Small", "Medium", "Large")[options.tier], style = label)
        }
        TextButton(modifier = Modifier.weight(1f), onClick = options.turn, contentPadding = PaddingValues(0.dp)) {
            Text(if (options.turned) "0°" else "Turn", style = label)
        }
        if (pages.size > 1) {
            TextButton(
                modifier = Modifier.weight(1f),
                onClick = options.toggleCycle,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(if (options.cycling) "Pause" else "Rotate", style = label)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = options.hideAll) { Text("Hide all", style = label) }
        TextButton(onClick = options.edit) { Text("Done", style = label) }
    }
}
