package com.swordfish.lemuroid.app.shared.input

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

// Synthesised HAT events can reach Compose without Android leaving touch mode.
// Let text fields, pagers and focused controls consume directions first.
internal fun Modifier.controllerNavigation(): Modifier =
    composed {
        val mode = LocalInputModeManager.current
        val focus = LocalFocusManager.current
        onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            if (event.action == KeyEvent.ACTION_DOWN &&
                event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT &&
                mode.inputMode == InputMode.Touch
            ) {
                mode.requestInputMode(
                    InputMode.Keyboard,
                )
            }
            false
        }.onKeyEvent {
            val event = it.nativeKeyEvent
            if (event.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
            val direction =
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                    KeyEvent.KEYCODE_DPAD_RIGHT -> FocusDirection.Right
                    KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                    KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                    else -> return@onKeyEvent false
                }
            focus.moveFocus(direction)
        }
    }

internal fun Modifier.controllerFocusRing(): Modifier =
    composed {
        var active by remember { mutableStateOf(false) }
        val outline =
            if (active) {
                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
            } else {
                Modifier
            }
        onFocusChanged { active = it.isFocused }.then(outline)
    }
