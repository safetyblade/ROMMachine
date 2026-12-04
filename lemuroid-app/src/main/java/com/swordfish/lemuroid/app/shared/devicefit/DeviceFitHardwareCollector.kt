package com.swordfish.lemuroid.app.shared.devicefit

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID

/**
 * DF-01 Android adapter. Collects hardware evidence locally from the existing
 * NativeEngineRegistry hardware probe plus ActivityManager / StatFs. Nothing
 * leaves the device, no benchmark runs, and no rating is derived from a device
 * or model name (Build.MODEL is deliberately never read).
 */
object DeviceFitHardwareCollector {
    fun collect(
        context: Context,
        collectedAtMillis: Long = System.currentTimeMillis(),
    ): HardwareEvidence {
        val hardware = runCatching { NativeEngineRegistry.hardware(context) }.getOrNull()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memory =
            activityManager?.let { manager ->
                runCatching {
                    ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }.totalMem
                }.getOrNull()
            }
        val storage =
            runCatching {
                val stat = StatFs(Environment.getDataDirectory().path)
                stat.availableBytes
            }.getOrNull()
        val backends =
            buildSet {
                if (hardware != null && hardware.vulkan >= 0x00401000) add(RenderingBackend.VULKAN)
                if (hardware != null && hardware.gles > 0) add(RenderingBackend.OPENGL_ES)
                if (isEmpty()) add(RenderingBackend.UNKNOWN)
            }
        return HardwareEvidence(
            androidApi = hardware?.let { EvidenceValue.detected(it.android) } ?: EvidenceValue.unknown(),
            architectures = hardware?.let { EvidenceValue.detected(it.architectures) } ?: EvidenceValue.unknown(),
            glesVersion = hardware?.let { EvidenceValue.detected(it.gles) } ?: EvidenceValue.unknown(),
            vulkanVersion = hardware?.let { EvidenceValue.detected(it.vulkan) } ?: EvidenceValue.unknown(),
            totalRamBytes = memory?.let { EvidenceValue.detected(it) } ?: EvidenceValue.unknown(),
            availableStorageBytes = storage?.let { EvidenceValue.detected(it) } ?: EvidenceValue.unknown(),
            renderingBackends = backends,
            collectedAtMillis = collectedAtMillis,
        )
    }

    /** Engine requirements for every system, taken from the registry's own declarations. */
    fun engineRequirements(): Map<SystemID, List<EngineRequirement>> =
        GameSystem.all().associate { system ->
            system.id to
                NativeEngineRegistry.engines(system).map { engine ->
                    EngineRequirement(
                        engineId = engine.id,
                        engineName = engine.name,
                        system = engine.system,
                        minimumAndroid = engine.minimumAndroid,
                        architectures = engine.architectures,
                        minimumGles = engine.minimumGles,
                        minimumVulkan = engine.minimumVulkan,
                        firmwareFiles = engine.firmware,
                    )
                }
        }

    /** Full DF-01 + DF-02 pass. Rerunning this never writes any preference. */
    fun assess(
        context: Context,
        engineVersion: String,
        settingsVersion: String,
        measuredSystems: Set<SystemID> = emptySet(),
        firmwareBySystem: Map<SystemID, FirmwareReadiness> = emptyMap(),
    ): List<SystemAssessment> {
        val hardware = collect(context)
        return DeviceFitAssessmentEngine.assessAll(
            enginesBySystem = engineRequirements(),
            hardware = hardware,
            context = hardware.context(engineVersion, settingsVersion),
            observedAtMillis = hardware.collectedAtMillis,
            measuredSystems = measuredSystems,
            firmwareBySystem = firmwareBySystem,
        )
    }
}
