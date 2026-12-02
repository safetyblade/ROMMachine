package com.swordfish.lemuroid.app.mobile.feature.game

import android.view.KeyEvent
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.TouchControllerID

/** First CTRL-LOCK migration: GA-D31C-R3 Nunchuk GripARC. */
internal object WiiNunchukLockedDefinitions {
    private fun seat(
        id: String,
        x: Int,
        y: Int,
        target: Float = 48f,
        cap: Float = 43f,
        capHeight: Float = cap,
    ) = LockedControllerGeometry.Seat(id, x.toFloat(), y.toFloat(), target, PivotArcSize(cap, capHeight))

    private fun program(
        slot: Int,
        x: Int,
        y: Int,
        fire: Boolean = false,
    ) = seat(
        "program:$slot",
        x,
        y,
        if (fire) 56f else 48f,
        if (fire) 51f else 43f,
        if (fire) 43f else 39f,
    )

    private fun rail(y: Int) =
        listOf(
            seat("Minus", 25, y, capHeight = 31f),
            seat("Plus", 75, y, capHeight = 31f),
            seat("Home", 125, y, capHeight = 31f),
            seat("Start", 175, y, capHeight = 31f),
            seat("Select", 225, y, capHeight = 31f),
            seat("Menu", 275, y, capHeight = 31f),
        )

    // Fixed compact reference board. Touch IR deliberately preserves the
    // reserved right-stick space; switching pointer mode cannot move a button.
    private val portrait =
        listOf(
            seat("ShakeN", 60, 28),
            seat("Shake", 240, 28),
            seat("AnalogL", 48, 89, 64f, 60f),
            seat("X", 171, 89),
            seat("A", 258, 89),
            seat("D", 48, 157, 64f, 60f),
            seat("Y", 171, 157),
            seat("B", 258, 157),
            program(1, 27, 225),
            program(2, 78, 225),
            program(3, 129, 225),
            program(4, 186, 225, fire = true),
            seat("AnalogR", 264, 225, 64f, 60f),
        ) + rail(283)

    private val landscapeLeft =
        listOf(
            seat("ShakeN", 54, 27),
            seat("AnalogL", 54, 87, 60f, 56f),
            seat("D", 54, 151, 60f, 56f),
            program(1, 26, 213),
            program(2, 82, 213),
            program(3, 54, 273),
        )

    private val landscapeRight =
        listOf(
            seat("Shake", 54, 27),
            seat("X", 26, 80),
            seat("A", 82, 80),
            seat("Y", 26, 132),
            seat("B", 82, 132),
            seat("AnalogR", 54, 193, 60f, 56f),
            program(4, 54, 270, fire = true),
        )

    private fun List<LockedControllerGeometry.Seat>.pointer(stick: Boolean) = filter { stick || it.id != "AnalogR" }

