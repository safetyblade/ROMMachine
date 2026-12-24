package com.swordfish.lemuroid.app.shared.game.viewmodel

import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID

internal object ControllerPlan {
    fun capacity(
        core: CoreID,
        system: SystemID? = null,
    ): Int =
        when (system) {
            SystemID.GG -> 1
            SystemID.SMS, SystemID.GENESIS, SystemID.SEGACD -> 2
            else ->
                when (core) {
                    CoreID.DOLPHIN_MODERN, CoreID.FLYCAST_MODERN, CoreID.MUPEN64_PLUS_NEXT,
                    CoreID.FBNEO, CoreID.MAME2003PLUS,
                    CoreID.GENESIS_PLUS_GX, CoreID.FCEUMM,
                    -> 4
                    CoreID.MEDNAFEN_PCE_FAST -> 5
                    CoreID.PCSX_REARMED, CoreID.PCSX_REARMED_MODERN, CoreID.SNES9X -> 8
                    CoreID.PLAY_MODERN, CoreID.STELLA, CoreID.PROSYSTEM -> 2
                    else -> 1
                }
        }

    // Flycast defers Maple expansion-slot negotiation until every port has a device type.
    // This is a boot declaration only. Physical players still use the live plan below.
    fun initializeFlycast(setDevice: (Int, Int) -> Unit) {
        for (port in 0 until capacity(CoreID.FLYCAST_MODERN)) {
            setDevice(port, if (port == 0) 1 else 0)
        }
    }

    // Dolphin ignores a repeated Emulated source. Only an explicit reset requests
    // a disconnect/reconnect. A normal resume must not unplug a working remote.
    fun deviceSequence(
        system: SystemID,
        selected: Int,
        reset: Boolean,
    ): List<Int> = if (reset && system == SystemID.WII) listOf(0, selected) else listOf(selected)

    fun touchFallback(connected: Collection<Int>) = 0 !in connected

    fun changed(
        before: Map<Int, Pair<Int, String>>,
        after: Map<Int, Pair<Int, String>>,
    ): Set<Int> =
        (before.keys + after.keys).filter { before[it] != after[it] }
            .flatMap { listOfNotNull(before[it]?.first, after[it]?.first) }.toSet()

    // Android hardware and guest devices have different lifetimes. Touch always owns
    // a usable P1 when the phone has no physical P1. Do not unplug it on hotplug.
    fun types(
        core: CoreID,
        profiles: Map<Int, ControllerConfig>,
        connected: Set<Int>,
        system: SystemID? = null,
    ): Map<Int, ControllerConfig> {
        val primary = profiles[0] ?: return emptyMap()
        val count = capacity(core, system)
        val configured = profiles.keys
        val plan =
            (connected + configured).filter {
                it in 0 until count
            }.associateWith { profiles[it] ?: primary }.toMutableMap()
        // Snes9x exposes two sockets. Subclass 257 enables four serial pads per socket.
        if (core == CoreID.SNES9X && connected.any { it in 2..7 }) {
            val tap = primary.copy(libretroId = 257, libretroDescriptor = "Multitap")
            plan[1] = tap
            if (connected.any { it in 5..7 }) plan[0] = tap
        }
        return plan
    }
}
