package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel

/** No registered PadKit analog underneath the entry regions; down determines ownership. */
@Composable
internal fun MotionArcEntryPad(
    bounds: PivotArcBounds,
    fire: Boolean,
    primaryLabel: String,
    accent: Color,
    viewModel: BaseGameScreenViewModel,
) {
    var pressed by remember { mutableStateOf(false) }
    val label = if (fire) "$primaryLabel · Fire + Aim" else "Aim only"
    Box(
        Modifier
            .offset(bounds.left.dp, bounds.top.dp)
            .size(bounds.width.dp, bounds.height.dp)
            .semantics { contentDescription = label }
            .pointerInput(viewModel, fire, bounds, primaryLabel) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val id = down.id.value
                    val radius = minOf(size.width, size.height) * 0.42f
                    val accepted = viewModel.motionArcBegin(id, down.position.x, down.position.y, radius, fire)
                    pressed = accepted
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            if (accepted) viewModel.motionArcMove(id, change.position.x, change.position.y)
                        }
                    } finally {
                        if (accepted) viewModel.motionArcEnd(id)
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (fire) Color(0xFFCFA66D) else accent
        Box(
            Modifier.fillMaxSize(0.9f)
                .background(tint.copy(alpha = if (pressed) 0.32f else 0.14f), CircleShape)
                .border(1.5.dp, tint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (fire) Text(primaryLabel, color = Color.White, fontSize = 16.sp)
                Text(if (fire) "FIRE + AIM" else "AIM", color = Color.White, fontSize = 10.sp)
            }
        }
    }
}
