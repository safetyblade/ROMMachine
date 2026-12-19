package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VitaLifecyclePolicyTest {
    @Test
    fun screenshotOverlayRetainsPresentationButStopsInputUntilFocusReturns() {
        assertTrue(VitaLifecyclePolicy.retainDeck(true, true, false, false))
        assertTrue(VitaLifecyclePolicy.retainDeck(false, true, false, false))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, false, true, false, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(false, true, true, false, false, true))
        assertFalse(VitaLifecyclePolicy.retainDeck(true, true, true, true))
    }

    @Test
    fun gameplayRequiresRunningFocusedResumedSessionWithoutMenuOrNativePause() {
        assertTrue(VitaLifecyclePolicy.allowsGameplay(true, true, true, false, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(false, true, true, false, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, false, true, false, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, true, false, false, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, true, true, true, false, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, true, true, false, true, true))
        assertFalse(VitaLifecyclePolicy.allowsGameplay(true, true, true, false, false, false))
    }

    @Test
    fun onlyAssignedPhysicalControllerCanOwnVitaPortAndReplacementIsExplicit() {
        assertNull(VitaLifecyclePolicy.selectedDevice(emptyList()))
        assertNull(VitaLifecyclePolicy.selectedDevice(listOf(12 to null, 13 to 1)))
        val first = VitaLifecyclePolicy.selectedDevice(listOf(12 to 0, 13 to null))
        assertEquals(12, first)
        assertTrue(VitaLifecyclePolicy.acceptsController(first, 12))
        assertFalse(VitaLifecyclePolicy.acceptsController(first, 13))
        val replacement = VitaLifecyclePolicy.selectedDevice(listOf(13 to 0))
        assertEquals(13, replacement)
        assertFalse(VitaLifecyclePolicy.acceptsController(replacement, 12))
        assertTrue(VitaLifecyclePolicy.acceptsController(replacement, 13))
        assertFalse(VitaLifecyclePolicy.acceptsController(null, 13))
    }

    @Test
    fun clearedHeldKeysCannotRestartFromRepeatEvents() {
        assertTrue(VitaLifecyclePolicy.acceptsKeyDown(false, 0))
        assertTrue(VitaLifecyclePolicy.acceptsKeyDown(true, 1))
        assertFalse(VitaLifecyclePolicy.acceptsKeyDown(false, 1))
        assertFalse(VitaLifecyclePolicy.acceptsKeyDown(false, 25))
    }
}
