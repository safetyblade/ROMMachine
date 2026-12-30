package com.swordfish.lemuroid.app.shared.input

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One menu-owned capture. A matched release finishes capture before action selection starts. */
internal class ControllerPressAssignment {
    private val edge = ControllerMenuEdge()
    private var deviceId: Int? = null
    var waiting by mutableStateOf(false)
        private set
    var source by mutableStateOf<Int?>(null)
        private set
    val active get() = waiting || source != null

    fun start(id: Int) {
        clear()
        deviceId = id
        waiting = true
    }

    fun capture(event: KeyEvent): Boolean {
        if (!waiting) return false
        val gamepadBack = event.deviceId == deviceId && ControllerHardwareProfile.isGamepadBack(event)
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE ||
            (event.keyCode == KeyEvent.KEYCODE_BACK && !gamepadBack)
        ) {
            return false
        }
        val normalizedCode = ControllerHardwareProfile.normalizeBindableKey(event)
        if (event.deviceId == deviceId && ControllerHardwareProfile.bindable(normalizedCode) && edge.handle(event)) {
            complete(normalizedCode)
        }
        return true
    }

    fun captureHat(
        id: Int,
        code: Int,
        down: Boolean,
    ) {
        val supported = ControllerHardwareProfile.bindable(code) || code in PadActions.sticks
        if (waiting && id == deviceId && supported && edge.handle(id, code, down)) {
            complete(code)
        }
    }

    private fun complete(code: Int) {
        waiting = false
        source = code
        edge.clear()
    }

    fun clear() {
        waiting = false
        source = null
        deviceId = null
        edge.clear()
    }
}
