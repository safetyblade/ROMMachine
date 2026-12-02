package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcDualEntrySession
import gg.padkit.PadKitScope
import gg.padkit.controls.ControlAnalog
import gg.padkit.ids.Id

/** Register through the same PadKit floating-origin handler as the working native sticks. */
@Composable
internal fun PadKitScope.MotionArcEntryPad(
    bounds: PivotArcBounds,
    fire: Boolean,
    primaryLabel: String,
    accent: Color,
) {
    val label = if (fire) "$primaryLabel · Fire + Aim" else "Aim only"
    val tint = if (fire) Color(0xFFCFA66D) else accent
    ControlAnalog(
        modifier =
            Modifier
                .offset(bounds.left.dp, bounds.top.dp)
                .size(bounds.width.dp, bounds.height.dp)
                .semantics { contentDescription = label },
        id =
            Id.ContinuousDirection(
                if (fire) MotionArcDualEntrySession.ACTION_SOURCE else MotionArcDualEntrySession.AIM_SOURCE,
            ),
        background = {
            Box(
                Modifier.fillMaxSize(0.9f)
                    .background(tint.copy(alpha = 0.14f), CircleShape)
                    .border(1.5.dp, tint, CircleShape),
            )
        },
        foreground = { pressed ->
            Box(
                Modifier.fillMaxSize()
                    .background(tint.copy(alpha = if (pressed.value) 0.55f else 0.25f), CircleShape)
                    .border(1.dp, tint, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (fire) Text(primaryLabel, color = Color.White, fontSize = 16.sp)
                    Text(if (fire) "FIRE + AIM" else "AIM", color = Color.White, fontSize = 9.sp)
                }
            }
        },
    )
}
