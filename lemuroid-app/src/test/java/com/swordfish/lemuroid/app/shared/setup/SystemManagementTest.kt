package com.swordfish.lemuroid.app.shared.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemManagementTest {
    private val systems = listOf("gb", "ps2", "ps3", "wii")

    private val evidence =
        LibraryEvidence(
            gamesPerSystem = mapOf("ps3" to 12, "ps2" to 30),
            savesPerSystem = mapOf("ps3" to 40, "ps2" to 90),
            identitiesPerSystem = mapOf("ps3" to 12, "ps2" to 30),
        )

    @Test
    fun excludeHidesSystemFromVisibleListOnly() {
        val outcome = SystemManagement.exclude(SystemExclusionState(), "ps3", systems)
        assertTrue(outcome is ExclusionOutcome.Updated)
        val state = (outcome as ExclusionOutcome.Updated).state
        assertEquals(listOf("gb", "ps2", "wii"), SystemManagement.visibleSystems(systems, state))
        assertEquals(listOf("ps3"), SystemManagement.excludedSystems(state))
    }

    @Test
    fun excludeUnknownOrBlankSystemIsRejected() {
        assertTrue(SystemManagement.exclude(SystemExclusionState(), "atari", systems) is ExclusionOutcome.Rejected)
        assertTrue(SystemManagement.exclude(SystemExclusionState(), "", systems) is ExclusionOutcome.Rejected)
    }

    @Test
    fun excludeRestoreCycleLeavesLibraryEvidenceIdentical() {
        var state = SystemExclusionState()
        state = (SystemManagement.exclude(state, "ps3", systems) as ExclusionOutcome.Updated).state
        state = (SystemManagement.exclude(state, "ps2", systems) as ExclusionOutcome.Updated).state
        state = (SystemManagement.restore(state, "ps3") as ExclusionOutcome.Updated).state
        state = SystemManagement.restoreAll(state)
        assertEquals(SystemExclusionState(), state)
        assertTrue(SystemManagement.recoveryCheck(evidence, evidence))
    }

    @Test
    fun recoveryCheckDetectsAnyLibraryChange() {
        val changed = evidence.copy(gamesPerSystem = evidence.gamesPerSystem + ("ps3" to 11))
        assertFalse(SystemManagement.recoveryCheck(evidence, changed))
    }

    @Test
    fun restoreIsIdempotent() {
        val state = SystemExclusionState(setOf("ps3"))
        val once = (SystemManagement.restore(state, "ps3") as ExclusionOutcome.Updated).state
        val twice = (SystemManagement.restore(once, "ps3") as ExclusionOutcome.Updated).state
        assertEquals(once, twice)
        assertTrue(twice.excluded.isEmpty())
    }

    @Test
    fun visibilityAndAutomaticAdmissionAreIndependentAndPreserveLegacyPreferences() {
        val state = SystemExclusionState(excluded = setOf("ps3"), automaticImportExcluded = setOf("wii"))
        assertTrue(SystemManagement.admitsAutomaticImport(state, "ps3", authorised = true))
        assertFalse(SystemManagement.admitsAutomaticImport(state, "wii", authorised = true))
        assertFalse(SystemManagement.admitsAutomaticImport(state, "gb", authorised = false))
        assertTrue("wii" in SystemManagement.visibleSystems(systems, state))
        assertEquals(state, SystemExclusionCodec.decode(SystemExclusionCodec.encode(state)))
        assertEquals(setOf("wii"), SystemManagement.restoreAll(state).automaticImportExcluded)
        assertEquals(SystemExclusionState(setOf("ps3")), SystemExclusionCodec.decode("version=v1\nexcluded=ps3"))
    }

    @Test
    fun codecRoundTripsAndCorruptStateDecodesToNull() {
        val state = SystemExclusionState(setOf("ps3", "n3ds"))
        assertEquals(state, SystemExclusionCodec.decode(SystemExclusionCodec.encode(state)))
        assertEquals(
            SystemExclusionState(),
            SystemExclusionCodec.decode(SystemExclusionCodec.encode(SystemExclusionState())),
        )
        assertNull(SystemExclusionCodec.decode("version=v1\nexcluded="))
        assertNull(SystemExclusionCodec.decode("garbage"))
        assertNull(SystemExclusionCodec.decode(null))
    }
}
