package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID

/**
 * DF-01 pure evidence model. Values are collected locally by the Android adapter
 * ([DeviceFitHardwareCollector]); this file only describes and fingerprints them.
 * No field is a unique hardware identifier, serial, account ID or file path, and no
 * performance rating is ever derived from a device or model name.
 */
enum class RenderingBackend {
    VULKAN,
    OPENGL_ES,
    UNKNOWN,
}

/** A single detected value plus how it is known. A null value is always [EvidenceKind.UNKNOWN]. */
data class EvidenceValue<T>(
    val value: T?,
    val kind: EvidenceKind,
) {
    companion object {
        fun <T> detected(value: T): EvidenceValue<T> = EvidenceValue(value, EvidenceKind.DETECTED)

        fun <T> unknown(): EvidenceValue<T> = EvidenceValue(null, EvidenceKind.UNKNOWN)
    }
}

data class HardwareEvidence(
    val androidApi: EvidenceValue<Int>,
    val architectures: EvidenceValue<Set<String>>,
    val glesVersion: EvidenceValue<Int>,
    val vulkanVersion: EvidenceValue<Int>,
    val totalRamBytes: EvidenceValue<Long>,
    val availableStorageBytes: EvidenceValue<Long>,
    val renderingBackends: Set<RenderingBackend>,
    val collectedAtMillis: Long,
) {
    /** True when nothing usable was detected; callers must not classify any system. */
    val isUnknown: Boolean
        get() =
            androidApi.value == null &&
                architectures.value.isNullOrEmpty() &&
                glesVersion.value == null &&
                vulkanVersion.value == null

    /**
     * Stable local fingerprint of the detected evidence. Any relevant change
     * (API level, ABI set, graphics versions, memory class) produces a new
     * fingerprint, which is how stale assessments are identified.
     */
    fun fingerprint(): String =
        listOf(
            "api=${androidApi.value ?: -1}",
            "abi=${architectures.value.orEmpty().sorted().joinToString(",")}",
            "gles=${glesVersion.value ?: 0}",
            "vulkan=${vulkanVersion.value ?: 0}",
            "ramMb=${(totalRamBytes.value ?: 0L) / (1024L * 1024L)}",
            "backends=${renderingBackends.map { it.name }.sorted().joinToString(",")}",
        ).joinToString(";")

    fun context(
        engineVersion: String,
        settingsVersion: String,
    ): AssessmentContext =
        AssessmentContext(
            deviceEvidenceVersion = fingerprint(),
            engineVersion = engineVersion,
            settingsVersion = settingsVersion,
        )

    companion object {
        fun unknown(collectedAtMillis: Long): HardwareEvidence =
            HardwareEvidence(
                androidApi = EvidenceValue.unknown(),
                architectures = EvidenceValue.unknown(),
                glesVersion = EvidenceValue.unknown(),
                vulkanVersion = EvidenceValue.unknown(),
                totalRamBytes = EvidenceValue.unknown(),
                availableStorageBytes = EvidenceValue.unknown(),
                renderingBackends = setOf(RenderingBackend.UNKNOWN),
                collectedAtMillis = collectedAtMillis,
            )
    }
}

/** One engine's declared prerequisites, mirroring NativeEngineRegistry.Engine minimums. */
data class EngineRequirement(
    val engineId: String,
    val engineName: String,
    val system: SystemID,
    val minimumAndroid: Int,
    val architectures: Set<String>,
    val minimumGles: Int,
    val minimumVulkan: Int,
    val firmwareFiles: List<String> = emptyList(),
)

/** Mirrors NativeEngineRegistry.hardwareEligibility rule order and reason wording. */
object HardwareEligibility {
    fun unmetRequirements(
        engine: EngineRequirement,
        hardware: HardwareEvidence,
    ): List<String> {
        val unmet = mutableListOf<String>()
        val api = hardware.androidApi.value
        val abis = hardware.architectures.value.orEmpty()
        val gles = hardware.glesVersion.value ?: 0
        val vulkan = hardware.vulkanVersion.value ?: 0
        if (api == null) {
            unmet += "Android version could not be detected"
        } else if (api < engine.minimumAndroid) {
            unmet += "Requires Android API ${engine.minimumAndroid} or newer"
        }
        if (engine.architectures.isNotEmpty() && engine.architectures.intersect(abis).isEmpty()) {
            unmet += "Requires ${engine.architectures.joinToString()}"
        }
        if (gles < engine.minimumGles) {
            unmet += "Requires OpenGL ES ${engine.minimumGles ushr 16}.${engine.minimumGles and 0xffff}"
        }
        if (vulkan < engine.minimumVulkan) {
            unmet += "Requires Vulkan 1.1"
        }
        return unmet
    }

    fun isEligible(
        engine: EngineRequirement,
        hardware: HardwareEvidence,
    ): Boolean = unmetRequirements(engine, hardware).isEmpty()
}
