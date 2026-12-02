package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One shared session: fire is owned only by a fresh valid pointer contact. */
internal class WiiPointerFireSession(
    private val gate: PivotArcHeldInputGate,
) {
    private val mutableArmed = MutableStateFlow(false)
    val armed: StateFlow<Boolean> = mutableArmed
    private val mutableRepressEnabled = MutableStateFlow(false)
    val repressEnabled: StateFlow<Boolean> = mutableRepressEnabled
    private val gesture = WiiRepressGesture()
    var motionSensitivity: Int? = null
        private set

    fun configureMotionSensitivity(value: Int?) {
        motionSensitivity = value?.coerceIn(25, 100)
    }

    private var repressFiring = false
    private var key = KeyEvent.KEYCODE_BUTTON_B
    private var contact = false
    private var firing = false
    private var enabled = false

    fun configure(value: Boolean) {
        if (enabled == value) return
        neutralize()
        enabled = value
        gate.setWiiPointerEnabled(value)
    }

    fun toggle(target: Int) {
        if (!enabled || target !in FIRE_KEYS) return
        val next = !mutableArmed.value || key != target
        disableRepress()
        release()
        key = target
        mutableArmed.value = next
    }

    fun toggleRepress(target: Int) {
        if (!enabled || target !in FIRE_KEYS) return
        val next = !mutableRepressEnabled.value || key != target
        release()
        mutableArmed.value = false
        disableRepress()
        key = target
        mutableRepressEnabled.value = next
    }

    /** Relative stick only. Returns action ownership, never a command to suppress subsequent aiming. */
    fun relativeDirection(
        neutral: Boolean?,
        now: Long,
    ): Boolean {
        val pressed = gesture.update(neutral, now, enabled && mutableRepressEnabled.value)
        if (pressed != repressFiring) {
            repressFiring = gate.setSource(key, "motionarc-repress", pressed) && pressed
        }
        return repressFiring
    }

    private fun disableRepress() {
        if (repressFiring) gate.setSource(key, "motionarc-repress", false)
        repressFiring = false
        mutableRepressEnabled.value = false
        gesture.reset()
    }

    fun begin() {
        if (!enabled || contact) return
        contact = true
        if (mutableArmed.value) {
            firing = gate.setSource(key, "wii-pointer-fire", true)
        }
    }

    fun end() {
        contact = false
        release()
    }

    fun neutralize() {
        disableRepress()
        release()
        mutableArmed.value = false
        // Keep a held contact ineligible until it actually ends.
    }

    fun gateCleared() {
        repressFiring = false
        mutableRepressEnabled.value = false
        gesture.reset()
        firing = false
        mutableArmed.value = false
    }

    private fun release() {
        if (firing) gate.setSource(key, "wii-pointer-fire", false)
        firing = false
    }

    companion object {
        val FIRE_KEYS = setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B)
    }
}
