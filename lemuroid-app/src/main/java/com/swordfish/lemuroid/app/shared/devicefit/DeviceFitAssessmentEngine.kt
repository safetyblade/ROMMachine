package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID

/**
 * DF-02 per-system suitability. The demand tier describes the *system's* known
 * emulation load (product data about the console generation), never the device:
 * no device name or theoretical specification produces a rating. Without measured
 * on-device evidence the classification stays conservative, and an authorised
 * adult is never blocked by the result.
 */
enum class DemandTier {
    LIGHT,
    STANDARD,
    HEAVY,
    EXTREME,
}

object SystemDemand {
    fun tier(system: SystemID): DemandTier =
        when (system) {
            SystemID.GB, SystemID.GBC, SystemID.GG, SystemID.NES, SystemID.SMS,
            SystemID.ATARI2600, SystemID.ATARI7800, SystemID.LYNX, SystemID.NGP,
            SystemID.WS, SystemID.WSC, SystemID.PC_ENGINE,
            -> DemandTier.LIGHT
            SystemID.SNES, SystemID.GENESIS, SystemID.SEGACD, SystemID.GBA,
            SystemID.PSX, SystemID.FBNEO, SystemID.MAME2003PLUS, SystemID.DOS,
            -> DemandTier.STANDARD
            SystemID.N64, SystemID.NDS, SystemID.PSP, SystemID.DREAMCAST,
            SystemID.NINTENDO_3DS,
            -> DemandTier.HEAVY
            SystemID.GAMECUBE, SystemID.NGC, SystemID.PLAYSTATION_2, SystemID.XBOX, SystemID.WII,
            SystemID.XBOX360, SystemID.WII_U, SystemID.PLAYSTATION_3,
            -> DemandTier.EXTREME
        }
}

/** Firmware/BIOS readiness for one system; missing files are a readiness gate, not a rating. */
data class FirmwareReadiness(
    val system: SystemID,
    val requiredFiles: List<String>,
    val presentFiles: List<String>,
) {
    val missingFiles: List<String> get() = requiredFiles - presentFiles.toSet()
    val isReady: Boolean get() = missingFiles.isEmpty()
}

