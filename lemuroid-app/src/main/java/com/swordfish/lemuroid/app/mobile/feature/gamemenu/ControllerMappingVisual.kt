package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                key(KeyEvent.KEYCODE_BUTTON_L2, leftLabel)
                key(KeyEvent.KEYCODE_BUTTON_R2, rightLabel)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                key(KeyEvent.KEYCODE_BUTTON_L1, if (family == ControllerHardwareProfile.Family.XBOX) "LB" else "L1")
                key(KeyEvent.KEYCODE_BUTTON_R1, if (family == ControllerHardwareProfile.Family.XBOX) "RB" else "R1")
            }
            val dpad: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    key(KeyEvent.KEYCODE_DPAD_UP, "↑")
                    Row {
                        key(KeyEvent.KEYCODE_DPAD_LEFT, "←")
                        Spacer(Modifier.size(48.dp))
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
                        Spacer(Modifier.size(48.dp))
                        key(KeyEvent.KEYCODE_BUTTON_B, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_B))
                    }
                    key(KeyEvent.KEYCODE_BUTTON_A, faceGlyph(family, KeyEvent.KEYCODE_BUTTON_A))
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (maxWidth >= 296.dp) {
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
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                key(KeyEvent.KEYCODE_BUTTON_THUMBL, "L3")
                key(KeyEvent.KEYCODE_BUTTON_SELECT, "−")
                key(KeyEvent.KEYCODE_BUTTON_START, "+")
                key(KeyEvent.KEYCODE_BUTTON_THUMBR, "R3")
            }
            Text("Schematic · unsupported inputs omitted", style = MaterialTheme.typography.labelSmall)
        }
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
