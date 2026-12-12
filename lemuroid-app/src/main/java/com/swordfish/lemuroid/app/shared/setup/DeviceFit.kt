package com.swordfish.lemuroid.app.shared.setup

/**
 * B2-02 DeviceFit: a capability-fit model over the device and the engines the app
 * already ships. The requirements below mirror NativeEngineRegistry's per-engine
 * minimums and its hardwareEligibility rules exactly; DeviceFit adds no benchmarking
 * (DF deep benchmarking is deferred) and changes nothing on the device.
 *
 * Output is a recommendation surface only: a manual engine choice always wins over
 * a recommendation, and nothing here applies a graphics or engine change.
 */
data class DeviceCapabilitySnapshot(
    val androidApi: Int,
    val architectures: Set<String>,
    val glesVersion: Int,
    val vulkanVersion: Int,
    val processorCount: Int? = null,
    val totalMemoryBytes: Long? = null,
    val availableMemoryBytes: Long? = null,
    val availableStorageBytes: Long? = null,
    val connectedGamepads: Int? = null,
    val socModel: String? = null,
)

/** One engine's minimum requirements, as declared by the engine registry. */
data class EngineRequirement(
    val engineId: String,
    val engineName: String,
    val minimumAndroid: Int,
    val architectures: Set<String>,
    val minimumGles: Int,
    val minimumVulkan: Int,
)

enum class FitLevel {
    /** Every known engine route for the system is eligible on this device. */
    RECOMMENDED,

    /** At least one engine route is eligible; others are not. */
    SUPPORTED,

    /** No engine route is eligible on this device. */
    NOT_RECOMMENDED,

    /** No requirement data exists for the system, so no claim is made. */
    UNKNOWN,
}

data class SystemFit(
    val systemId: String,
    val level: FitLevel,
    val eligibleEngineIds: List<String>,
    val totalEngines: Int,
    val reasons: List<String>,
    val readiness: List<EngineReadinessEvidence> = emptyList(),
)

/** Readiness is separate from hardware fit and never proves gameplay performance. */
data class EngineReadinessEvidence(
    val engineId: String,
    val runtime: String,
    val firmware: List<String>,
    val version: String?,
    val prerequisitesReady: Boolean? = null,
    val presentationAdvice: String? = null,
    val controlsAdvice: String? = null,
    val runtimeEligible: Boolean? = null,
    val cartridgeSpecific: Boolean = false,
)

data class DeviceFitReport(
    val snapshot: DeviceCapabilitySnapshot,
    val systems: List<SystemFit>,
    val observedAtMillis: Long? = null,
    val assessmentRevision: String? = null,
    val gameplay: List<DeviceFitGameplayEvidence> = emptyList(),
) {
    fun fitFor(systemId: String): SystemFit? = systems.firstOrNull { it.systemId == systemId }

    fun isFresh(nowMillis: Long): Boolean =
        observedAtMillis?.let { nowMillis >= it && nowMillis - it < MAX_AGE_MILLIS } == true

    companion object {
        const val MAX_AGE_MILLIS = 5 * 60 * 1000L
    }
}

/** Only a matching local journal proves device/engine attribution; restored history is not proof. */
data class DeviceFitGameplayEvidence(
    val systemId: String,
    val engine: String?,
    val localSessions: Int,
    val currentBuildSessions: Int,
    val historySessions: Int,
)

enum class SystemSelectionPreset { ALL, COMFORTABLE, COMFORTABLE_AND_VARIABLE }

object DeviceFit {
    /** Share only capability and readiness evidence, never paths, device IDs or player data. */
    fun diagnosticSummary(report: DeviceFitReport): String =
        buildString {
            appendLine("CARTDECK DeviceFit — hardware eligibility, not gameplay benchmarking")
            appendLine("Android API: ${report.snapshot.androidApi}")
            appendLine("Architectures: ${report.snapshot.architectures.sorted().joinToString()}")
            appendLine("OpenGL ES: ${report.snapshot.glesVersion}; Vulkan: ${report.snapshot.vulkanVersion}")
            appendLine("Processor count: ${report.snapshot.processorCount ?: "unknown"}")
            appendLine("Total RAM bytes: ${report.snapshot.totalMemoryBytes ?: "unknown"}")
            appendLine("Connected gamepads: ${report.snapshot.connectedGamepads ?: "unknown"}")
            appendLine("Graphics driver and live renderer require runtime verification.")
            appendLine("Assessment timestamp: ${report.observedAtMillis ?: "unavailable"}")
            report.systems.sortedBy { it.systemId }.forEach { fit ->
                appendLine("${fit.systemId}: ${fit.level}; eligible: ${fit.eligibleEngineIds.joinToString()}")
                fit.readiness.forEach { evidence ->
                    appendLine("  ${evidence.engineId}: prerequisites ready=${evidence.prerequisitesReady}")
                    appendLine("    runtime eligible=${evidence.runtimeEligible}")
                    appendLine("    cartridge check=${evidence.cartridgeSpecific}")
                }
            }
        }.trimEnd()

    enum class Estimate { COMFORTABLE, VARIABLE, DEMANDING, INELIGIBLE, NOT_VERIFIED }

    enum class Readiness { READY, CARTRIDGE_CHECK, SETUP_REQUIRED, RUNTIME_UNAVAILABLE, NOT_VERIFIED, INELIGIBLE }

    private val light =
        setOf("gb", "gbc", "gg", "nes", "sms", "atari2600", "atari7800", "lynx", "ngp", "ws", "wsc", "pce")
    private val standard = setOf("snes", "md", "scd", "gba", "psx", "fbneo", "mame2003plus", "dos")

