package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.NativeControlInventory

/** Fit the selected existing controller design and the guest aperture as a single allocation. */
internal object VitaControllerGeometry {
    fun orientationMode(
        mode: ArcControlMode,
        landscape: Boolean,
    ): ArcControlMode =
        when {
            landscape && mode.hasPivot -> ArcControlMode.STANDARD
            else -> mode.effectiveLayout()
        }

    fun fit(
        inventory: NativeControlInventory,
        safe: PivotArcBounds,
        preferred: PivotArcBounds,
        landscape: Boolean,
        motion: MotionArcCapabilityRegistry.NativeProfile?,
        pivot: PivotArcSoloProfile?,
        settings: PivotArcSettings,
        directionSize: GripArcDirectionSize = GripArcDirectionSize.AUTO,
    ): PivotArcBounds? {
        if (motion != null) {
            val definition = MotionArcDualEntryLayout.native(landscape, motion.stick, SystemID.PLAYSTATION_VITA)
            return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, landscape) {
                MotionArcDualEntryLayout.fit(safe, it, landscape, definition) != null
            }
        }
        if (pivot != null) {
            if (landscape) return null
            return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, false) {
                PivotArcSoloSolver.resolve(
                    pivot,
                    safe,
                    it,
                    settings.hand == PivotArcHand.LEFT,
                    settings.offsetXdp,
                    settings.offsetYdp,
                    false,
                ) is PivotArcResolution.Fits
            }
        }
        return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, landscape) {
            StandaloneGripArcLayout.resolveStandalone(
                inventory,
                safe,
                it,
                landscape,
                directionSize = directionSize,
            ) != null
        }
    }
}
