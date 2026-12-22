package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

internal class CartlinkGeometry {
    var frame by mutableStateOf(CartlinkFrame())
}

internal val LocalCartlinkGeometry = staticCompositionLocalOf<CartlinkGeometry?> { null }

@Composable
internal fun ReportCartlinkFrame(
    video: Rect?,
    targets: Collection<Rect>,
) {
    val geometry = LocalCartlinkGeometry.current
    val frame = CartlinkFrame(video, targets.filterNot { it.isEmpty })
    // The renderer can span the whole window even when the deck has a small glass aperture.
    val root = androidx.compose.ui.platform.LocalView.current.rootView
    val key = com.swordfish.lemuroid.R.id.capture_frame
    androidx.compose.runtime.DisposableEffect(root, frame) {
        root.setTag(key, frame)
        onDispose { if (root.getTag(key) === frame) root.setTag(key, null) }
    }
    SideEffect { geometry?.frame = frame }
}

// Host coordinates are in root pixels, including cutouts. Score only actual overlay bounds.
internal data class CartlinkFrame(val video: Rect? = null, val controls: List<Rect> = emptyList()) {
    fun place(
        safe: Rect,
        size: IntSize,
        preferred: Offset,
        automatic: Boolean,
        snap: Float,
    ): IntOffset {
        val dx = (safe.width - size.width).coerceAtLeast(0f)
        val dy = (safe.height - size.height).coerceAtLeast(0f)

        fun axis(
            start: Float,
            range: Float,
            fraction: Float,
        ): Float {
            val pos = range * fraction.coerceIn(0f, 1f)
            return start +
                when {
                    pos <= snap -> 0f
                    range - pos <= snap -> range
                    else -> pos
                }
        }
        val x = axis(safe.left, dx, preferred.x)
        val y = axis(safe.top, dy, preferred.y)
        val xs = mutableSetOf(x, safe.left, safe.left + dx, safe.left + dx / 2)
        val ys = mutableSetOf(y, safe.top, safe.top + dy, safe.top + dy / 2)
        val forbidden = controls.map { it.inflate(2f) }
        for (r in forbidden + listOfNotNull(video)) {
            xs.add((r.left - size.width).coerceIn(safe.left, safe.left + dx))
            xs.add(r.right.coerceIn(safe.left, safe.left + dx))
            ys.add((r.top - size.height).coerceIn(safe.top, safe.top + dy))
            ys.add(r.bottom.coerceIn(safe.top, safe.top + dy))
        }
        var best = Float.POSITIVE_INFINITY
        var result = IntOffset.Zero
        for (left in xs) for (top in ys) {
            val candidate = Rect(left, top, left + size.width, top + size.height)

            fun overlap(r: Rect): Float {
                val w = minOf(candidate.right, r.right) - maxOf(left, r.left)
                val h = minOf(candidate.bottom, r.bottom) - maxOf(top, r.top)
                return if (w > 0 && h > 0) w * h else 0f
            }
            var collision = 0f
            for (r in forbidden) collision += overlap(r)
            val distance = (left - x) * (left - x) + (top - y) * (top - y)
            val cost =
                (if (collision > 0f) 1e10f + collision * 1000 else 0f) +
                    (if (automatic && video != null) overlap(video) * 1000 else 0f) + distance
            if (cost < best) {
                best = cost
                result = IntOffset((left - safe.left).roundToInt(), (top - safe.top).roundToInt())
            }
            if (cost == 0f) return result
        }
        return result
    }
}
