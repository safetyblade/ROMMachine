package com.swordfish.lemuroid.app.shared.game.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiiRepressGestureTest {
    @Test
    fun movementAndOrdinaryAimNeverActivate() {
        val g = WiiRepressGesture()
        assertFalse(g.update(false, 0, true))
        assertFalse(g.update(false, 500, true))
        assertFalse(g.update(null, 510, true))
        assertFalse(g.update(true, 610, true))
        assertFalse(g.update(false, 650, true))
    }

    @Test
    fun settledReleaseThenNeutralRepressOwnsActionUntilLift() {
        val g = WiiRepressGesture()
        assertFalse(g.update(true, 0, true))
        assertFalse(g.update(null, 140, true))
        assertTrue(g.update(true, 230, true))
        assertTrue(g.update(false, 330, true))
        assertFalse(g.update(null, 450, true))
        assertFalse(g.update(true, 530, true))
    }

    @Test
    fun expiredOrMovingRepressCannotFire() {
        val g = WiiRepressGesture()
        g.update(true, 0, true)
        g.update(null, 150, true)
        assertFalse(g.update(true, 500, true))
        g.update(null, 650, true)
        assertFalse(g.update(false, 720, true))
    }

    @Test
    fun resetAndDisabledModeNeverArmOldContact() {
        val g = WiiRepressGesture()
        g.update(true, 0, true)
        g.reset()
        g.update(null, 200, true)
        assertFalse(g.update(true, 280, true))
        g.update(null, 450, false)
        assertFalse(g.update(true, 540, true))
        g.update(null, 700, true)
        g.reset()
        assertFalse(g.update(true, 800, true))
    }

    @Test
    fun immediateContactBounceDoesNotFire() {
        val g = WiiRepressGesture()
        g.update(true, 0, true)
        g.update(null, 140, true)
        assertFalse(g.update(true, 150, true))
    }
}
