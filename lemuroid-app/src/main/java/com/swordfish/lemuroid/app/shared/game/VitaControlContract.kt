package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.TouchControllerID

/** Vita's native input contract; shared controls and the SDL bridge must agree. */
internal object VitaControlContract {
    val seatKeys = setOf("D", "A", "B", "X", "Y", "L", "R", "Select", "Start", "Menu", "AnalogL", "AnalogR")

    fun inventory(): NativeControlInventory {
        val base = checkNotNull(NativeControlInventory.forController(TouchControllerID.PSX_DUALSHOCK))
        val controls =
            base.controls.filter { it.key in seatKeys }.map { seat ->
                if (seat.key in setOf("L", "R")) {
                    seat.copy(label = seat.key, pressCode = null)
                } else {
                    seat.copy(pressCode = null)
                }
            }
        check(controls.map { it.key }.toSet() == seatKeys)
        return base.copy(controls = controls)
    }

    /** Shared Sony face labels use the CARTDECK convention; Vita SDL uses the opposite face pairs. */
    fun nativeAndroidKey(key: Int): Int? =
        when (key) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
            KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            -> key
            else -> null
        }
}