    /** Hardware suitability is independent of software installation and cartridge prerequisites. */
    fun readiness(
        report: DeviceFitReport,
        fit: SystemFit,
        nowMillis: Long,
    ): Readiness {
        if (!report.isFresh(nowMillis)) return Readiness.NOT_VERIFIED
        if (fit.level == FitLevel.NOT_RECOMMENDED) return Readiness.INELIGIBLE
        val evidence = fit.readiness.filter { it.engineId in fit.eligibleEngineIds }
        if (evidence.any { it.runtimeEligible != false && it.prerequisitesReady == true }) return Readiness.READY
        if (evidence.any { it.runtimeEligible == true && it.cartridgeSpecific }) return Readiness.CARTRIDGE_CHECK
        if (evidence.any { it.runtimeEligible == true && it.prerequisitesReady == false }) {
            return Readiness.SETUP_REQUIRED
        }
        if (evidence.isNotEmpty() && evidence.all { it.runtimeEligible == false }) return Readiness.RUNTIME_UNAVAILABLE
        return Readiness.NOT_VERIFIED
    }

    fun estimate(
        report: DeviceFitReport,
        fit: SystemFit,
        nowMillis: Long,
    ): Estimate {
        if (!report.isFresh(nowMillis)) return Estimate.NOT_VERIFIED
        if (fit.level == FitLevel.NOT_RECOMMENDED) return Estimate.INELIGIBLE
        if (fit.eligibleEngineIds.isEmpty()) return Estimate.NOT_VERIFIED
        return when (fit.systemId) {
            in light -> Estimate.COMFORTABLE
            in standard -> Estimate.VARIABLE
            else -> Estimate.DEMANDING
        }
    }

    /** Conservative estimated demand tiers; no device benchmark or measured performance is claimed. */
    fun suggestedSystems(
        report: DeviceFitReport,
        preset: SystemSelectionPreset,
        nowMillis: Long,
    ): Set<String>? {
        if (preset == SystemSelectionPreset.ALL) return report.systems.map { it.systemId }.toSet()
        if (!report.isFresh(nowMillis)) return null
        return report.systems
            .filter { fit ->
                val ready = fit.readiness.any { it.engineId in fit.eligibleEngineIds && it.prerequisitesReady == true }
                val suitable =
                    fit.systemId in light ||
                        (preset == SystemSelectionPreset.COMFORTABLE_AND_VARIABLE && fit.systemId in standard)
                ready && suitable
            }.map { it.systemId }.toSet()
    }

    /**
     * Assesses one system from its engines' requirements. Eligibility uses the same
     * rule order and reason wording as NativeEngineRegistry.hardwareEligibility.
     */
    fun assessSystem(
        systemId: String,
        engines: List<EngineRequirement>,
        snapshot: DeviceCapabilitySnapshot,
    ): SystemFit {
        if (engines.isEmpty()) {
            return SystemFit(systemId, FitLevel.UNKNOWN, emptyList(), 0, listOf("No engine data for this system"))
        }
        val eligible = engines.filter { unmetRequirements(it, snapshot).isEmpty() }
        val level =
            when {
                eligible.size == engines.size -> FitLevel.RECOMMENDED
                eligible.isNotEmpty() -> FitLevel.SUPPORTED
                else -> FitLevel.NOT_RECOMMENDED
            }
        val reasons =
            if (level == FitLevel.NOT_RECOMMENDED) {
                // Explain with the closest engine: the one with the fewest unmet requirements.
                engines
                    .minByOrNull { unmetRequirements(it, snapshot).size }
                    ?.let { unmetRequirements(it, snapshot) }
                    .orEmpty()
            } else {
                emptyList()
            }
        return SystemFit(
            systemId = systemId,
            level = level,
            eligibleEngineIds = eligible.map { it.engineId },
            totalEngines = engines.size,
            reasons = reasons,
        )
    }

    fun assess(
        snapshot: DeviceCapabilitySnapshot,
        requirementsBySystem: Map<String, List<EngineRequirement>>,
    ): DeviceFitReport =
        DeviceFitReport(
            snapshot = snapshot,
            systems =
                requirementsBySystem.entries
                    .sortedBy { it.key }
                    .map { (systemId, engines) -> assessSystem(systemId, engines, snapshot) },
        )

    /** The unmet requirements of one engine on this device, in registry rule order. */
    fun unmetRequirements(
        engine: EngineRequirement,
        snapshot: DeviceCapabilitySnapshot,
    ): List<String> {
        val unmet = mutableListOf<String>()
        if (snapshot.androidApi < engine.minimumAndroid) {
            unmet += "Requires Android API ${engine.minimumAndroid} or newer"
        }
        if (engine.architectures.isNotEmpty() && engine.architectures.intersect(snapshot.architectures).isEmpty()) {
            unmet += "Requires ${engine.architectures.joinToString()}"
        }
        if (snapshot.glesVersion < engine.minimumGles) {
            unmet += "Requires OpenGL ES ${engine.minimumGles ushr 16}.${engine.minimumGles and 0xffff}"
        }
        if (snapshot.vulkanVersion < engine.minimumVulkan) {
            unmet += "Requires Vulkan 1.1"
        }
        return unmet
    }

    /**
     * Effective engine choice for a system: the player's manual choice when one
     * exists, otherwise the first eligible recommended engine, otherwise null.
     * A manual choice is never overridden by a recommendation.
     */
    fun effectiveEngine(
        manualChoice: String?,
        fit: SystemFit,
    ): String? = manualChoice ?: fit.eligibleEngineIds.firstOrNull()
}
