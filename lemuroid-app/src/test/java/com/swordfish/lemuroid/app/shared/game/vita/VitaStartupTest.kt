package com.swordfish.lemuroid.app.shared.game.vita

import com.swordfish.lemuroid.app.shared.game.vita.VitaStartup.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VitaStartupTest {
    @Test
    fun exactBufferExtentIsRequiredForScaledWindow() {
        val launch = VitaStartup()
        val present = { width: Int, height: Int -> width == 960 && height == 544 }
        assertTrue(launch.guestBufferPresented(true, 960, 544, present))
        assertFalse(launch.guestBufferPresented(true, 1920, 1088, present))
        assertFalse(launch.guestBufferPresented(false, 960, 544, present))
        assertFalse(launch.guestBufferPresented(true, 0, 0) { _, _ -> true })
    }

    @Test
    fun staleFramesAndActiveSessionsCannotFinishLoading() {
        val launch = VitaStartup()
        assertEquals(Stage.ENGINE, launch.stage(false, true, true, true))
        assertEquals(Stage.GUEST, launch.stage(true, false, true, true))
        assertEquals(Stage.LAYOUT, launch.stage(true, true, false, true))
        assertEquals(Stage.FRAME, launch.stage(true, true, true, false))
        assertEquals(Stage.PRESENTED, launch.stage(true, true, true, true))
    }

    @Test
    fun onlyForegroundTimeCountsTowardTheStartupDeadline() {
        val launch = VitaStartup()
        launch.foreground(100)
        launch.foreground(200)
        launch.background(1100)
        assertFalse(launch.expired(200000))
        launch.foreground(200000)
        assertFalse(launch.expired(288999))
        assertTrue(launch.expired(289000))
    }
}
