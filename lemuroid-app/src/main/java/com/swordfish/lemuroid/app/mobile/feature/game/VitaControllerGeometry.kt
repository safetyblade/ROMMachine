package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.vita.VitaViewportGeometry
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
        grip: Boolean = false,
    ): PivotArcBounds? {
        fun clearRear(
            glass: PivotArcBounds,
            controls: Collection<PivotArcBounds>,
        ): Boolean {
            val radius = minOf(VitaViewportGeometry.REAR_WIDTH_DP, glass.width) / 2f
            val top = glass.bottom + VitaViewportGeometry.rearGapDp(landscape, grip)
            val pad =
                PivotArcBounds(
                    glass.centerX - radius,
                    top,
                    glass.centerX + radius,
                    top + VitaViewportGeometry.rearHeightDp(landscape),
                )
            return pad.inside(safe, tolerance = 0f) && controls.none { it.intersects(pad.inset(2f)) }
        }
        if (motion != null) {
            val definition = MotionArcDualEntryLayout.native(landscape, motion.stick, SystemID.PLAYSTATION_VITA)
            return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, landscape) {
                val fit = MotionArcDualEntryLayout.fit(safe, it, landscape, definition)
                fit != null && clearRear(it, fit.bounds.values)
            }
        }
        if (pivot != null) {
            if (landscape) return null
            return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, false) {
                val fit =
                    PivotArcSoloSolver.resolve(
                        pivot,
                        safe,
                        it,
                        settings.hand == PivotArcHand.LEFT,
                        settings.offsetXdp,
                        settings.offsetYdp,
                        false,
                    )
                fit is PivotArcResolution.Fits && clearRear(it, fit.placement.controls.values)
            }
        }
        return StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, landscape) {
            val fit =
                StandaloneGripArcLayout.resolveStandalone(
                    inventory,
                    safe,
                    it,
                    landscape,
                    directionSize = directionSize,
                )
            if (fit == null) return@fitVitaAperture false
            val targets = if (grip) fit.controls.values + fit.dock.targets.values else fit.controls.values
            targets.none { target -> target.intersects(it.inset(if (landscape) 4f else 1.5f)) } &&
                clearRear(it, targets)
        }
    }
}
