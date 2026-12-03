package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

internal sealed interface ControllerType {
    data class Legacy(val mode: ArcControlMode) : ControllerType

    data class MotionArc(val capability: MotionArcCapabilityRegistry.Capability) : ControllerType

    companion object {
        fun resolve(
            legacy: ArcControlMode,
            motion: MotionArcSettings.Selection,
            system: SystemID,
            controller: TouchControllerID?,
            host: MotionArcCapabilityRegistry.Host?,
        ): ControllerType {
            val capability = MotionArcCapabilityRegistry.resolve(system, controller, host)
            val enabled =
                when (capability?.host) {
                    MotionArcCapabilityRegistry.Host.DOLPHIN_LIBRETRO -> motion.enabled
                    MotionArcCapabilityRegistry.Host.PCSX_REARMED -> motion.ps1.enabled
                    null -> false
                }
            return if (enabled && capability != null) MotionArc(capability) else Legacy(legacy.effectiveLayout())
        }
    }
}
