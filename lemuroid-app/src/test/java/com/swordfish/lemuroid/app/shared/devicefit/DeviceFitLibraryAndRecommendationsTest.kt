package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceFitLibraryAndRecommendationsTest {
    private val allSystems = setOf(SystemID.GB, SystemID.GAMECUBE, SystemID.WII)

    @Test
    fun visibilityAndImportStayIndependentThroughSelectionBuilder() {
        val suitability =
            mapOf(
                SystemID.GB to Suitability.COMFORTABLE,
                SystemID.GAMECUBE to Suitability.VARIABLE,
                SystemID.WII to Suitability.DEMANDING,
            )
        val prefs =
            DeviceFitLibraryFilter.preferencesFromSelection(
                visibilityMode = SystemSelection.COMFORTABLE_AND_VARIABLE,
                importMode = SystemSelection.COMFORTABLE,
                systems = allSystems,
                suitability = suitability,
            )
        assertEquals(setOf(SystemID.GB, SystemID.GAMECUBE), prefs.visibleSystems)
        assertEquals(setOf(SystemID.GB), prefs.automaticImportSystems)
    }

    @Test
    fun shelfFilterHidesButScannerAdmissionIsSeparate() {
        val prefs = SystemPreferences(visibleSystems = setOf(SystemID.GB), automaticImportSystems = setOf(SystemID.WII))
        val games = listOf("gb-game", "wii-game")
        val visible =
            DeviceFitLibraryFilter.filterVisible(
                games,
                { if (it == "gb-game") SystemID.GB else SystemID.WII },
                prefs,
            ) { true }
        assertEquals(listOf("gb-game"), visible)
        assertEquals(
            DeviceFitLibraryFilter.Admission.SKIP_AUTOMATIC,
            DeviceFitLibraryFilter.automaticImportAdmission(SystemID.GB, prefs, authorised = true),
        )
        assertEquals(
            DeviceFitLibraryFilter.Admission.ADMIT,
            DeviceFitLibraryFilter.automaticImportAdmission(SystemID.WII, prefs, authorised = true),
        )
    }

    @Test
    fun manualImportAndLaunchWarnButNeverBlockAuthorisedAdult() {
        val prefs = SystemPreferences(visibleSystems = emptySet(), automaticImportSystems = emptySet())
        assertEquals(
            DeviceFitLibraryFilter.Admission.ADMIT_WITH_WARNING,
            DeviceFitLibraryFilter.manualImportAdmission(SystemID.WII, prefs, authorised = true),
        )
        assertEquals(
            DeviceFitLibraryFilter.LaunchDecision.ALLOW_WITH_WARNING,
            DeviceFitLibraryFilter.launchDecision(
                SystemID.WII,
                prefs,
                authorised = true,
                suitability = Suitability.DEMANDING,
            ),
        )
        assertEquals(
            DeviceFitLibraryFilter.LaunchDecision.ALLOW,
            DeviceFitLibraryFilter.launchDecision(
                SystemID.GB,
                SystemPreferences(),
                authorised = true,
                suitability = Suitability.COMFORTABLE,
            ),
        )
    }

    @Test
    fun juniorAuthorisationCannotBeBypassedByDeviceFitPreferences() {
        val permissive = SystemPreferences()
        assertEquals(
            DeviceFitLibraryFilter.Admission.DENY_UNAUTHORISED,
            DeviceFitLibraryFilter.manualImportAdmission(SystemID.GB, permissive, authorised = false),
        )
        assertEquals(
            DeviceFitLibraryFilter.Admission.DENY_UNAUTHORISED,
            DeviceFitLibraryFilter.automaticImportAdmission(SystemID.GB, permissive, authorised = false),
        )
        assertEquals(
            DeviceFitLibraryFilter.LaunchDecision.DENY_UNAUTHORISED,
            DeviceFitLibraryFilter.launchDecision(
                SystemID.GB,
                permissive,
                authorised = false,
                suitability = Suitability.COMFORTABLE,
            ),
        )
        assertTrue(DeviceFitLibraryFilter.filterVisible(listOf("g"), { SystemID.GB }, permissive) { false }.isEmpty())
    }

    @Test
    fun restoringHiddenSystemsIsPreferenceOnly() {
        val prefs = SystemPreferences(visibleSystems = setOf(SystemID.GB), automaticImportSystems = emptySet())
        assertEquals(setOf(SystemID.GAMECUBE, SystemID.WII), DeviceFitLibraryFilter.hiddenSystems(allSystems, prefs))
        val restored = DeviceFitLibraryFilter.restoreVisibility(prefs, setOf(SystemID.WII))
        assertEquals(setOf(SystemID.GB, SystemID.WII), restored.visibleSystems)
        // Import eligibility is untouched by a visibility restore.
        assertEquals(emptySet<SystemID>(), restored.automaticImportSystems)
        assertEquals(null, DeviceFitLibraryFilter.restoreAllVisibility(prefs).visibleSystems)
    }

    @Test
    fun filteringNeverDeletesAnything() {
        // The filter API returns a new list; the source collection is untouched,
        // which is the preservation guarantee Shelf/GEM/scanner rely on.
        val source = mutableListOf("a", "b", "c")
        val prefs = SystemPreferences(visibleSystems = emptySet(), automaticImportSystems = emptySet())
        val filtered = DeviceFitLibraryFilter.filterVisible(source, { SystemID.GB }, prefs) { true }
        assertTrue(filtered.isEmpty())
        assertEquals(3, source.size)
    }

    @Test
    fun recommendationsOnlyInitialiseUnsetWithApproval() {
        val rec =
            Recommendation(value = "ENHANCED", reason = "test", targetUnset = true)
        assertEquals("ENHANCED", rec.approvedValue(approved = true))
        assertEquals(null, rec.approvedValue(approved = false))
        val setRec = rec.copy(targetUnset = false)
        assertEquals(null, setRec.approvedValue(approved = true))
    }

    @Test
    fun perGameSettingsAlwaysWinOverRecommendations() {
        val existing = mapOf("engine" to "custom-engine", "visual" to "CRT")
        val recommended = mapOf("engine" to "recommended-engine", "visual" to "ENHANCED", "renderer" to "Vulkan")
        val merged = DeviceFitRecommendations.initialiseQuickSetup(existing, recommended, approved = true)
        assertEquals("custom-engine", merged["engine"])
        assertEquals("CRT", merged["visual"])
        assertEquals("Vulkan", merged["renderer"])
        assertEquals(existing, DeviceFitRecommendations.initialiseQuickSetup(existing, recommended, approved = false))
    }

    @Test
    fun manualEngineChoiceWinsOverRecommendation() {
        val rec = DeviceFitRecommendations.engine(SystemID.GB, listOf("first", "second"), manualChoice = "second")
        assertEquals("second", rec.value)
        assertFalse(rec.targetUnset)
    }

    @Test
    fun gemBoostRanksWithoutHiding() {
        assertTrue(
            DeviceFitRecommendations.gemRankBoost(Suitability.COMFORTABLE) >
                DeviceFitRecommendations.gemRankBoost(Suitability.DEMANDING),
        )
        val items = listOf("demanding", "comfortable")
        val sorted =
            DeviceFitRecommendations.sortForGem(
                items,
                { if (it == "comfortable") SystemID.GB else SystemID.WII },
                mapOf(SystemID.GB to Suitability.COMFORTABLE, SystemID.WII to Suitability.DEMANDING),
            )
        assertEquals(listOf("comfortable", "demanding"), sorted)
        assertEquals(2, sorted.size)
    }

    @Test
    fun diagnosticsExportContainsNoPathsOrIds() {
        val hardware =
            HardwareEvidence(
                androidApi = EvidenceValue.detected(33),
                architectures = EvidenceValue.detected(setOf("arm64-v8a")),
                glesVersion = EvidenceValue.detected(0x00030000),
                vulkanVersion = EvidenceValue.detected(0x00401000),
                totalRamBytes = EvidenceValue.detected(1024L),
                availableStorageBytes = EvidenceValue.detected(2048L),
                renderingBackends = setOf(RenderingBackend.VULKAN),
                collectedAtMillis = 7L,
            )
        val context = hardware.context("e1", "s1")
        val assessment =
            SystemAssessment(
                SystemID.GB,
                context,
                7L,
                EvidenceKind.ESTIMATED,
                Suitability.COMFORTABLE,
                RuntimeReadiness.AVAILABLE,
                reasons = listOf("ok"),
            )
        val export = DeviceFitRecommendations.diagnosticsExport(listOf(assessment), hardware, context)
        assertTrue(export.contains("GB: COMFORTABLE"))
        assertFalse(export.contains("/"))
        assertFalse(export.contains("serial"))
    }
}
