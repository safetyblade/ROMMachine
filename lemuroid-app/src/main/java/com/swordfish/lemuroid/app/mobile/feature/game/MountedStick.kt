package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.PadActions
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlin.math.roundToInt

internal fun supportsMountedStick(controller: TouchControllerID?) =
    controller != null && PadActions.left.first() in PadActions.actions(controller)

// Both rectangles are in root pixels. The host has already excluded the clip and display insets.
internal fun mountedStickArea(
    root: Rect?,
    video: Rect?,
    density: Float,
): Rect? {
    if (root == null || video == null || video.isEmpty || root.isEmpty || density <= 0f) return null
    val top = maxOf(root.top, video.bottom) + 10f * density
    val bottom = root.bottom - 28f * density
    val diameter = minOf(root.width * .34f, 120f * density, bottom - top)
    if (diameter < 72f * density) return null
    val left = root.left + root.width * .06f
    val y = top + (bottom - top - diameter) * .55f
    return Rect(left, y, left + diameter, y + diameter)
}

internal fun stickVector(
    delta: Offset,
    travel: Float,
): Offset =
    if (travel <= 0f || !delta.x.isFinite() || !delta.y.isFinite()) {
        Offset.Zero
    } else {
        delta / maxOf(travel, delta.getDistance())
    }

@Composable
internal fun MountedStick(
    area: Rect,
    root: Rect,
    accent: Color,
    onMotion: (Offset?) -> Unit,
) {
    val send by rememberUpdatedState(onMotion)
    val device = AdaptiveControllers.owner?.device?.id
    var point by remember { mutableStateOf(Offset.Zero) }
    val diameter = with(LocalDensity.current) { area.width.toDp() }
    Canvas(
        Modifier.absoluteOffset {
            IntOffset((area.left - root.left).roundToInt(), (area.top - root.top).roundToInt())
        }.size(diameter).semantics { contentDescription = "Left analogue stick" }
            .pointerInput(device, area) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    try {
                        var contact = down
                        while (contact.pressed) {
                            point = stickVector(contact.position - center, size.width * .32f)
                            send(point)
                            contact.consume()
                            contact = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (contact.isConsumed) break
                        }
                        contact.consume()
                    } finally {
                        point = Offset.Zero
                        send(null)
                    }
                }
            },
    ) {
        val radius = size.minDimension / 2
        drawCircle(Color.Black.copy(alpha = .40f), radius)
        drawCircle(accent.copy(alpha = .8f), radius - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawCircle(accent.copy(alpha = .28f), radius * .64f, style = Stroke(1.dp.toPx()))
        val thumb = center + point * (radius * .64f)
        drawCircle(accent, radius * .35f, thumb)
        drawCircle(Color.Black.copy(alpha = .45f), radius * .23f, thumb, style = Stroke(1.5.dp.toPx()))
    }
}
