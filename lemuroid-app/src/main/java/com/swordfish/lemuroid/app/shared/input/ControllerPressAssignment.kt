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
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE ||
            event.keyCode == KeyEvent.KEYCODE_BACK
        ) {
            return false
        }
        if (event.deviceId == deviceId && ControllerHardwareProfile.bindable(event.keyCode) && edge.handle(event)) {
            complete(event.keyCode)
        }
        return true
    }

    fun captureHat(
        id: Int,
        code: Int,
        down: Boolean,
    ) {
        if (waiting && id == deviceId && ControllerHardwareProfile.bindable(code) && edge.handle(id, code, down)) {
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
