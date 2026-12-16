package com.swordfish.lemuroid.app.shared.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JuniorPlayroomScreenModelTest {
    private var managerAuthed = false

    private val config =
        JuniorPolicyConfig(approvedContentIds = setOf("cart-a", "cart-c"), sessionLimitMinutes = 30)

    private val core =
        JuniorPlayroomScreenCore(
            playroom = JuniorPlayroom(config) { managerAuthed },
            titles = PlayroomTitleLookup { id -> mapOf("cart-a" to "Alpha", "cart-c" to "Gamma")[id] },
        )

    private val candidates = listOf("cart-a", "cart-b", "cart-c")

    private val activity =
        listOf(
            PlayroomActivityInput("cart-a", 2, 120_000L, 100L, isFavorite = true),
            PlayroomActivityInput("cart-b", 5, 300_000L, 900L, isFavorite = true),
            PlayroomActivityInput("cart-c", 1, 60_000L, 500L, isFavorite = false),
        )

    @Test
    fun activityInputMapsToPlayroomRecord() {
        val record = PlayroomActivityInput("cart-a", 2, 120_000L, 100L, isFavorite = true).toRecord()
        assertEquals(PlayroomActivityRecord("cart-a", 2, 120_000L, 100L, true), record)
    }

    @Test
    fun shelfResolvesTitlesAndKeepsOnlyApprovedCartridges() {
        val model = core.model(ProfileKind.JUNIOR, candidates, activity)
        assertTrue(model.available)
        assertEquals(listOf("Alpha", "Gamma"), model.shelf.map { it.title })
        assertEquals(listOf("Gamma", "Alpha"), model.recentlyPlayed.map { it.title })
        assertEquals(listOf("Alpha"), model.favourites.map { it.title })
    }

    @Test
    fun unknownTitleFallsBackToTheCartridgeId() {
        val model =
            JuniorPlayroomScreenCore(JuniorPlayroom(config) { false }, PlayroomTitleLookup { null })
                .model(ProfileKind.JUNIOR, candidates, activity)
        assertEquals(listOf("cart-a", "cart-c"), model.shelf.map { it.title })
    }

    @Test
    fun nonJuniorProfileGetsTheTruthfulUnavailableState() {
        val model = core.model(ProfileKind.STANDARD, candidates, activity)
        assertFalse(model.available)
        assertEquals("The Playroom is a Junior-profile surface", model.unavailableText)
        assertTrue(model.shelf.isEmpty())
        assertFalse(model.showManagerAffordances)
    }

    @Test
    fun managerAffordancesFollowTheSurfaceExactly() {
        assertFalse(core.model(ProfileKind.JUNIOR, candidates, activity).showManagerAffordances)
        managerAuthed = true
        assertTrue(core.model(ProfileKind.JUNIOR, candidates, activity).showManagerAffordances)
    }

    @Test
    fun sessionLimitIsInformationOnlyAndEnforcementStaysOff() {
        val model = core.model(ProfileKind.JUNIOR, candidates, activity)
        assertEquals(
            "Session limit: 30 minutes — for information only. Play is not stopped when it is reached.",
            model.sessionLimitText,
        )
        assertFalse(config.sessionLimitEnforcementEnabled)
    }

    @Test
    fun firstUseNoteDismissesOnce() {
        assertTrue(core.model(ProfileKind.JUNIOR, candidates, activity).firstUseNote != null)
        core.dismissFirstUseNote()
        assertNull(core.model(ProfileKind.JUNIOR, candidates, activity).firstUseNote)
    }
}
