package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal class CompanionState {
    var reference by mutableStateOf<ReferenceCard?>(null)
    var hidden by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var quick by mutableStateOf(false)
    var consult = false
}

@Composable
internal fun ReferenceOverlay(
    game: Game,
    state: CompanionState,
    enabled: Boolean,
    play: @Composable () -> Unit,
    open: () -> Unit,
) {
    val context = LocalContext.current
    if (!enabled) {
        play()
        return
    }
    val orientation = LocalConfiguration.current.orientation
    val store =
        remember(game, orientation) {
            context.getSharedPreferences("reference-" + settings(context, game).name + "-" + orientation, 0)
        }
    val card = state.reference
    var dock by remember(store) { mutableStateOf(store.getBoolean("dock", false)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth >= 880.dp && maxHeight >= 420.dp
        val top = !side && maxHeight >= 820.dp && maxWidth >= 360.dp
        val docked = dock && card != null && !state.hidden && (side || top)
        val inset =
            when {
                docked && side -> PaddingValues(end = 280.dp)
                docked -> PaddingValues(top = 232.dp)
                else -> PaddingValues(0.dp)
            }
        Box(Modifier.fillMaxSize().padding(inset)) { play() }
        if (card == null && !state.quick) return@BoxWithConstraints
        val area =
            when {
                docked && side -> Modifier.align(Alignment.TopEnd).width(280.dp).height(maxHeight)
                docked -> Modifier.fillMaxWidth().height(232.dp)
                else -> Modifier.fillMaxSize()
            }
        BoxWithConstraints(area.safeDrawingPadding().padding(8.dp)) {
            var x by remember(store) { mutableStateOf(store.getFloat("x", 0.5f)) }
            var y by remember(store) { mutableStateOf(store.getFloat("y", 0f)) }
            var size by remember(store) { mutableStateOf(store.getInt("size", 1)) }
            var opacity by remember(store) { mutableStateOf(store.getFloat("opacity", 0.9f)) }
            var bounds by remember { mutableStateOf(IntSize.Zero) }
            val dx = (constraints.maxWidth - bounds.width).coerceAtLeast(0)
            val dy = (constraints.maxHeight - bounds.height).coerceAtLeast(0)
            val movable =
                Modifier.offset {
                    if (docked) IntOffset(dx / 2, 0) else IntOffset((dx * x).toInt(), (dy * y).toInt())
                }.onSizeChanged { bounds = it }
            if (card == null || state.hidden) {
                TextButton(modifier = movable, onClick = {
                    if (card == null)open() else state.hidden = false
                }) { Text(if (card == null)"Dex" else "Show") }
            } else {
                val drag =
                    if (state.locked || docked) {
                        Modifier
                    } else {
                        Modifier.pointerInput(dx, dy) {
                            detectDragGestures(
                                onDragEnd = { store.edit().putFloat("x", x).putFloat("y", y).apply() },
                            ) { change, delta ->
                                change.consume()
                                x = (x + delta.x / dx.coerceAtLeast(1)).coerceIn(0f, 1f)
                                y = (y + delta.y / dy.coerceAtLeast(1)).coerceIn(0f, 1f)
                            }
                        }
                    }
                Column(
                    movable.then(
                        drag,
                    ).width(
                        (212 + size * 48).dp,
                    ).alpha(
                        opacity,
                    ).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(6.dp),
                ) {
                    Text(
                        card.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                    Text(
                        card.body,
                        color = MaterialTheme.colorScheme.onSurface,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (docked && top && !state.locked) 2 else 3 + size * 2,
                    )
                    if (!state.locked) {
                        if (side || top) {
                            TextButton(onClick = {
                                dock = !dock
                                store.edit().putBoolean("dock", dock).apply()
                            }) { Text(if (docked)"Float" else "Dock") }
                        }
                        Row {
                            TextButton(onClick = open) { Text("Dex") }
                            TextButton(onClick = { state.hidden = true }) { Text("Hide") }
                            TextButton(onClick = { state.reference = null }) { Text("Close") }
                        }
                        Row {
                            TextButton(onClick = {
                                size = (size + 1) % 3
                                store.edit().putInt("size", size).apply()
                            }) { Text(listOf("S", "M", "L")[size]) }
                            TextButton(onClick = {
                                opacity = if (opacity <= 0.6f) 1f else opacity - 0.2f
                                store.edit().putFloat("opacity", opacity).apply()
                            }) { Text("${(opacity * 100).toInt()}%") }
                            TextButton(onClick = { state.locked = true }) { Text("Lock") }
                        }
                    }
                }
            }
        }
    }
}
