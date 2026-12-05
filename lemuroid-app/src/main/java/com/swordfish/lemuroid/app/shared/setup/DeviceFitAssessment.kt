package com.swordfish.lemuroid.app.shared.setup

import android.content.Context
import android.content.SharedPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

/**
 * Android adapter for B2-02 DeviceFit: builds the capability snapshot and the
 * per-system engine requirements from the existing NativeEngineRegistry hardware
 * probe and engine declarations — no new device probing and no benchmarking.
 */
object DeviceFitAssessment {
    fun report(context: Context): DeviceFitReport {
        val hardware = NativeEngineRegistry.hardware(context)
        val snapshot =
            DeviceCapabilitySnapshot(
                androidApi = hardware.android,
                architectures = hardware.architectures,
                glesVersion = hardware.gles,
                vulkanVersion = hardware.vulkan,
            )
        val enginesBySystem = GameSystem.all().associate { it.id.dbname to NativeEngineRegistry.engines(it) }
        val requirements =
            enginesBySystem.mapValues { (_, engines) ->
                engines.map { engine ->
                        EngineRequirement(
                            engineId = engine.id,
                            engineName = engine.name,
                            minimumAndroid = engine.minimumAndroid,
                            architectures = engine.architectures,
                            minimumGles = engine.minimumGles,
                            minimumVulkan = engine.minimumVulkan,
                        )
                    }
            }
        val directory = DirectoriesManager(context).getSystemDirectory()
        val fit = DeviceFit.assess(snapshot, requirements)
        return fit.copy(
            systems =
                fit.systems.map { system ->
                    system.copy(
                        readiness = enginesBySystem[system.systemId].orEmpty().map { readiness(context, directory, it) },
                    )
                },
            observedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun readiness(
        context: Context,
        directory: File,
        engine: NativeEngineRegistry.Engine,
    ): EngineReadinessEvidence {
        val availability = runCatching { NativeEngineRegistry.eligibility(context, engine) }.getOrNull()
        val runtime =
            when {
                availability == null -> "Runtime readiness not verified"
                !availability.eligible -> availability.reason ?: "Runtime unavailable"
                engine.manifest == null -> "Hardware eligible; provisioned core not verified"
                else -> "Packaged runtime eligible; gameplay not verified"
            }
        val firmware =
            if (engine.config != null) {
                val config = engine.config
                fun status(name: String): String =
                    if (File(directory, name).let { it.isFile && it.length() > 0L }) "present" else "not found"
                config.requiredBIOSFiles.map { "$it: ${status(it)} (required)" } +
                    config.regionalBIOSFiles.values.distinct().map { "$it: ${status(it)} (region dependent)" }
            } else {
                engine.firmware.map { "$it: readiness must be checked by the engine" }
            }
        return EngineReadinessEvidence(
            engineId = engine.id,
            runtime = runtime,
            firmware = firmware,
            version = NativeEngineRegistry.version(context, engine),
        )
    }
}

/**
 * Durable manual engine choices for DeviceFit, in the app's SharedPreferences
 * pattern. A stored choice is the player's own and always wins over a DeviceFit
 * recommendation (see [DeviceFit.effectiveEngine]); clearing it returns the system
 * to the recommendation. DeviceFit itself never writes a choice.
 */
class DeviceFitChoiceStore(
    private val preferences: SharedPreferences,
) {
    fun manualChoice(systemId: String): String? = preferences.getString(key(systemId), null)

    fun saveManualChoice(
        systemId: String,
        engineId: String,
    ) {
        preferences.edit().putString(key(systemId), engineId).apply()
    }

    fun clearManualChoice(systemId: String) {
        preferences.edit().remove(key(systemId)).apply()
    }

    private fun key(systemId: String) = "devicefit_choice_$systemId"

    companion object {
        fun open(context: Context): DeviceFitChoiceStore =
            DeviceFitChoiceStore(context.getSharedPreferences("cartdeck_device_fit", Context.MODE_PRIVATE))
    }
}
