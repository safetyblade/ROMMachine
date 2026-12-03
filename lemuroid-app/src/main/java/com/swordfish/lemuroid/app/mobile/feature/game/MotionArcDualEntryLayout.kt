package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import com.swordfish.lemuroid.lib.library.SystemID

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

    /** Authored DualShock body with shoulder pairs, the original face diamond and click seats. */
    fun dualShock(
        landscape: Boolean,
        coupled: Stick,
        system: SystemID = SystemID.PSX,
    ): LockedControllerGeometry.Definition {
        val ps2 = system == SystemID.PLAYSTATION_2

        fun sticks(
            left: Boolean,
            center: Int,
            y: Int,
        ): List<LockedControllerGeometry.Seat> =
            if ((coupled == Stick.LEFT) == left) {
                listOf(seat("AimEntry", center - 37, y, 64f), seat("ActionEntry", center + 37, y, 64f))
            } else {
                listOf(seat(if (left) "AnalogL" else "AnalogR", center, y, 68f))
            }
        val rail = listOf("L3", "Select", "Menu", "Start", "R3")
        val zones =
            if (landscape) {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.LEFT,
                        152f,
                        270f,
                        listOf(
                            seat("L2", if (ps2) 30 else 33, 28),
                            seat("L", if (ps2) 122 else 119, 28),
                            seat("D", 76, 123, 80f),
                        ) +
                            sticks(true, 76, 231),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RIGHT,
                        152f,
                        270f,
                        listOf(
                            seat("R", if (ps2) 30 else 33, 28), seat("R2", if (ps2) 122 else 119, 28),
                            seat("X", 76, 77), seat("Y", 26, 126), seat("A", 126, 126), seat("B", 76, 176),
                        ) + sticks(false, 76, 236),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RAIL,
                        260f,
                        48f,
                        rail.mapIndexed { index, id -> seat(id, 26 + index * 52, 24) },
                    ),
                )
            } else {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.PANEL,
                        344f,
                        322f,
                        listOf(
                            seat("L2", 27, 28), seat("L", if (ps2) 95 else 89, 28),
                            seat("R", if (ps2) 262 else 267, 28), seat("R2", 317, 28),
                            seat("D", 72, 124, 80f), seat("X", 272, 76), seat("Y", 222, 126),
                            seat("A", 318, 126), seat("B", 272, 176),
                        ) + sticks(true, 84, 236) + sticks(false, 272, 236) +
                            rail.mapIndexed { index, id -> seat(id, 26 + index * 73, 296) },
                        bottomAligned = true,
                    ),
                )
            }
        return LockedControllerGeometry.Definition(
            "motionarc-${system.dbname}-${if (landscape) "landscape" else "portrait"}-$coupled",
            zones,
        )
    }

    fun fit(
        safe: PivotArcBounds,
        viewport: PivotArcBounds,
        isLandscape: Boolean,
        definition: LockedControllerGeometry.Definition = if (isLandscape) landscape else portrait,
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
        return LockedControllerGeometry.fit(definition, regions, safe, viewport)
    }
}
