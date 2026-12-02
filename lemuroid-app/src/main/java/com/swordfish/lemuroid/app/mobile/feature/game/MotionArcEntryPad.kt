package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcDualEntrySession
import com.swordfish.touchinput.radial.ui.LemuroidButtonForeground
import com.swordfish.touchinput.radial.ui.LemuroidControlBackground
import gg.padkit.PadKitScope
import gg.padkit.controls.ControlAnalog
import gg.padkit.ids.Id

/** Native-looking moving thumb caps; PadKit owns the displacement and floating contact origin. */
@Composable
internal fun PadKitScope.MotionArcEntryPad(
    bounds: PivotArcBounds,
    fire: Boolean,
    primaryLabel: String,
) {
    val label = if (fire) "$primaryLabel · Fire + Aim" else "Aim only"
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
        foregroundSize = 0.66f,
        background = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LemuroidControlBackground(Modifier.fillMaxSize(0.8f))
            }
        },
        foreground = { pressed ->
            LemuroidButtonForeground(
                pressed = pressed,
                label = if (fire) primaryLabel else "AIM",
                labelScale = 0.8f,
                largeCap = true,
            )
        },
    )
}
