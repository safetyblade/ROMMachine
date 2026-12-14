package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.library.db.entity.Game

internal class CompanionState {
    var reference by mutableStateOf<CartlinkReference?>(null)
    var hidden by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var quick by mutableStateOf(true)
    var consult = false
}

/**
 * Shared native gameplay companion host supporting:
 * - Default CARTLINK brand-mark gameplay shortcut positioned safely in housing/edge areas
 * - Lightweight native Pinned reference card (position, size, opacity, lock/unlock, hide/restore, unpin, reopen)
 * - Docked reference region with automatic safe fallback to Pinned mode
 * - Zero continuously running interactive WebView during active gameplay
 */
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
        remember(game.cartridgeId, orientation) {
            context.getSharedPreferences("reference-" + settings(context, game).name + "-" + orientation, 0)
        }
    val card = state.reference
    var dock by remember(store) { mutableStateOf(store.getBoolean("dock", false)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth >= 600.dp && maxHeight >= 360.dp
        val top = !side && maxHeight >= 560.dp && maxWidth >= 320.dp
        val dockWidth = if (maxWidth >= 880.dp) 288.dp else 240.dp
        val dockHeight = if (maxHeight >= 820.dp) 232.dp else 192.dp
        val docked = dock && card != null && !state.hidden && (side || top)
        val inset =
            when {
                docked && side -> PaddingValues(end = dockWidth)
                docked -> PaddingValues(top = dockHeight)
                else -> PaddingValues(0.dp)
            }
        Box(Modifier.fillMaxSize().padding(inset)) { play() }
        if (card == null && !state.quick) return@BoxWithConstraints
        val area =
            when {
                docked && side ->
                    Modifier
                        .align(Alignment.TopEnd)
                        .width(dockWidth)
                        .height(maxHeight)
                        .background(MaterialTheme.colorScheme.background)
                docked ->
                    Modifier
                        .fillMaxWidth()
                        .height(dockHeight)
                        .background(MaterialTheme.colorScheme.background)
                else -> Modifier.fillMaxSize()
            }
        BoxWithConstraints(area.safeDrawingPadding().padding(8.dp)) {
            // Default top-end safe housing corner (x = 0.98f, y = 0.02f) keeps gameplay pixels & controls clear.
            var x by remember(store) { mutableStateOf(store.getFloat("x", 0.98f)) }
            var y by remember(store) { mutableStateOf(store.getFloat("y", 0.02f)) }
            var size by remember(store) { mutableStateOf(store.getInt("size", 1).coerceIn(0, 2)) }
            var opacity by remember(store) { mutableStateOf(store.getFloat("opacity", 0.92f).coerceIn(0.35f, 1f)) }
            var bounds by remember { mutableStateOf(IntSize.Zero) }
            val dx = (constraints.maxWidth - bounds.width).coerceAtLeast(0)
            val dy = (constraints.maxHeight - bounds.height).coerceAtLeast(0)
            val movable =
                Modifier
                    .offset {
                        if (docked) IntOffset(dx / 2, 0) else IntOffset((dx * x).toInt(), (dy * y).toInt())
                    }
                    .onSizeChanged { bounds = it }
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

            if (card == null || state.hidden) {
                val label = if (card == null) "Open CARTLINK companion" else "Restore pinned CARTLINK reference"
                Surface(
                    onClick = {
                        if (card == null) open() else state.hidden = false
                    },
                    modifier =
                        movable
                            .then(drag)
                            .heightIn(min = 42.dp)
                            .semantics { contentDescription = label },
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        if (card != null) {
                            Text(
                                "Show",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else {
                CartlinkNativeReferenceCard(
                    card = card,
                    docked = docked,
                    dockedTop = docked && top,
                    canDock = side || top,
                    sizeTier = size,
                    opacity = opacity,
                    locked = state.locked,
                    maxWidth = maxWidth,
                    modifier = movable.then(drag),
                    onToggleDock = {
                        dock = !dock
                        store.edit().putBoolean("dock", dock).apply()
                    },
                    onCycleSize = {
                        size = (size + 1) % 3
                        store.edit().putInt("size", size).apply()
                    },
                    onOpacityChange = { opacity = it.coerceIn(0.35f, 1f) },
                    onOpacityCommit = { store.edit().putFloat("opacity", opacity).apply() },
                    onToggleLock = { state.locked = !state.locked },
                    onHide = { state.hidden = true },
                    onUnpin = { state.reference = null },
                    onReopen = open,
                )
            }
        }
    }
}

@Composable
internal fun CartlinkNativeReferenceCard(
    card: CartlinkReference,
    docked: Boolean,
    dockedTop: Boolean,
    canDock: Boolean,
    sizeTier: Int,
    opacity: Float,
    locked: Boolean,
    maxWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onToggleDock: () -> Unit,
    onCycleSize: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onOpacityCommit: () -> Unit,
    onToggleLock: () -> Unit,
    onHide: () -> Unit,
    onUnpin: () -> Unit,
    onReopen: () -> Unit,
) {
    val cardWidth = if (dockedTop) maxWidth else (216 + sizeTier * 46).dp.coerceAtMost(maxWidth)
    Surface(
        modifier = modifier.width(cardWidth).alpha(opacity),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = card.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    card.subtitle?.let { sub ->
                        Text(
                            text = sub,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (locked) {
                    TextButton(
                        onClick = onToggleLock,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Unlock", style = MaterialTheme.typography.labelSmall) }
                }
            }

            if (card.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    card.tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            if (card.attributes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    card.attributes.forEach { (k, v) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = k,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = v,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (card.body.isNotBlank()) {
                Text(
                    text = card.body,
                    color = MaterialTheme.colorScheme.onSurface,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (dockedTop && !locked) 2 else 3 + sizeTier * 2,
                )
            }

            if (card.items.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    card.items.take(4 + sizeTier * 2).forEach { item ->
                        Text(
                            text = "• $item",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (card.sequences.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    card.sequences.take(3 + sizeTier).forEach { (move, seq) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = move,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = seq,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (card.tableRows.isNotEmpty()) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (card.tableHeaders.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth()) {
                            card.tableHeaders.forEach { header ->
                                Text(
                                    text = header,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    card.tableRows.take(3 + sizeTier).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { cell ->
                                Text(
                                    text = cell,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (!locked) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (canDock) {
                        TextButton(
                            onClick = onToggleDock,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) { Text(if (docked) "Float" else "Dock", maxLines = 1) }
                    }
                    TextButton(
                        onClick = onReopen,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Open", maxLines = 1) }
                    TextButton(
                        onClick = onHide,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Hide", maxLines = 1) }
                    TextButton(
                        onClick = onUnpin,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Unpin", maxLines = 1) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = onCycleSize,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text(listOf("S", "M", "L")[sizeTier], maxLines = 1) }
                    TextButton(
                        onClick = onToggleLock,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Lock", maxLines = 1) }
                    Text(
                        "${(opacity * 100).toInt()}%",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                Slider(
                    value = opacity,
                    onValueChange = onOpacityChange,
                    onValueChangeFinished = onOpacityCommit,
                    valueRange = 0.35f..1f,
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                )
            }
        }
    }
}
