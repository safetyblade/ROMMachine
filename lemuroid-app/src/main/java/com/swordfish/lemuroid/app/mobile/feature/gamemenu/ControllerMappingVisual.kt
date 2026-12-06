package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerLabels

/**
 * Family-based schematic, not a claim to identify the exact physical hardware.
 * Only reported/observed buttons are interactive. Each opens the existing mapping transaction.
 */
@Composable
internal fun ControllerMappingVisual(
    family: ControllerHardwareProfile.Family,
    available: Set<Int>,
    held: Set<Int>,
    bindings: Map<Int, Int>,
    targetName: (Int) -> String,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column(
            Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Controller map", style = MaterialTheme.typography.titleMedium)
            Text("Select a detected button to change its action.", style = MaterialTheme.typography.bodySmall)
            val key: @Composable (Int, String) -> Unit = { code, glyph ->
                if (code !in available) {
                    Spacer(Modifier.size(48.dp))
                } else {
                    val source = ControllerLabels.input(code, family)
                    val output = bindings[code]?.let(targetName) ?: "Unassigned"
                    val pressed = code in held
                    Surface(
                        onClick = { onSelect(code) },
                        enabled = enabled,
                        modifier =
                            Modifier.size(48.dp).semantics {
                                contentDescription = "$source maps to $output${if (pressed) ", pressed" else ""}"
                            },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color =
                            if (pressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        contentColor =
                            if (pressed) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(glyph, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            val leftLabel = if (family == ControllerHardwareProfile.Family.XBOX) "LT" else "L2"
            val rightLabel = if (family == ControllerHardwareProfile.Family.XBOX) "RT" else "R2"
            val dpad: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    key(KeyEvent.KEYCODE_DPAD_UP, "↑")
                    Row {
                        key(KeyEvent.KEYCODE_DPAD_LEFT, "←")
                        Spacer(Modifier.size(24.dp))
                        key(KeyEvent.KEYCODE_DPAD_RIGHT, "→")
                    }
                    key(KeyEvent.KEYCODE_DPAD_DOWN, "↓")
                }
            }
            val faces: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    key(KeyEvent.KEYCODE_BUTTON_Y, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_Y))
                    Row {
                        key(KeyEvent.KEYCODE_BUTTON_X, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_X))
                        Spacer(Modifier.size(24.dp))
                        key(KeyEvent.KEYCODE_BUTTON_B, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_B))
                    }
                    key(KeyEvent.KEYCODE_BUTTON_A, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_A))
                }
            }
            BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                val wide = maxWidth >= 272.dp
                if (wide) {
                    ControllerBodyArtwork(family, Modifier.matchParentSize())
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        key(KeyEvent.KEYCODE_BUTTON_L2, leftLabel)
                        key(KeyEvent.KEYCODE_BUTTON_R2, rightLabel)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        key(
                            KeyEvent.KEYCODE_BUTTON_L1,
                            if (family == ControllerHardwareProfile.Family.XBOX) "LB" else "L1",
                        )
                        key(
                            KeyEvent.KEYCODE_BUTTON_R1,
                            if (family == ControllerHardwareProfile.Family.XBOX) "RB" else "R1",
                        )
                    }
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            dpad()
                            faces()
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            dpad()
                            faces()
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        key(KeyEvent.KEYCODE_BUTTON_THUMBL, "L3")
                        key(KeyEvent.KEYCODE_BUTTON_SELECT, "−")
                        key(KeyEvent.KEYCODE_BUTTON_START, "+")
                        key(KeyEvent.KEYCODE_BUTTON_THUMBR, "R3")
                    }
                    if (wide) Spacer(Modifier.height(12.dp))
                }
            }
            Text("Detected inputs only · family illustration", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Theme-aware vector housing. Decorative only; accessible keys remain real Compose controls. */
@Composable
private fun ControllerBodyArtwork(
    family: ControllerHardwareProfile.Family,
    modifier: Modifier,
) {
    val shell = MaterialTheme.colorScheme.surface
    val inset = MaterialTheme.colorScheme.surfaceVariant
    val edge = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        fun x(value: Float) = size.width * value

        fun y(value: Float) = size.height * value

        val angular = family == ControllerHardwareProfile.Family.SWITCH
        val body =
            Path().apply {
                moveTo(x(0.13f), y(0.14f))
                quadraticBezierTo(x(0.22f), y(0.06f), x(0.38f), y(0.13f))
                lineTo(x(0.62f), y(0.13f))
                quadraticBezierTo(x(0.78f), y(0.06f), x(0.87f), y(0.14f))
                cubicTo(x(0.99f), y(0.23f), x(1.01f), y(0.60f), x(0.97f), y(0.85f))
                quadraticBezierTo(x(0.94f), y(0.99f), x(0.83f), y(0.96f))
                quadraticBezierTo(x(0.74f), y(0.93f), x(0.68f), y(if (angular) 0.85f else 0.79f))
                quadraticBezierTo(x(0.50f), y(0.72f), x(0.32f), y(if (angular) 0.85f else 0.79f))
                quadraticBezierTo(x(0.26f), y(0.93f), x(0.17f), y(0.96f))
                quadraticBezierTo(x(0.06f), y(0.99f), x(0.03f), y(0.85f))
                cubicTo(x(-0.01f), y(0.60f), x(0.01f), y(0.23f), x(0.13f), y(0.14f))
                close()
            }
        drawPath(body, shell)
        drawPath(body, edge, style = Stroke(1.5.dp.toPx()))
        drawCircle(inset, radius = x(0.20f), center = Offset(x(0.23f), y(0.55f)))
        drawCircle(inset, radius = x(0.20f), center = Offset(x(0.77f), y(0.55f)))
        drawLine(accent.copy(alpha = 0.65f), Offset(x(0.43f), y(0.31f)), Offset(x(0.57f), y(0.31f)), 2.dp.toPx())
    }
}

private fun faceGlyph(
    family: ControllerHardwareProfile.Family,
    code: Int,
): String =
    when (family) {
        ControllerHardwareProfile.Family.PLAYSTATION ->
            when (code) {
                KeyEvent.KEYCODE_BUTTON_Y -> "△"
                KeyEvent.KEYCODE_BUTTON_X -> "□"
                KeyEvent.KEYCODE_BUTTON_B -> "○"
                else -> "×"
            }
        ControllerHardwareProfile.Family.XBOX, ControllerHardwareProfile.Family.SWITCH ->
            ControllerLabels.input(code, family)
        else ->
            when (code) {
                KeyEvent.KEYCODE_BUTTON_Y -> "N"
                KeyEvent.KEYCODE_BUTTON_X -> "W"
                KeyEvent.KEYCODE_BUTTON_B -> "E"
                else -> "S"
            }
    }