object DeviceFitAssessmentEngine {
    /**
     * @param measuredSystems systems with verified on-device performance evidence.
     * @param firmware readiness per system; a missing entry means no firmware requirement is known.
     */
    fun assess(
        system: SystemID,
        engines: List<EngineRequirement>,
        hardware: HardwareEvidence,
        context: AssessmentContext,
        observedAtMillis: Long,
        measuredSystems: Set<SystemID> = emptySet(),
        firmware: FirmwareReadiness? = null,
    ): SystemAssessment {
        if (hardware.isUnknown || engines.isEmpty()) {
            return SystemAssessment(
                system = system,
                context = context,
                observedAtMillis = observedAtMillis,
                evidence = EvidenceKind.UNKNOWN,
                suitability = Suitability.NOT_VERIFIED,
                readiness = RuntimeReadiness.UNKNOWN,
                reasons =
                    listOf(
                        if (hardware.isUnknown) {
                            "Hardware could not be detected on this device"
                        } else {
                            "No engine data for this system"
                        },
                    ),
                engineIds = engines.map { it.engineId },
            )
        }
        val eligible = engines.filter { HardwareEligibility.isEligible(it, hardware) }
        val measured = system in measuredSystems
        val evidence = if (measured) EvidenceKind.MEASURED else EvidenceKind.ESTIMATED
        if (eligible.isEmpty()) {
            val closest = engines.minByOrNull { HardwareEligibility.unmetRequirements(it, hardware).size }
            val reasons = closest?.let { HardwareEligibility.unmetRequirements(it, hardware) }.orEmpty()
            val architectureOnly =
                reasons.isNotEmpty() &&
                    engines.all { engine ->
                        HardwareEligibility
                            .unmetRequirements(
                                engine,
                                hardware,
                            ).all { it.startsWith("Requires ") && it.contains("-v") }
                    }
            return SystemAssessment(
                system = system,
                context = context,
                observedAtMillis = observedAtMillis,
                evidence = evidence,
                suitability = Suitability.NOT_VERIFIED,
                readiness = if (architectureOnly) RuntimeReadiness.INCOMPATIBLE else RuntimeReadiness.UNAVAILABLE,
                reasons = reasons.ifEmpty { listOf("No engine route is available on this device") },
                engineIds = engines.map { it.engineId },
            )
        }
        val tier = SystemDemand.tier(system)
        val suitability =
            if (eligible.size == engines.size) {
                when (tier) {
                    DemandTier.LIGHT -> Suitability.COMFORTABLE
                    DemandTier.STANDARD -> if (measured) Suitability.COMFORTABLE else Suitability.VARIABLE
                    DemandTier.HEAVY -> if (measured) Suitability.VARIABLE else Suitability.DEMANDING
                    DemandTier.EXTREME -> if (measured) Suitability.VARIABLE else Suitability.DEMANDING
                }
            } else {
                when (tier) {
                    DemandTier.LIGHT, DemandTier.STANDARD -> Suitability.VARIABLE
                    DemandTier.HEAVY, DemandTier.EXTREME -> Suitability.DEMANDING
                }
            }
        val reasons = mutableListOf<String>()
        reasons +=
            when (suitability) {
                Suitability.COMFORTABLE -> "Every engine route is eligible on the detected hardware"
                Suitability.VARIABLE -> "Performance varies by game and settings on this class of system"
                Suitability.DEMANDING -> "This class of system is demanding; expect game-by-game results"
                Suitability.NOT_VERIFIED -> "Not verified on this device"
            }
        if (eligible.size < engines.size) {
            val unavailable = engines - eligible.toSet()
            reasons += "Unavailable engine routes: ${unavailable.joinToString { it.engineName }}"
        }
        if (!measured) {
            reasons += "Estimated from detected prerequisites; no on-device measurement yet"
        }
        var readiness = RuntimeReadiness.AVAILABLE
        if (firmware != null && !firmware.isReady) {
            readiness = RuntimeReadiness.UNAVAILABLE
            reasons += "Missing firmware/BIOS: ${firmware.missingFiles.joinToString()}"
        }
        return SystemAssessment(
            system = system,
            context = context,
            observedAtMillis = observedAtMillis,
            evidence = evidence,
            suitability = suitability,
            readiness = readiness,
            reasons = reasons,
            engineIds = eligible.map { it.engineId },
            renderer =
                when {
                    (hardware.vulkanVersion.value ?: 0) >= 0x00401000 -> "Vulkan"
                    (hardware.glesVersion.value ?: 0) > 0 -> "OpenGL ES"
                    else -> null
                },
        )
    }

    fun assessAll(
        enginesBySystem: Map<SystemID, List<EngineRequirement>>,
        hardware: HardwareEvidence,
        context: AssessmentContext,
        observedAtMillis: Long,
        measuredSystems: Set<SystemID> = emptySet(),
        firmwareBySystem: Map<SystemID, FirmwareReadiness> = emptyMap(),
    ): List<SystemAssessment> =
        SystemID.entries.map { system ->
            assess(
                system = system,
                engines = enginesBySystem[system].orEmpty(),
                hardware = hardware,
                context = context,
                observedAtMillis = observedAtMillis,
                measuredSystems = measuredSystems,
                firmware = firmwareBySystem[system],
            )
        }

    /** Rerunning DeviceFit produces a new assessment only; it never touches preferences. */
    fun changedAdvice(
        previous: List<SystemAssessment>,
        current: List<SystemAssessment>,
    ): List<SystemID> {
        val before = previous.associateBy { it.system }
        return current
            .filter { now ->
                val old = before[now.system] ?: return@filter true
                old.currentSuitability(old.context) != now.currentSuitability(now.context) ||
                    old.readiness != now.readiness
            }.map { it.system }
    }
}
