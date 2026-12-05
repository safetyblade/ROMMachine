package com.swordfish.lemuroid.app.shared.setup

import android.content.Context
import android.content.SharedPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem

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
        val requirements =
            GameSystem.all().associate { system ->
                system.id.dbname to
                    NativeEngineRegistry.engines(system).map { engine ->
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
        return DeviceFit.assess(snapshot, requirements)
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
