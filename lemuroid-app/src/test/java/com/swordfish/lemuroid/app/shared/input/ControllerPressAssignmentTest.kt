package com.swordfish.lemuroid.app.shared.input

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ControllerPressAssignmentTest {
    @Test fun stickCaptureWaitsForSelectedDeviceRelease() {
        val capture = ControllerPressAssignment()
        val axis = PadActions.right.first()
        capture.start(4)
        capture.captureHat(4, axis, true)
        capture.captureHat(5, axis, false)
        org.junit.Assert.assertTrue(capture.waiting)
        capture.captureHat(4, axis, false)
        org.junit.Assert.assertEquals(axis, capture.source)
        capture.clear()
        org.junit.Assert.assertFalse(capture.active)
    }

    private fun event(
        device: Int,
        action: Int,
        key: Int,
        repeat: Int = 0,
        time: Long = 100L,
    ) = KeyEvent(time, time + 10, action, key, repeat, 0, device, 0, 0, InputDevice.SOURCE_GAMEPAD)

    @Test
    fun selectedDeviceMatchedReleaseIsRequired() {
        val capture = ControllerPressAssignment()
        val key = KeyEvent.KEYCODE_BUTTON_A
        capture.start(41)
        assertTrue(capture.capture(event(42, KeyEvent.ACTION_DOWN, key)))
        assertTrue(capture.capture(event(42, KeyEvent.ACTION_UP, key)))
        assertTrue(capture.capture(event(41, KeyEvent.ACTION_UP, key)))
        assertTrue(capture.capture(event(41, KeyEvent.ACTION_DOWN, key, repeat = 1)))
        assertNull(capture.source)
        assertTrue(capture.capture(event(41, KeyEvent.ACTION_DOWN, key)))
        assertTrue(capture.capture(event(41, KeyEvent.ACTION_UP, key, time = 200L)))
        assertNull(capture.source)
        assertTrue(capture.capture(event(41, KeyEvent.ACTION_UP, key)))
        assertEquals(key, capture.source)
        assertFalse(capture.waiting)
        assertFalse(capture.capture(event(41, KeyEvent.ACTION_DOWN, key)))
    }

    @Test
    fun clearingCaptureRejectsStaleReleaseAndReservedKeysRemainAvailable() {
        val capture = ControllerPressAssignment()
        val key = KeyEvent.KEYCODE_BUTTON_B
        capture.start(41)
        assertFalse(capture.capture(event(41, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)))
        assertFalse(capture.capture(event(41, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        capture.capture(event(41, KeyEvent.ACTION_DOWN, key))
        capture.clear()
        capture.start(41)
        capture.capture(event(41, KeyEvent.ACTION_UP, key))
        assertNull(capture.source)
        capture.captureHat(42, KeyEvent.KEYCODE_DPAD_LEFT, true)
        capture.captureHat(42, KeyEvent.KEYCODE_DPAD_LEFT, false)
        assertNull(capture.source)
        capture.captureHat(41, KeyEvent.KEYCODE_DPAD_LEFT, true)
        capture.captureHat(41, KeyEvent.KEYCODE_DPAD_LEFT, false)
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, capture.source)
        capture.clear()
        assertFalse(capture.active)
    }
}
