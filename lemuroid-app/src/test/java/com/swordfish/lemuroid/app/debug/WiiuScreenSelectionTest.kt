package com.swordfish.lemuroid.app.debug

import org.junit.Assert.assertEquals
import org.junit.Test

class WiiuScreenSelectionTest {
    @Test
    fun unacknowledgedPulseStopsAndReturnsPointerOwnership() {
        var selection = WiiuScreenSelection(2)
        var pulses = 0
        repeat(60) { selection = selection.observe(1) { pulses++ } }
        assertEquals(1, pulses)
        assertEquals(true, selection.unavailable)
        assertEquals(0, selection.target)
    }

    @Test
    fun allNativeDestinationsWaitForChangedFrameAndNeverRepeatAPulse() {
        for (start in 1..3) for (target in 1..3) {
            var request = WiiuScreenSelection(target)
            var pulses = 0
            var frame = start
            repeat(3) {
                request = request.observe(frame) { pulses++ }
                val count = pulses
                request = request.observe(0) { pulses++ }
                request = request.observe(frame) { pulses++ }
                assertEquals(count, pulses)
                frame = frame % 3 + 1
            }
            assertEquals(0, request.target)
            assertEquals((target + 3 - start) % 3, pulses)
        }
    }
}
