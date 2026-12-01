package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.SystemID

/** Avoid re-sending unchanged frontend options on every resume; never caches across sessions. */
internal object CoreOptionRefresh {
    // DEF-WII-R04: isolate the performance-era shader mode for this debug recovery build.
    // Do not rewrite saved options or affect GameCube. IR and all other settings stay intact.
    private val recoveryShader = CoreVariable("dolphin_shader_compilation_mode", "0")

    fun recoveryOverride(system: SystemID): CoreVariable? =
        recoveryShader.takeIf { system == SystemID.WII }

    fun recoveryRefresh(
        system: SystemID,
        desired: List<CoreVariable>,
    ): List<CoreVariable> =
        desired.filterNot { it.key == recoveryOverride(system)?.key }

    fun changed(
        desired: List<CoreVariable>,
        current: Map<String, String>,
    ): List<CoreVariable> = desired.filter { current[it.key] != it.value }
}
