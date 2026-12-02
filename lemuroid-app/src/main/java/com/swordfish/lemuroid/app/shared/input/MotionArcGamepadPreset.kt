package com.swordfish.lemuroid.app.shared.input

import android.view.KeyEvent

/**
 * Explicit cartridge-only draft for the existing Wii Nunchuk RetroPad contract.
 * Inputs are Android physical key codes; outputs are native Wii actions as represented by PadKit.
 * No title checks, automatic fire, hotkey injection or changes to the device default.
 */
internal object MotionArcGamepadPreset {
    private val actions =
        mapOf(
            // Wii A: primary action
            KeyEvent.KEYCODE_BUTTON_R2 to KeyEvent.KEYCODE_BUTTON_A,
            // Nunchuk Z: secondary/lock
            KeyEvent.KEYCODE_BUTTON_L2 to KeyEvent.KEYCODE_BUTTON_Y,
            // Wii B
            KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_BUTTON_B,
            // Nunchuk C
            KeyEvent.KEYCODE_BUTTON_B to KeyEvent.KEYCODE_BUTTON_X,
            // Shake Nunchuk
            KeyEvent.KEYCODE_BUTTON_X to KeyEvent.KEYCODE_BUTTON_L2,
            // Shake Remote
            KeyEvent.KEYCODE_BUTTON_Y to KeyEvent.KEYCODE_BUTTON_R2,
            // Wii minus
            KeyEvent.KEYCODE_BUTTON_L1 to KeyEvent.KEYCODE_BUTTON_L1,
            // Wii plus
            KeyEvent.KEYCODE_BUTTON_R1 to KeyEvent.KEYCODE_BUTTON_R1,
            // Wii 1
            KeyEvent.KEYCODE_BUTTON_START to KeyEvent.KEYCODE_BUTTON_START,
            // Wii 2
            KeyEvent.KEYCODE_BUTTON_SELECT to KeyEvent.KEYCODE_BUTTON_SELECT,
            // Native Home, not recenter
            KeyEvent.KEYCODE_BUTTON_THUMBR to KeyEvent.KEYCODE_BUTTON_THUMBR,
        )

    fun applyTo(existing: Map<Int, Int>): Map<Int, Int> = existing + actions
}
