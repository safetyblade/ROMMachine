package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceFitPolicyTest {
    private val context = AssessmentContext("device-v1", "engine-v1", "settings-v1")
    private val assessment =
        SystemAssessment(
            SystemID.GAMECUBE,
            context,
            100L,
            EvidenceKind.ESTIMATED,
            Suitability.COMFORTABLE,
            RuntimeReadiness.AVAILABLE,
        )

    @Test
    fun staleEvidenceBecomesUnverified() {
        assertEquals(Suitability.COMFORTABLE, assessment.currentSuitability(context))
        assertEquals(
            Suitability.NOT_VERIFIED,
            assessment.currentSuitability(context.copy(deviceEvidenceVersion = "device-v2")),
        )
        assertEquals(Suitability.NOT_VERIFIED, assessment.currentSuitability(context.copy(engineVersion = "engine-v2")))
        assertEquals(
            Suitability.NOT_VERIFIED,
            assessment.currentSuitability(context.copy(settingsVersion = "settings-v2")),
        )
    }

    @Test
    fun unavailableAndIncompatibleAreNotPerformanceRatings() {
        for (readiness in listOf(
            RuntimeReadiness.UNAVAILABLE,
            RuntimeReadiness.INCOMPATIBLE,
            RuntimeReadiness.UNKNOWN,
        )) {
            assertEquals(Suitability.NOT_VERIFIED, assessment.copy(readiness = readiness).currentSuitability(context))
        }
    }

    @Test
    fun suggestionsExcludeUnknownOnlyWhenUserSelectsFilter() {
        val systems = setOf(SystemID.GB, SystemID.GAMECUBE, SystemID.WII, SystemID.XBOX360)
        val advice =
            mapOf(
                SystemID.GB to Suitability.COMFORTABLE,
                SystemID.GAMECUBE to Suitability.VARIABLE,
                SystemID.WII to Suitability.DEMANDING,
            )
        assertEquals(systems, DeviceFitSelection.suggest(SystemSelection.ALL, systems, advice))
        assertEquals(setOf(SystemID.GB), DeviceFitSelection.suggest(SystemSelection.COMFORTABLE, systems, advice))
        assertEquals(
            setOf(SystemID.GB, SystemID.GAMECUBE),
            DeviceFitSelection.suggest(SystemSelection.COMFORTABLE_AND_VARIABLE, systems, advice),
        )
        assertEquals(
            setOf(SystemID.XBOX360),
            DeviceFitSelection.suggest(SystemSelection.CUSTOM, systems, advice, setOf(SystemID.XBOX360, SystemID.NES)),
        )
    }

    @Test
    fun visibilityAndAutomaticImportAreIndependent() {
        val preferences = SystemPreferences(setOf(SystemID.GB), setOf(SystemID.WII))
        assertTrue(preferences.isVisible(SystemID.GB, true))
        assertFalse(preferences.admitsAutomaticImport(SystemID.GB, true))
        assertFalse(preferences.isVisible(SystemID.WII, true))
        assertTrue(preferences.admitsAutomaticImport(SystemID.WII, true))
    }

    @Test
    fun defaultAllowsAllButNeverOverridesAuthorisation() {
        val preferences = SystemPreferences()
        assertTrue(preferences.isVisible(SystemID.XBOX360, true))
        assertTrue(preferences.admitsAutomaticImport(SystemID.XBOX360, true))
        assertFalse(preferences.isVisible(SystemID.GB, false))
        assertFalse(preferences.admitsAutomaticImport(SystemID.GB, false))
    }

    @Test
    fun explicitEmptySelectionIsNotUnrestricted() {
        val preferences = SystemPreferences(emptySet(), emptySet())
        assertFalse(preferences.isVisible(SystemID.GB, true))
        assertFalse(preferences.admitsAutomaticImport(SystemID.GB, true))
    }

    @Test
    fun reassessmentDoesNotMutateCommittedPreferences() {
        val selected = setOf(SystemID.GB)
        val committed = SystemPreferences(selected, selected)
        val advice = mapOf(SystemID.WII to Suitability.COMFORTABLE)
        val suggested =
            DeviceFitSelection.suggest(
                SystemSelection.COMFORTABLE,
                setOf(SystemID.GB, SystemID.WII),
                advice,
            )
        assertEquals(setOf(SystemID.WII), suggested)
        assertEquals(selected, committed.visibleSystems)
        assertEquals(selected, committed.automaticImportSystems)
    }

    @Test
    fun setupDraftReviewIncludesOnlyExplicitChanges() {
        val initial = SetupDraft("settings-v1")
        val edited =
            initial
                .withDisposition(SetupStage.VISUALS, StageDisposition.CHANGE)
                .withDisposition(SetupStage.FIRMWARE, StageDisposition.SKIP)
                .withDisposition(SetupStage.PLAYER, StageDisposition.KEEP)
        assertEquals(setOf(SetupStage.VISUALS), edited.changedStages())
        assertTrue(initial.changedStages().isEmpty())
        assertTrue(edited.reviewable("settings-v1", true))
        assertFalse(edited.reviewable("settings-v2", true))
        assertFalse(edited.reviewable("settings-v1", false))
        assertTrue(edited.withDisposition(SetupStage.VISUALS, StageDisposition.KEEP).changedStages().isEmpty())
    }
}
