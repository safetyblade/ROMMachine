package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerLabels

/**
 * Family-based schematic, not a claim to identify the exact physical hardware.
 * Only reported/observed buttons are interactive. Each opens the existing mapping transaction.
 */
@Composable
internal fun ControllerMappingVisual(
    clipPad: Boolean = false,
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
            BoxWithConstraints(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
                val boardWidth = maxWidth
                val boardHeight = if (clipPad) 246.dp else 300.dp
                val target = 48.dp
                val reach = target / 2
                val spread = 36.dp
                val left = boardWidth * 0.24f
                val right = boardWidth * 0.76f
                val middle = boardWidth / 2
                val shoulderLeft = left - 26.dp
                val shoulderRight = right + 26.dp
                val triggerLeft = left + 22.dp
                val triggerRight = right - 22.dp
                val offsetSticks =
                    !clipPad && (
                        family == ControllerHardwareProfile.Family.XBOX ||
                            family == ControllerHardwareProfile.Family.SWITCH
                    )
                val dpadX = if (offsetSticks) boardWidth * 0.34f else left
                val dpadY = if (offsetSticks) 207.dp else 132.dp
                val faceY = 132.dp
                Box(Modifier.fillMaxWidth().height(boardHeight)) {
                    if (!clipPad) {
                        ControllerBodyArtwork(
                            family,
                            Modifier.matchParentSize(),
                        )
                    } else {
                        Surface(
                            Modifier.matchParentSize(),
                            shape = RoundedCornerShape(30.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                        }
                    }
                    val key: @Composable (Int, String, Dp, Dp) -> Unit =
                        { code, glyph, x, y ->
                            if (code in available) {
                                val source = ControllerLabels.input(code, family)
                                val output = bindings[code]?.let(targetName) ?: "Unassigned"
                                val pressed = code in held
                                Box(
                                    Modifier.offset(
                                        x = (x - reach).coerceIn(0.dp, (boardWidth - target).coerceAtLeast(0.dp)),
                                        y = y - reach,
                                    ).size(target),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        onClick = { onSelect(code) },
                                        enabled = enabled,
                                        modifier =
                                            Modifier.size(target).semantics {
                                                contentDescription =
                                                    "$source maps to $output${if (pressed) ", pressed" else ""}"
                                            },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        color =
                                            if (pressed) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                        contentColor =
                                            if (pressed) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(glyph, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }
                    val xbox = family == ControllerHardwareProfile.Family.XBOX
                    key(KeyEvent.KEYCODE_BUTTON_L2, if (xbox) "LT" else "L2", triggerLeft, 24.dp)
                    key(KeyEvent.KEYCODE_BUTTON_R2, if (xbox) "RT" else "R2", triggerRight, 24.dp)
                    key(KeyEvent.KEYCODE_BUTTON_L1, if (xbox) "LB" else "L1", shoulderLeft, 48.dp)
                    key(KeyEvent.KEYCODE_BUTTON_R1, if (xbox) "RB" else "R1", shoulderRight, 48.dp)
                    key(KeyEvent.KEYCODE_DPAD_UP, "↑", dpadX, dpadY - spread)
                    key(KeyEvent.KEYCODE_DPAD_LEFT, "←", dpadX - spread, dpadY)
                    key(KeyEvent.KEYCODE_DPAD_RIGHT, "→", dpadX + spread, dpadY)
                    key(KeyEvent.KEYCODE_DPAD_DOWN, "↓", dpadX, dpadY + spread)
                    key(KeyEvent.KEYCODE_BUTTON_Y, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_Y), right, faceY - spread)
                    key(KeyEvent.KEYCODE_BUTTON_X, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_X), right - spread, faceY)
                    key(KeyEvent.KEYCODE_BUTTON_B, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_B), right + spread, faceY)
                    key(KeyEvent.KEYCODE_BUTTON_A, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_A), right, faceY + spread)
                    key(KeyEvent.KEYCODE_BUTTON_SELECT, "−", middle - 25.dp, if (clipPad) 216.dp else 72.dp)
                    key(KeyEvent.KEYCODE_BUTTON_START, "+", middle + 25.dp, if (clipPad) 216.dp else 72.dp)
                    key(KeyEvent.KEYCODE_BUTTON_THUMBL, "L3", left, if (offsetSticks) 132.dp else 218.dp)
                    key(KeyEvent.KEYCODE_BUTTON_THUMBR, "R3", boardWidth * 0.66f, 218.dp)
                }
            }
            Text(
                if (clipPad) "Digital clip · M is reserved" else "Detected inputs only · family illustration",
                style = MaterialTheme.typography.labelSmall,
            )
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
        val offsetSticks = family == ControllerHardwareProfile.Family.XBOX || angular
        val clusterRadius = 54.dp.toPx()
        drawCircle(
            inset,
            radius = clusterRadius,
            center = Offset(x(if (offsetSticks) 0.34f else 0.24f), y(if (offsetSticks) 0.69f else 0.44f)),
        )
        drawCircle(inset, radius = clusterRadius, center = Offset(x(0.76f), y(0.44f)))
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
