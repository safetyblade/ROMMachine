package com.swordfish.lemuroid.app.shared.game.xbox360

import android.view.KeyEvent
import android.view.MotionEvent
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class Xbox360PadTest {
    @Test fun fourNativeSlotsStayIndependentAcrossRemovalAndRebind() {
        val pads = Array(4) { XboxPadState() }
        val touch = XboxPadState()
        val ports = Xbox360Pad.Ports()
        val events = mutableMapOf<Int, Int>()

        fun send(mask: Int) {
            events.clear()
            ports.send(mask, pads, touch) { index, value -> events[index] = value }
        }
        pads.forEachIndexed { i, pad ->
            pad.key(KeyEvent.KEYCODE_BUTTON_A, true)
            pad.direction(1, if (i % 2 == 0) -1f else 1f, 0f)
        }
        send(15)
        assertEquals(100, events.size)
        assertEquals(-32767, events[16])
        assertEquals(32767, events[50])
        pads[0].clear()
        pads[2].clear()
        send(11)
        assertEquals(0, events[88])
        assertEquals(0, events[4])
        assertFalse(events.keys.any { it in 32..63 || it >= 96 })
        touch.key(KeyEvent.KEYCODE_BUTTON_SELECT, true)
        send(1)
        assertEquals(1, events[8])
        assertEquals(0, events[56])
        ports.invalidate()
        send(1)
        assertEquals(0, events[88])
        assertEquals(1, events[8])
    }

    @Test fun nativeOrderBumpersTriggersAndSignedSticks() {
        val pad = XboxPadState()
        pad.key(KeyEvent.KEYCODE_BUTTON_A, true)
        pad.key(KeyEvent.KEYCODE_BUTTON_L1, true)
        pad.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        pad.key(KeyEvent.KEYCODE_BUTTON_SELECT, true)
        pad.direction(1, -1f, -.5f)
        pad.direction(2, 1f, 1f)
        val values = Xbox360Pad.values(pad)
        assertEquals(24, values.size)
        assertEquals(255, values[4])
        assertEquals(255, values[10])
        assertEquals(1, values[8])
        assertEquals(255, values[15])
        assertEquals(0, values[14])
        assertEquals(-32767, values[16])
        assertEquals(-16383, values[19])
        assertEquals(32767, values[21])
        assertEquals(32767, values[22])
        pad.clear()
        assertArrayEquals(IntArray(24), Xbox360Pad.values(pad))
    }

    @Test fun releasingOneInputSourceDoesNotReleaseTheOther() {
        val hardware = XboxPadState()
        val touch = XboxPadState()
        hardware.key(KeyEvent.KEYCODE_BUTTON_B, true)
        touch.key(KeyEvent.KEYCODE_BUTTON_B, true)
        touch.clear()
        assertEquals(255, Xbox360Pad.merged(hardware, touch)[5])
        hardware.clear()
        assertArrayEquals(IntArray(24), Xbox360Pad.merged(hardware, touch))
    }

    @Test fun dispatchSendsOnlyChangesAndResynchronizesAfterReset() {
        val dispatch = Xbox360Pad.Dispatch()
        val values = IntArray(24)
        val events = mutableListOf<Pair<Int, Int>>()
        val submit: (Int, Int) -> Unit = { index, value -> events.add(index to value) }
        dispatch.send(values, submit)
        assertEquals(24, events.size)
        events.clear()
        dispatch.send(values, submit)
        assertEquals(emptyList<Pair<Int, Int>>(), events)
        values[9] = 1
        dispatch.send(values, submit)
        values[9] = 0
        dispatch.send(values, submit)
        assertEquals(listOf(9 to 1, 9 to 0), events)
        events.clear()
        dispatch.invalidate()
        dispatch.send(values, submit)
        assertEquals(24, events.size)
    }

    @Test fun xeniaReceivesTriggerMaximumAndZeroReleaseWithoutGuestMenu() {
        val hardware = XboxPadState()
        val touch = XboxPadState()
        val rt = KeyEvent.KEYCODE_BUTTON_R2
        hardware.motion { axis -> if (axis == MotionEvent.AXIS_RTRIGGER) .75f else 0f }
        touch.motionArcTrigger(rt, .5f)
        touch.key(KeyEvent.KEYCODE_BUTTON_R1, true)
        assertFalse(touch.key(KeyEvent.KEYCODE_BUTTON_MODE, true))
        var values = Xbox360Pad.merged(hardware, touch)
        assertEquals(255, values[11])
        assertEquals(191, values[15])
        touch.key(rt, true)
        assertEquals(255, Xbox360Pad.merged(hardware, touch)[15])
        touch.key(rt, false)
        hardware.clear()
        assertEquals(127, Xbox360Pad.merged(hardware, touch)[15])
        touch.motionArcTrigger(rt, 0f)
        values = Xbox360Pad.merged(hardware, touch)
        assertEquals(0, values[15])
        assertEquals(255, values[11])
    }

    @Test
    fun touchPressureCapPreservesPhysicalTriggersAndFinalRelease() {
        val touch = XboxPadState()
        val physical = XboxPadState()
        touch.setTriggerLimits(100, 50)
        touch.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(127, Xbox360Pad.merged(physical, touch)[15])
        physical.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(255, Xbox360Pad.merged(physical, touch)[15])
        touch.key(KeyEvent.KEYCODE_BUTTON_R2, false)
        touch.motionArcTrigger(KeyEvent.KEYCODE_BUTTON_R2, 0.25f)
        physical.key(KeyEvent.KEYCODE_BUTTON_R2, false)
        assertEquals(63, Xbox360Pad.merged(physical, touch)[15])
        touch.clear()
        assertEquals(0, Xbox360Pad.merged(physical, touch)[15])
        physical.setTriggerLimits(100, 25)
        physical.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(63, Xbox360Pad.merged(physical, touch)[15])
        touch.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(127, Xbox360Pad.merged(physical, touch)[15])
        physical.motion { axis -> if (axis == MotionEvent.AXIS_RTRIGGER) .8f else 0f }
        assertEquals(204, Xbox360Pad.merged(physical, touch)[15])
        touch.motionArcTrigger(KeyEvent.KEYCODE_BUTTON_R2, .9f)
        assertEquals(229, Xbox360Pad.merged(physical, touch)[15])
        physical.clear()
        touch.clear()
        assertEquals(0, Xbox360Pad.merged(physical, touch)[15])
    }

    @Test
    fun heldModifierChangesOnlyTheDigitalSourceAndClearsOnRelease() {
        val pad = XboxPadState()
        pad.setTriggerLimits(100, 50, rightModifier = KeyEvent.KEYCODE_BUTTON_THUMBR)
        pad.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(255, Xbox360Pad.values(pad)[15])
        pad.key(KeyEvent.KEYCODE_BUTTON_THUMBR, true)
        assertEquals(127, Xbox360Pad.values(pad)[15])
        pad.motionArcTrigger(KeyEvent.KEYCODE_BUTTON_R2, .8f)
        assertEquals(204, Xbox360Pad.values(pad)[15])
        pad.motionArcTrigger(KeyEvent.KEYCODE_BUTTON_R2, 0f)
        pad.key(KeyEvent.KEYCODE_BUTTON_THUMBR, false)
        assertEquals(255, Xbox360Pad.values(pad)[15])
        pad.clear()
        assertEquals(0, Xbox360Pad.values(pad)[15])
    }
}
