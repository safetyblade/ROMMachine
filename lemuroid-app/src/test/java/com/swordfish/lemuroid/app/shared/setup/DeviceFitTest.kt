package com.swordfish.lemuroid.app.shared.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceFitTest {
    private val strongDevice =
        DeviceCapabilitySnapshot(
            androidApi = 34,
            architectures = setOf("arm64-v8a"),
            glesVersion = 0x00030002,
            vulkanVersion = 0x00401000,
        )

    private val weakDevice =
        DeviceCapabilitySnapshot(
            androidApi = 26,
            architectures = setOf("armeabi-v7a"),
            glesVersion = 0x00020000,
            vulkanVersion = 0,
        )

    private fun engine(
        id: String,
        minimumAndroid: Int = 21,
        architectures: Set<String> = emptySet(),
        minimumGles: Int = 0,
        minimumVulkan: Int = 0,
    ) = EngineRequirement(id, id, minimumAndroid, architectures, minimumGles, minimumVulkan)

    @Test
    fun selectionPresetsRequireFreshEvidenceAndKeepDemandingSystemsAdvisory() {
        val report =
            DeviceFit.assess(
                strongDevice,
                mapOf(
                    "gb" to listOf(engine("gb-core")),
                    "gba" to listOf(engine("gba-core")),
                    "lynx" to listOf(engine("lynx-core")),
                    "ps2" to listOf(engine("ps2-core")),
                ),
            )
        val now = 1_000L
        val observed =
            report.copy(
                observedAtMillis = now,
                systems =
                    report.systems.map { fit ->
                        fit.copy(
                            readiness =
                                listOf(
                                    EngineReadinessEvidence(
                                        fit.eligibleEngineIds.single(),
                                        "fixture",
                                        emptyList(),
                                        "v1",
                                        prerequisitesReady = fit.systemId != "lynx",
                                    ),
                                ),
                        )
                    },
            )
        assertEquals(setOf("gb"), DeviceFit.suggestedSystems(observed, SystemSelectionPreset.COMFORTABLE, now))
        assertEquals(
            setOf("gb", "gba"),
            DeviceFit.suggestedSystems(observed, SystemSelectionPreset.COMFORTABLE_AND_VARIABLE, now),
        )
        assertNull(
            DeviceFit.suggestedSystems(
                observed,
                SystemSelectionPreset.COMFORTABLE,
                now + DeviceFitReport.MAX_AGE_MILLIS,
            ),
        )
        assertNull(DeviceFit.suggestedSystems(observed, SystemSelectionPreset.COMFORTABLE, now - 1))
        assertEquals(
            setOf("gb", "gba", "lynx", "ps2"),
            DeviceFit.suggestedSystems(observed, SystemSelectionPreset.ALL, now),
        )
    }

    @Test
    fun onboardingEstimatesDistinguishReadinessIncompatibilityAndStaleEvidence() {
        val report =
            DeviceFit.assess(
                strongDevice,
                mapOf(
                    "gb" to listOf(engine("gb")),
                    "gba" to listOf(engine("gba")),
                    "ps2" to listOf(engine("ps2")),
                    "ps3" to listOf(engine("ps3", minimumAndroid = 99)),
                    "wii" to listOf(engine("wii")),
                ),
            )
        val observed =
            report.copy(
                observedAtMillis = 1000L,
                systems =
                    report.systems.map { fit ->
                        fit.copy(
                            readiness =
                                fit.eligibleEngineIds.map {
                                    EngineReadinessEvidence(it, "fixture", emptyList(), null, fit.systemId != "wii")
                                },
                        )
                    },
            )

        fun estimate(
            id: String,
            now: Long = 1000L,
        ) = DeviceFit.estimate(observed, requireNotNull(observed.fitFor(id)), now)

        assertEquals(DeviceFit.Estimate.COMFORTABLE, estimate("gb"))
        assertEquals(DeviceFit.Estimate.VARIABLE, estimate("gba"))
        assertEquals(DeviceFit.Estimate.DEMANDING, estimate("ps2"))
        assertEquals(DeviceFit.Estimate.INELIGIBLE, estimate("ps3"))
        assertEquals(DeviceFit.Estimate.DEMANDING, estimate("wii"))
        assertEquals(DeviceFit.Estimate.NOT_VERIFIED, estimate("gb", 1000L + DeviceFitReport.MAX_AGE_MILLIS))
    }

    @Test
    fun numericalIndexDistinguishesResourceHeadroomAndDoesNotGuessMissingValues() {
        val smaller = strongDevice.copy(processorCount = 4, totalMemoryBytes = 4L * 1024 * 1024 * 1024)
        val larger = strongDevice.copy(processorCount = 8, totalMemoryBytes = 12L * 1024 * 1024 * 1024)
        assertEquals(33, DeviceFitScoring.overall(smaller)?.value)
        assertEquals(100, DeviceFitScoring.overall(larger)?.value)
        assertNull(DeviceFitScoring.overall(strongDevice))
    }

    @Test
    fun publishedSiliconReferenceDifferentiatesSameRamAndCoreCount() {
        val snapshot = strongDevice.copy(processorCount = 8, totalMemoryBytes = 8L * 1024 * 1024 * 1024)
        val budget = snapshot.copy(socModel = "s5e8835")
        val flagship = snapshot.copy(socModel = "s5e9945")
        val unknown = snapshot.copy(socModel = "unrecognised")
        assertEquals(16, DeviceFitScoring.overall(budget)?.value)
        assertEquals(78, DeviceFitScoring.overall(flagship)?.value)
        assertTrue(DeviceFitScoring.overall(flagship)?.reference != null)
        assertNull(DeviceFitScoring.overall(unknown)?.reference)
        assertNull(DeviceFitScoring.overall(flagship.copy(vulkanVersion = 0))?.reference)
        val fit = DeviceFit.assessSystem("wiiu", listOf(engine("cemu")), flagship)
        val report = DeviceFitReport(flagship, listOf(fit), observedAtMillis = 1000L)
        val strong = DeviceFitScoring.console(report, fit, 1000L)
        assertEquals(100, strong?.value)
        assertEquals(false, DeviceFitScoring.challenging(strong))
        assertEquals(false, DeviceFitScoring.challenging(null))
        assertEquals("Unknown", DeviceFitScoring.label(null))
        assertEquals(
            "4.00×",
            DeviceFitScoring.label(DeviceFitScoring.console(report, fit.copy(systemId = "gb"), 1000L)),
        )
        assertEquals(
            "2.00×",
            DeviceFitScoring.label(DeviceFitScoring.console(report, fit.copy(systemId = "psx"), 1000L)),
        )
        for (system in listOf("3ds", "dreamcast", "gc", "n64", "xbox360")) {
            val console = DeviceFitScoring.console(report, fit.copy(systemId = system), 1000L)
            assertEquals(100, console?.value)
            assertEquals(if (system == "xbox360") "1.00×" else "1.33×", DeviceFitScoring.label(console))
            assertEquals(false, DeviceFitScoring.challenging(console))
        }
        assertEquals(
            "Meets reference target · check individual games",
            DeviceFitScoring.suitability("xbox360", strong),
        )
        assertEquals("Meets reference target", DeviceFitScoring.suitability("gb", strong))
        assertEquals("Insufficient evidence", DeviceFitScoring.suitability("gb", null))
        val smaller = report.copy(snapshot = budget)
        assertEquals(true, DeviceFitScoring.challenging(DeviceFitScoring.console(smaller, fit, 1000L)))
        assertEquals(21, DeviceFitScoring.console(smaller, fit, 1000L)?.value)
    }

    @Test
    fun numericalConsoleScoreIgnoresFirmwareAndRequiresFreshHardwareEvidence() {
        val now = 1000L
        val snapshot = strongDevice.copy(processorCount = 8, totalMemoryBytes = 8L * 1024 * 1024 * 1024)
        val fit = DeviceFit.assessSystem("wiiu", listOf(engine("cemu")), snapshot)
        val report = DeviceFitReport(snapshot, listOf(fit), observedAtMillis = now)
        val absent =
            fit.copy(
                readiness =
                    listOf(
                        EngineReadinessEvidence(
                            "cemu",
                            "fixture",
                            emptyList(),
                            null,
                            runtimeEligible = true,
                            cartridgeSpecific = true,
                        ),
                    ),
            )
        assertEquals(67, DeviceFitScoring.console(report, fit, now)?.value)
        assertEquals(DeviceFitScoring.console(report, fit, now), DeviceFitScoring.console(report, absent, now))
        assertNull(DeviceFitScoring.console(report, fit, now + DeviceFitReport.MAX_AGE_MILLIS))
        val ineligible = fit.copy(level = FitLevel.NOT_RECOMMENDED, eligibleEngineIds = emptyList())
        assertEquals(0, DeviceFitScoring.console(report, ineligible, now)?.value)
    }

    @Test
    fun wiiUCartridgeKeysDoNotInvalidateHardwareSuitability() {
        val now = 1000L
        val fit =
            DeviceFit.assessSystem(
                "wiiu",
                listOf(engine("cemu", architectures = setOf("arm64-v8a"), minimumVulkan = 0x00401000)),
                strongDevice,
            ).copy(
                readiness =
                    listOf(
                        EngineReadinessEvidence(
                            engineId = "cemu",
                            runtime = "Packaged runtime eligible",
                            firmware = listOf("Cartridge-specific keys"),
                            version = "fixture",
                            runtimeEligible = true,
                            cartridgeSpecific = true,
                        ),
                    ),
            )
        val report = DeviceFitReport(strongDevice, listOf(fit), observedAtMillis = now)

        assertEquals(DeviceFit.Estimate.DEMANDING, DeviceFit.estimate(report, fit, now))
        assertEquals(DeviceFit.Readiness.CARTRIDGE_CHECK, DeviceFit.readiness(report, fit, now))
    }

    @Test
    fun softwareReadinessNeverChangesHardwareClassification() {
        val now = 1000L
        val fit = DeviceFit.assessSystem("ps2", listOf(engine("armsx2")), strongDevice)
        val base = EngineReadinessEvidence("armsx2", "fixture", emptyList(), null)
        val variants =
            listOf(
                base.copy(runtimeEligible = false) to DeviceFit.Readiness.RUNTIME_UNAVAILABLE,
                base.copy(runtimeEligible = true, prerequisitesReady = false) to DeviceFit.Readiness.SETUP_REQUIRED,
                base.copy(runtimeEligible = true, prerequisitesReady = true) to DeviceFit.Readiness.READY,
                base to DeviceFit.Readiness.NOT_VERIFIED,
            )
        variants.forEach { (evidence, expected) ->
            val observed = fit.copy(readiness = listOf(evidence))
            val report = DeviceFitReport(strongDevice, listOf(observed), observedAtMillis = now)
            assertEquals(DeviceFit.Estimate.DEMANDING, DeviceFit.estimate(report, observed, now))
            assertEquals(expected, DeviceFit.readiness(report, observed, now))
        }
    }

    @Test
    fun diagnosticSummaryExcludesRawReadinessPathsAndPlayerData() {
        val report = DeviceFit.assess(strongDevice, mapOf("ps2" to listOf(engine("play"))))
        val observed =
            report.copy(
                observedAtMillis = 1000L,
                systems =
                    report.systems.map { fit ->
                        fit.copy(
                            readiness =
                                listOf(
                                    EngineReadinessEvidence(
                                        "play",
                                        "/private/runtime",
                                        listOf("/private/bios"),
                                        "private-version",
                                        true,
                                    ),
                                ),
                        )
                    },
            )
        val summary = DeviceFit.diagnosticSummary(observed)
        assertTrue(summary.contains("ps2"))
        assertTrue(summary.contains("prerequisites ready=true"))
        assertTrue(summary.contains("not gameplay benchmarking"))
        assertFalse(summary.contains("/private/"))
        assertFalse(summary.contains("private-version"))
    }

    @Test
    fun allEnginesEligibleIsRecommended() {
        val fit = DeviceFit.assessSystem("psx", listOf(engine("pcsx"), engine("duck")), strongDevice)
        assertEquals(FitLevel.RECOMMENDED, fit.level)
        assertEquals(listOf("pcsx", "duck"), fit.eligibleEngineIds)
    }

    @Test
    fun someEnginesEligibleIsSupported() {
        val engines =
            listOf(
                engine("play", minimumAndroid = 21),
                engine("armsx2", minimumAndroid = 29, architectures = setOf("arm64-v8a")),
            )
        val fit = DeviceFit.assessSystem("ps2", engines, weakDevice)
        assertEquals(FitLevel.SUPPORTED, fit.level)
        assertEquals(listOf("play"), fit.eligibleEngineIds)
    }

    @Test
    fun noEligibleEngineIsNotRecommendedWithClosestReasons() {
        val engines =
            listOf(
                engine("armsx2", minimumAndroid = 29, architectures = setOf("arm64-v8a")),
                engine("armsx3", minimumAndroid = 33, architectures = setOf("arm64-v8a"), minimumVulkan = 0x00401000),
            )
        val fit = DeviceFit.assessSystem("ps2", engines, weakDevice)
        assertEquals(FitLevel.NOT_RECOMMENDED, fit.level)
        assertEquals(listOf("Requires Android API 29 or newer", "Requires arm64-v8a"), fit.reasons)
    }

    @Test
    fun systemWithoutEngineDataIsUnknownNotRated() {
        val fit = DeviceFit.assessSystem("unknown", emptyList(), strongDevice)
        assertEquals(FitLevel.UNKNOWN, fit.level)
    }

    @Test
    fun manualChoiceAlwaysWinsOverRecommendation() {
        val fit = DeviceFit.assessSystem("ps2", listOf(engine("play"), engine("armsx2")), strongDevice)
        assertEquals("play", DeviceFit.effectiveEngine(null, fit))
        assertEquals("armsx2", DeviceFit.effectiveEngine("armsx2", fit))
        assertEquals("anything", DeviceFit.effectiveEngine("anything", fit))
    }

    @Test
    fun noEligibleEngineAndNoManualChoiceYieldsNoEngine() {
        val fit = DeviceFit.assessSystem("ps3", listOf(engine("armsx3", minimumAndroid = 33)), weakDevice)
        assertNull(DeviceFit.effectiveEngine(null, fit))
    }

    @Test
    fun reportCoversEverySystemSortedById() {
        val report =
            DeviceFit.assess(
                strongDevice,
                mapOf("ps2" to listOf(engine("play")), "gb" to listOf(engine("mgba"))),
            )
        assertEquals(listOf("gb", "ps2"), report.systems.map { it.systemId })
        assertEquals(FitLevel.RECOMMENDED, report.fitFor("gb")?.level)
    }
}
