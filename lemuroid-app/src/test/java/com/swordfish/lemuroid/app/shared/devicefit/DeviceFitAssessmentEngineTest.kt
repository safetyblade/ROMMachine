package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceFitAssessmentEngineTest {
    private val strongHardware =
        HardwareEvidence(
            androidApi = EvidenceValue.detected(33),
            architectures = EvidenceValue.detected(setOf("arm64-v8a")),
            glesVersion = EvidenceValue.detected(0x00030002),
            vulkanVersion = EvidenceValue.detected(0x00401000),
            totalRamBytes = EvidenceValue.detected(8L * 1024 * 1024 * 1024),
            availableStorageBytes = EvidenceValue.detected(32L * 1024 * 1024 * 1024),
            renderingBackends = setOf(RenderingBackend.VULKAN, RenderingBackend.OPENGL_ES),
            collectedAtMillis = 500L,
        )
    private val context = strongHardware.context("engine-v1", "settings-v1")

    private fun engine(
        system: SystemID,
        minApi: Int = 21,
        abis: Set<String> = emptySet(),
        minGles: Int = 0,
        minVulkan: Int = 0,
    ) = EngineRequirement("e-${system.dbname}", "Engine ${system.dbname}", system, minApi, abis, minGles, minVulkan)

    @Test
    fun lightSystemAllEligibleIsComfortable() {
        val result =
            DeviceFitAssessmentEngine.assess(SystemID.GB, listOf(engine(SystemID.GB)), strongHardware, context, 500L)
        assertEquals(Suitability.COMFORTABLE, result.suitability)
        assertEquals(RuntimeReadiness.AVAILABLE, result.readiness)
        assertEquals(EvidenceKind.ESTIMATED, result.evidence)
        assertTrue(result.reasons.isNotEmpty())
    }

    @Test
    fun extremeSystemWithoutMeasurementIsDemandingNotBlocked() {
        val result =
            DeviceFitAssessmentEngine.assess(
                SystemID.PLAYSTATION_3,
                listOf(engine(SystemID.PLAYSTATION_3, minApi = 33, abis = setOf("arm64-v8a"))),
                strongHardware,
                context,
                500L,
            )
        assertEquals(Suitability.DEMANDING, result.suitability)
        assertFalse(result.blocksAuthorisedLaunch())
    }

    @Test
    fun measuredEvidenceUpgradesExtremeSystem() {
        val result =
            DeviceFitAssessmentEngine.assess(
                SystemID.PLAYSTATION_3,
                listOf(engine(SystemID.PLAYSTATION_3, minApi = 33, abis = setOf("arm64-v8a"))),
                strongHardware,
                context,
                500L,
                measuredSystems = setOf(SystemID.PLAYSTATION_3),
            )
        assertEquals(Suitability.VARIABLE, result.suitability)
        assertEquals(EvidenceKind.MEASURED, result.evidence)
    }

    @Test
    fun unknownHardwareIsNotVerified() {
        val unknown = HardwareEvidence.unknown(500L)
        val result =
            DeviceFitAssessmentEngine.assess(
                SystemID.GB,
                listOf(engine(SystemID.GB)),
                unknown,
                unknown.context("e", "s"),
                500L,
            )
        assertEquals(Suitability.NOT_VERIFIED, result.suitability)
        assertEquals(RuntimeReadiness.UNKNOWN, result.readiness)
        assertEquals(EvidenceKind.UNKNOWN, result.evidence)
    }

    @Test
    fun noEligibleEngineIsUnavailableWithReasons() {
        val weak =
            strongHardware.copy(
                androidApi = EvidenceValue.detected(26),
                architectures = EvidenceValue.detected(setOf("armeabi-v7a")),
            )
        val result =
            DeviceFitAssessmentEngine.assess(
                SystemID.PLAYSTATION_3,
                listOf(engine(SystemID.PLAYSTATION_3, minApi = 33, abis = setOf("arm64-v8a"))),
                weak,
                weak.context("e", "s"),
                500L,
            )
        assertEquals(Suitability.NOT_VERIFIED, result.suitability)
        assertTrue(
            result.readiness == RuntimeReadiness.UNAVAILABLE || result.readiness == RuntimeReadiness.INCOMPATIBLE,
        )
        assertTrue(result.reasons.any { it.contains("Android API 33") })
    }

    @Test
    fun missingBiosIsReadinessNotSuitability() {
        val firmware = FirmwareReadiness(SystemID.PSX, listOf("scph1001.bin"), emptyList())
        val result =
            DeviceFitAssessmentEngine.assess(
                SystemID.PSX,
                listOf(engine(SystemID.PSX)),
                strongHardware,
                context,
                500L,
                firmware = firmware,
            )
        assertEquals(RuntimeReadiness.UNAVAILABLE, result.readiness)
        assertTrue(result.reasons.any { it.contains("scph1001.bin") })
        // Foundation semantics: an unavailable runtime cannot present a live classification.
        assertEquals(Suitability.NOT_VERIFIED, result.currentSuitability(context))
    }

    @Test
    fun staleAfterContextChangeIsIdentified() {
        val result =
            DeviceFitAssessmentEngine.assess(SystemID.GB, listOf(engine(SystemID.GB)), strongHardware, context, 500L)
        assertFalse(result.isStale(context))
        val updated = context.copy(engineVersion = "engine-v2")
        assertTrue(result.isStale(updated))
        assertEquals(Suitability.NOT_VERIFIED, result.currentSuitability(updated))
    }

    @Test
    fun changedAdviceDetectsSuitabilityChangeOnly() {
        val before =
            DeviceFitAssessmentEngine.assess(SystemID.GB, listOf(engine(SystemID.GB)), strongHardware, context, 500L)
        val same = listOf(before)
        assertTrue(DeviceFitAssessmentEngine.changedAdvice(same, same).isEmpty())
        val demanding =
            before.copy(suitability = Suitability.DEMANDING)
        assertEquals(listOf(SystemID.GB), DeviceFitAssessmentEngine.changedAdvice(same, listOf(demanding)))
    }

    @Test
    fun fingerprintChangesWithGraphicsEvidence() {
        val other = strongHardware.copy(vulkanVersion = EvidenceValue.detected(0))
        assertTrue(strongHardware.fingerprint() != other.fingerprint())
    }
}
