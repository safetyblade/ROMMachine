package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import android.view.MotionEvent
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.NativeProfile
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Preset
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcNativeSessionTest {
    private val key = KeyEvent.KEYCODE_BUTTON_R1
    private val buttons = mutableListOf<Pair<Int, Int>>()
    private val axes = mutableListOf<Triple<Stick, Float, Float>>()
    private val gate = PivotArcHeldInputGate { action, code -> buttons += action to code }
    private val session = MotionArcNativeSession(gate) { stick, x, y -> axes += Triple(stick, x, y) }

    init {
        gate.onNeutralized = session::gateCleared
    }

    @Test
    fun nativeStickTapsAreEdgesAndManualOwnerRetainsTheSameKey() {
        session.configure(MotionArcNativeSession.Route(NativeProfile(), key))
        assertFalse(session.begin(1, true, 0, 64))
        assertTrue(session.begin(1, true, 64, 64))
        assertFalse(session.begin(2, false, 64, 64))
        session.move(1, 1f, -1f)
        assertEquals(Triple(Stick.RIGHT, 1f, -1f), axes.last())
        gate.setSource(key, "touch", true)
        session.end(1)
        session.move(2, 1f, 1f)
        assertEquals(Triple(Stick.RIGHT, 0f, 0f), axes.last())
        assertEquals(listOf(KeyEvent.ACTION_DOWN to key), buttons)
        gate.setSource(key, "touch", false)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to key, KeyEvent.ACTION_UP to key), buttons)
    }

    @Test
    fun lifecycleClearRejectsFurtherMovementAndRacerUsesInvertedLeftStick() {
        val profile = NativeProfile(preset = Preset.RACER, invertX = true, deadzonePercent = 10)
        session.configure(MotionArcNativeSession.Route(profile, key))
        assertTrue(session.begin(3, true, 64, 64))
        session.move(3, 1f, 1f)
        assertEquals(Triple(Stick.LEFT, -1f, 1f), axes.last())
        gate.clear()
        val cleared = axes.toList()
        session.move(3, 1f, 1f)
        session.end(3)
        assertEquals(cleared, axes)
        assertEquals(Triple(Stick.LEFT, 0f, 0f), axes.last())
        assertEquals(listOf(KeyEvent.ACTION_DOWN to key, KeyEvent.ACTION_UP to key), buttons)
    }

    @Test
    fun nativeTriggerMergesWithManualAndPhysicalPressureAndNeutralizesOnClear() {
        val pad = XboxPadState(stickDeadzone = 0f)
        val controllerGate = PivotArcHeldInputGate { edge, code -> pad.key(code, edge == KeyEvent.ACTION_DOWN) }
        val rt = KeyEvent.KEYCODE_BUTTON_R2
        val motion =
            MotionArcNativeSession(controllerGate, pressure = pad::motionArcTrigger) { stick, x, down ->
                pad.direction(if (stick == Stick.LEFT) 1 else 2, x, -down)
            }
        controllerGate.onNeutralized = motion::gateCleared
        val route = MotionArcNativeSession.Route(NativeProfile(pressurePercent = 50), rt, analogTrigger = true)
        motion.configure(route)
        assertTrue(motion.begin(1, true, 64, 64))
        motion.move(1, 0f, -1f)
        assertEquals(32767, pad.ry)

        fun rightTrigger(): Int = (pad.analog ushr 56).toInt()
        assertEquals(127, rightTrigger())
        pad.key(rt, true)
        assertEquals(255, rightTrigger())
        pad.key(rt, false)
        assertEquals(127, rightTrigger())
        pad.motion { axis -> if (axis == MotionEvent.AXIS_RTRIGGER) .75f else 0f }
        assertEquals(191, rightTrigger())
        motion.move(1, 0f, -1f)
        assertEquals(32767, pad.ry)
        controllerGate.clear()
        assertEquals(0, pad.ry)
        assertEquals(191, rightTrigger())
        pad.motion { 0f }
        assertEquals(0, rightTrigger())
    }
}
