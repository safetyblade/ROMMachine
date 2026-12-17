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

    fun native(
        landscape: Boolean,
        coupled: Stick,
        system: SystemID,
        wiiuPro: Boolean = false,
    ): LockedControllerGeometry.Definition =
        when (system) {
            SystemID.WII_U -> wiiClassic(landscape, coupled, wiiuPro)
            SystemID.GAMECUBE -> gameCube(landscape, coupled)
            SystemID.WII -> wiiClassic(landscape, coupled)
            else -> dualShock(landscape, coupled, system)
        }

    private fun sticks(
        coupled: Stick,
        left: Boolean,
        center: Int,
        y: Int,
    ): List<LockedControllerGeometry.Seat> =
        if ((coupled == Stick.LEFT) == left) {
            listOf(seat("AimEntry", center - 37, y, 64f), seat("ActionEntry", center + 37, y, 64f))
        } else {
            listOf(seat(if (left) "AnalogL" else "AnalogR", center, y, 68f))
        }

    private fun gameCube(
        landscape: Boolean,
        coupled: Stick,
    ): LockedControllerGeometry.Definition {
        val zones =
            if (landscape) {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.LEFT,
                        152f,
                        270f,
                        listOf(seat("L", 28, 28), seat("HalfL", 124, 28), seat("D", 76, 121, 74f)) +
                            sticks(coupled, true, 76, 232),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RIGHT,
                        152f,
                        270f,
                        listOf(
                            seat("HalfR", 28, 28), seat("Z", 76, 28), seat("R", 124, 28),
                            seat("Y", 76, 78), seat("A", 76, 130, 52f), seat("X", 126, 130), seat("B", 26, 176),
                        ) + sticks(coupled, false, 76, 236),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RAIL,
                        260f,
                        48f,
                        listOf(seat("Start", 78, 24), seat("Menu", 182, 24)),
                    ),
                )
            } else {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.PANEL,
                        344f,
                        322f,
                        listOf(
                            seat("L", 26, 28), seat("HalfL", 80, 28), seat("Z", 172, 28),
                            seat("HalfR", 264, 28), seat("R", 318, 28),
                            seat("D", 76, 125, 74f), seat("Y", 263, 79), seat("A", 263, 132, 52f),
                            seat("X", 316, 132), seat("B", 209, 177),
                        ) + sticks(coupled, true, 84, 236) + sticks(coupled, false, 272, 236) +
                            listOf(seat("Start", 104, 296), seat("Menu", 240, 296)),
                        bottomAligned = true,
                    ),
                )
            }
        return LockedControllerGeometry.Definition(
            "motionarc-gc-${if (landscape) "landscape" else "portrait"}-$coupled",
            zones,
        )
    }

    private fun wiiClassic(
        landscape: Boolean,
        coupled: Stick,
        wiiuPro: Boolean? = null,
    ): LockedControllerGeometry.Definition {
        val rail =
            when (wiiuPro) {
                null -> listOf("Select", "Home", "Start", "Menu")
                true -> listOf("LS", "Select", "Menu", "Start", "RS")
                false -> listOf("LS", "Select", "Screen", "Menu", "Start", "RS")
            }
        val family =
            when (wiiuPro) {
                null -> "wii-classic"
                true -> "wiiu-pro"
                false -> "wiiu-gamepad"
            }
        val zones =
            if (landscape) {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.LEFT,
                        152f,
                        270f,
                        listOf(seat("L2", 29, 28), seat("L", 123, 28), seat("D", 76, 121, 76f)) +
                            sticks(coupled, true, 76, 232),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RIGHT,
                        152f,
                        270f,
                        listOf(
                            seat("R", 29, 28), seat("R2", 123, 28), seat("X", 76, 79),
                            seat("Y", 26, 128), seat("A", 126, 128), seat("B", 76, 177),
                        ) + sticks(coupled, false, 76, 236),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RAIL,
                        if (wiiuPro == null) 260f else (rail.size * 52).toFloat(),
                        48f,
                        rail.mapIndexed { index, id ->
                            seat(id, if (wiiuPro == null) 40 + index * 60 else 26 + index * 52, 24)
                        },
                    ),
                )
            } else {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.PANEL,
                        344f,
                        322f,
                        listOf(
                            seat("L2", 28, 28), seat("L", 91, 28), seat("R", 253, 28), seat("R2", 316, 28),
                            seat("D", 76, 125, 76f), seat("X", 270, 79),
                            seat("Y", 220, 128), seat("A", 320, 128), seat("B", 270, 177),
                        ) + sticks(coupled, true, 84, 236) + sticks(coupled, false, 269, 236) +
                            rail.mapIndexed { index, id ->
                                val x = if (wiiuPro == null) 41 + index * 87 else 42 + index * 260 / (rail.size - 1)
                                seat(id, x, 296)
                            },
                        bottomAligned = true,
                    ),
                )
            }
        return LockedControllerGeometry.Definition(
            "motionarc-$family-${if (landscape) "landscape" else "portrait"}-$coupled",
            zones,
        )
    }

    /** Authored DualShock body with shoulder pairs, the original face diamond and click seats. */
    fun dualShock(
        landscape: Boolean,
        coupled: Stick,
        system: SystemID = SystemID.PSX,
    ): LockedControllerGeometry.Definition {
        val ps2 = system == SystemID.PLAYSTATION_2
        val xenia = system == SystemID.XBOX360
        val xbox = system == SystemID.XBOX || xenia

        val rail =
            if (xbox) {
                listOf(
                    "LS",
                    "Select",
                    "Menu",
                    "Start",
                    "RS",
                )
            } else {
                listOf("L3", "Select", "Menu", "Start", "R3")
            }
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
                            seat(
                                "D", 76,
                                if (xenia) {
                                    131
                                } else if (xbox) {
                                    111
                                } else {
                                    123
                                },
                                80f,
                            ),
                        ) +
                            sticks(coupled, true, 76, 231),
                    ),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RIGHT,
                        152f,
                        270f,
                        listOf(
                            seat("R", if (ps2) 30 else 33, 28), seat("R2", if (ps2) 122 else 119, 28),
                            seat("X", if (xbox) 26 else 76, if (xbox) 126 else 77),
                            seat("Y", if (xbox) 76 else 26, if (xbox) 77 else 126),
                            seat("A", if (xbox) 76 else 126, if (xbox) 176 else 126),
                            seat("B", if (xbox) 126 else 76, if (xbox) 126 else 176),
                        ) + sticks(coupled, false, 76, 236),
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
                            seat("D", if (xbox) 81 else 72, if (xenia) 137 else 124, 80f),
                            seat("X", if (xbox) 222 else 272, if (xbox) 126 else 76),
                            seat("Y", if (xbox) 272 else 222, if (xbox) 76 else 126),
                            seat("A", if (xbox) 272 else 318, if (xbox) 176 else 126),
                            seat("B", if (xbox) 318 else 272, if (xbox) 126 else 176),
                        ) + sticks(coupled, true, 84, 236) + sticks(coupled, false, 272, 236) +
                            rail.mapIndexed { index, id -> seat(id, 26 + index * 73, 296) },
                        bottomAligned = true,
                    ),
                )
            }
        return LockedControllerGeometry.Definition(
            "motionarc-${system.dbname}-${if (landscape) "landscape" else "portrait"}-$coupled",
            if (system == SystemID.PLAYSTATION_VITA) {
                zones.map { zone ->
                    zone.copy(seats = zone.seats.filterNot { it.id in setOf("L2", "R2", "L3", "R3") })
                }
            } else {
                zones
            },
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