    private fun definition(
        landscape: Boolean,
        stick: Boolean,
    ): LockedControllerGeometry.Definition {
        val orientation = if (landscape) "landscape" else "portrait"
        val mode = if (stick) "stick" else "touch"
        return LockedControllerGeometry.Definition(
            "ctrl-lock-wii-nunchuk-grip-$orientation-$mode-v1",
            if (landscape) {
                listOf(
                    LockedControllerGeometry.Zone(LockedControllerGeometry.Region.LEFT, 108f, 300f, landscapeLeft),
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.RIGHT,
                        108f,
                        300f,
                        landscapeRight.pointer(stick),
                    ),
                    LockedControllerGeometry.Zone(LockedControllerGeometry.Region.RAIL, 300f, 48f, rail(24)),
                )
            } else {
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.PANEL,
                        300f,
                        308f,
                        portrait.pointer(stick),
                    ),
                )
            },
        )
    }

    private val definitions =
        listOf(false, true).flatMap { landscape ->
            listOf(false, true).map { stick -> (landscape to stick) to definition(landscape, stick) }
        }.toMap()

    fun definitionFor(
        landscape: Boolean,
        stick: Boolean,
    ): LockedControllerGeometry.Definition = definitions.getValue(landscape to stick)

    // Preserve the existing Standard portrait topology, including guest
    // utility order and the distinct Nunchuk/IR axes. No GripARC or Hold seats.
    private fun standardSeat(
        id: String,
        x: Float,
        y: Float,
        target: Float = 48.5f,
        cap: Float = 40f,
    ) = LockedControllerGeometry.Seat(id, x, y, target, PivotArcSize(cap, cap))

    private val standardPortrait =
        listOf(
            standardSeat("Shake", 36.5f, 80f),
            standardSeat("ShakeN", 97.25f, 80f),
            standardSeat("D", 60.75f, 147f, 72f, 64f),
            standardSeat("AnalogL", 60.75f, 251f, 64f, 56f),
            standardSeat("X", 231f, 80f),
            standardSeat("Y", 179.25f, 133f),
            standardSeat("A", 273.5f, 133f),
            standardSeat("B", 231f, 186f),
            standardSeat("AnalogR", 231f, 251f, 64f, 56f),
            standardSeat("Menu", 25.25f, 25f, cap = 36f),
            standardSeat("Start", 76f, 25f, cap = 36f),
            standardSeat("Select", 126.75f, 25f, cap = 36f),
            standardSeat("Minus", 177.25f, 25f, cap = 36f),
            standardSeat("Plus", 228f, 25f, cap = 36f),
            standardSeat("Home", 278.75f, 25f, cap = 36f),
        )

    private val standardDefinitions =
        listOf(false, true).associateWith { stick ->
            val mode = if (stick) "stick" else "touch"
            LockedControllerGeometry.Definition(
                "ctrl-lock-wii-nunchuk-standard-portrait-$mode-v1",
                listOf(
                    LockedControllerGeometry.Zone(
                        LockedControllerGeometry.Region.PANEL,
                        304f,
                        290f,
                        standardPortrait.pointer(stick),
                        bottomAligned = true,
                    ),
                ),
            )
        }

    fun standardPortraitDefinition(stick: Boolean): LockedControllerGeometry.Definition =
        standardDefinitions.getValue(stick)

    fun fitStandardPortrait(
        profile: PivotArcSoloProfile,
        safe: PivotArcBounds,
        viewport: PivotArcBounds,
    ): PivotArcPlacement? {
        val stick = profile.seat("AnalogR") != null
        val definition = standardPortraitDefinition(stick)
        if (profile.seats.map { it.id }.toSet() != definition.ids) return null
        val motions = if (stick) motionBindings else motionBindings - "AnalogR"
        if (profile.seats.any { it.keyCode != digitalBindings[it.id] || it.direction != motions[it.id] }) return null
        val panel = PivotArcBounds(safe.left, maxOf(safe.top, viewport.bottom + 8f), safe.right, safe.bottom)
        val fit =
            LockedControllerGeometry.fit(
                definition,
                mapOf(LockedControllerGeometry.Region.PANEL to panel),
                safe,
                viewport,
            ) ?: return null
        return PivotArcPlacement(fit.bounds, fit.visuals, 0f, 0f, fit.scale)
    }

    // Native bindings are the locked GA-D31C contract, not inferred from
    // geometry or face labels. Existing programmable assignments stay editable.
    internal val digitalBindings =
        mapOf(
            "A" to KeyEvent.KEYCODE_BUTTON_A,
            "B" to KeyEvent.KEYCODE_BUTTON_B,
            "X" to KeyEvent.KEYCODE_BUTTON_X,
            "Y" to KeyEvent.KEYCODE_BUTTON_Y,
            "Minus" to KeyEvent.KEYCODE_BUTTON_L1,
            "Plus" to KeyEvent.KEYCODE_BUTTON_R1,
            "ShakeN" to KeyEvent.KEYCODE_BUTTON_L2,
            "Shake" to KeyEvent.KEYCODE_BUTTON_R2,
            "Start" to KeyEvent.KEYCODE_BUTTON_START,
            "Select" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "Home" to KeyEvent.KEYCODE_BUTTON_THUMBR,
            "Menu" to KeyEvent.KEYCODE_BUTTON_MODE,
        )

    internal val motionBindings =
        mapOf(
            "D" to ComposeTouchLayouts.MOTION_SOURCE_DPAD,
            "AnalogL" to ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK,
            "AnalogR" to ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK,
        )

    fun matchesBindings(
        inventory: NativeControlInventory,
        stick: Boolean,
    ): Boolean {
        if (inventory.controller != TouchControllerID.WII_NUNCHUK) return false
        val motions = if (stick) motionBindings else motionBindings - "AnalogR"
        if (inventory.controls.map { it.key }.toSet() != digitalBindings.keys + motions.keys) return false
        return inventory.controls.all {
            it.keyCode == digitalBindings[it.key] && it.motionSource == motions[it.key]
        }
    }

    fun fit(
        inventory: NativeControlInventory,
        panel: PivotArcBounds,
        safe: PivotArcBounds,
        viewport: PivotArcBounds,
        landscape: Boolean,
    ): LockedControllerGeometry.Fit? {
        val stick = inventory.controls.any { it.key == "AnalogR" }
        if (!matchesBindings(inventory, stick)) return null
        val regions =
            if (landscape) {
                mapOf(
                    LockedControllerGeometry.Region.LEFT to
                        PivotArcBounds(safe.left, safe.top, viewport.left - 6f, safe.bottom),
                    LockedControllerGeometry.Region.RIGHT to
                        PivotArcBounds(viewport.right + 6f, safe.top, safe.right, safe.bottom),
                    LockedControllerGeometry.Region.RAIL to
                        PivotArcBounds(viewport.left, viewport.bottom + 6f, viewport.right, safe.bottom),
                )
            } else {
                mapOf(LockedControllerGeometry.Region.PANEL to panel)
            }
        return LockedControllerGeometry.fit(definitionFor(landscape, stick), regions, safe, viewport)
    }
}
