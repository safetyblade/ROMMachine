package com.swordfish.lemuroid.app.shared.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JuniorPlayroomTest {
    private var managerAuthed = false

    private val config =
        JuniorPolicyConfig(approvedContentIds = setOf("cart-a", "cart-c"), sessionLimitMinutes = 30)

    private val playroom = JuniorPlayroom(config) { managerAuthed }

    private val candidates = listOf("cart-a", "cart-b", "cart-c")

    private val activity =
        listOf(
            PlayroomActivityRecord("cart-a", 2, 120_000L, 100L, isFavorite = true),
            PlayroomActivityRecord("cart-b", 5, 300_000L, 900L, isFavorite = true),
            PlayroomActivityRecord("cart-c", 1, 60_000L, 500L, isFavorite = false),
        )

    @Test
    fun nonJuniorProfilesGetNoPlayroomSurface() {
        assertFalse(playroom.surface(ProfileKind.STANDARD, candidates, activity).available)
        assertFalse(playroom.surface(ProfileKind.MANAGER, candidates, activity).available)
    }

    @Test
    fun shelfContainsOnlyPolicyApprovedCartridges() {
        val surface = playroom.surface(ProfileKind.JUNIOR, candidates, activity)
        assertTrue(surface.available)
        assertEquals(listOf("cart-a", "cart-c"), surface.shelf)
    }

    @Test
    fun lockedJuniorSurfaceHasNoManagerAffordances() {
        val surface = playroom.surface(ProfileKind.JUNIOR, candidates, activity)
        assertFalse(surface.managerAffordancesVisible)
        managerAuthed = true
        assertTrue(playroom.surface(ProfileKind.JUNIOR, candidates, activity).managerAffordancesVisible)
    }

    @Test
    fun activityProjectionIsFilteredToTheApprovedSet() {
        val surface = playroom.surface(ProfileKind.JUNIOR, candidates, activity)
        assertEquals(listOf("cart-c", "cart-a"), surface.recentlyPlayed.map { it.cartridgeId })
        assertEquals(listOf("cart-a"), surface.favourites.map { it.cartridgeId })
    }

    @Test
    fun sessionLimitIsInformationOnlyAndEnforcementStaysDisabled() {
        val surface = playroom.surface(ProfileKind.JUNIOR, candidates, activity)
        assertEquals(30, surface.sessionLimitMinutesInfo)
        assertFalse(config.sessionLimitEnforcementEnabled)
    }
}
