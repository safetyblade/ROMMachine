package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameProgressMonitorTest {
    @Test
    fun noCallbackIsNotAFrozenGuestClaim() {
        val monitor = FrameProgressMonitor(30_000)
        assertEquals("WAITING", monitor.sample(0, true, true).status)
        assertEquals("NO_RECENT_CORE_CALLBACK", monitor.sample(30_000, true, true).status)
        assertNull(monitor.sample(30_000, true, true).lastAt)
        monitor.callback(1234)
        val resumed = monitor.sample(40_000, true, true)
        assertEquals("CALLBACKS_OBSERVED", resumed.status)
        assertEquals(1L, resumed.count)
        assertEquals(1234L, resumed.lastAt)
    }

    @Test
    fun pausedTimeDoesNotCountTowardsStall() {
        val monitor = FrameProgressMonitor(30_000)
        monitor.sample(0, true, true)
        assertEquals("PAUSED", monitor.sample(10_000, false, true).status)
        assertEquals("WAITING", monitor.sample(100_000, true, true).status)
        assertEquals("WAITING", monitor.sample(129_999, true, true).status)
        assertEquals("NO_RECENT_CORE_CALLBACK", monitor.sample(130_000, true, true).status)
        assertEquals("NOT_SUPPORTED", monitor.sample(130_000, true, false).status)
    }
}
