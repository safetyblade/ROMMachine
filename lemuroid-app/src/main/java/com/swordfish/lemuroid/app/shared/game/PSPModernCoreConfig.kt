package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig

/** v1.20.4 option names verified against the pinned libretro_core_options.h. */
object PSPModernCoreConfig {
    fun configure(
        config: SystemCoreConfig,
        disableFastMemory: Boolean = false,
    ): SystemCoreConfig {
        if (config.coreID != CoreID.PPSSPP_MODERN) return config
        val defaults =
            listOf(
                CoreVariable("ppsspp_memstick_inserted", "enabled"),
                CoreVariable("ppsspp_backend", "opengl"),
                CoreVariable("ppsspp_cpu_core", "JIT"),
                CoreVariable("ppsspp_frameskip", "disabled"),
                CoreVariable("ppsspp_auto_frameskip", "disabled"),
                CoreVariable("ppsspp_frame_duplication", "enabled"),
            )
        val effective = if (disableFastMemory) defaults + CoreVariable("ppsspp_fast_memory", "disabled") else defaults
        return config.copy(
            // LibretroDroid supplies a GLES surface, not a Vulkan render interface.
            exposedSettings = config.exposedSettings.filterNot { it.key == "ppsspp_backend" },
            exposedAdvancedSettings = config.exposedAdvancedSettings.filterNot { it.key == "ppsspp_backend" },
            defaultSettings =
                config.defaultSettings.filterNot {
                        old ->
                    effective.any { it.key == old.key }
                } + effective,
        )
    }
}
