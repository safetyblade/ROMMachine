package com.swordfish.lemuroid.app.mobile.feature.game

/**
 * MotionARC-only authored geometry. Standard, GripARC and PivotARC retain their locked definitions.
 * Action and aim entry have equal-sized independent hit targets; neither is a sector of the other.
 */
internal object MotionArcDualEntryLayout {
    private fun seat(
        id: String,
        x: Int,
        y: Int,
        target: Float = 48f,
        cap: Float = target - 8f,
    ) = LockedControllerGeometry.Seat(id, x.toFloat(), y.toFloat(), target, PivotArcSize(cap, cap))

    private val utilities = listOf("Minus", "Plus", "Home", "Start", "Select", "Menu")

    private fun rail(
        y: Int,
        spacing: Int,
    ) = utilities.mapIndexed { index, id -> seat(id, 25 + index * spacing, y) }

    val portrait =
        LockedControllerGeometry.Definition(
            "motionarc-dual-entry-portrait-v2",
            listOf(
                LockedControllerGeometry.Zone(
                    LockedControllerGeometry.Region.PANEL,
                    336f,
                    312f,
                    listOf(
                        seat("D", 42, 56, 64f),
                        seat("X", 136, 130, 52f),
                        seat("Y", 136, 190, 52f),
                        seat("AnalogL", 64, 158, 88f),
                        seat("A", 210, 60, 54f),
                        seat("B", 294, 60, 54f),
                        seat("AimEntry", 210, 146, 76f),
                        seat("ActionEntry", 294, 146, 76f),
                        seat("ShakeN", 36, 230),
                        seat("Shake", 294, 230),
                    ) + rail(284, 56),
                    bottomAligned = true,
                ),
            ),
        )

    val landscape =
        LockedControllerGeometry.Definition(
            "motionarc-dual-entry-landscape-v2",
            listOf(
                LockedControllerGeometry.Zone(
                    LockedControllerGeometry.Region.LEFT,
                    108f,
                    280f,
                    listOf(
                        seat("D", 54, 32, 60f),
                        seat("X", 26, 101),
                        seat("Y", 82, 101),
                        seat("AnalogL", 54, 168, 80f),
                        seat("ShakeN", 54, 244),
                    ),
                ),
                LockedControllerGeometry.Zone(
                    LockedControllerGeometry.Region.RIGHT,
                    108f,
                    280f,
                    listOf(
                        seat("A", 26, 25),
                        seat("B", 82, 25),
                        seat("AimEntry", 54, 98, 76f),
                        seat("ActionEntry", 54, 182, 76f),
                        seat("Shake", 54, 250),
                    ),
                ),
                LockedControllerGeometry.Zone(
                    LockedControllerGeometry.Region.RAIL,
                    300f,
                    48f,
                    rail(24, 50),
                ),
            ),
        )

    fun fit(
        safe: PivotArcBounds,
        viewport: PivotArcBounds,
        isLandscape: Boolean,
    ): LockedControllerGeometry.Fit? {
        val regions =
            if (isLandscape) {
                mapOf(
                    LockedControllerGeometry.Region.LEFT to
                        PivotArcBounds(safe.left, safe.top, viewport.left - 6f, safe.bottom),
                    LockedControllerGeometry.Region.RIGHT to
                        PivotArcBounds(viewport.right + 6f, safe.top, safe.right, safe.bottom),
                    LockedControllerGeometry.Region.RAIL to
                        PivotArcBounds(viewport.left, viewport.bottom + 6f, viewport.right, safe.bottom),
                )
            } else {
                mapOf(
                    LockedControllerGeometry.Region.PANEL to
                        PivotArcBounds(safe.left, maxOf(safe.top, viewport.bottom + 8f), safe.right, safe.bottom),
                )
            }
        return LockedControllerGeometry.fit(if (isLandscape) landscape else portrait, regions, safe, viewport)
    }
}
