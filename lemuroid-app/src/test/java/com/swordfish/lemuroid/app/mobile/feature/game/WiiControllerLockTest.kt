package com.swordfish.lemuroid.app.mobile.feature.game

import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WiiControllerLockTest {
    @Test
    fun portraitGoldenSeatsAndCapsDoNotChangeWithPointerMode() {
        val stick = WiiNunchukLockedDefinitions.definitionFor(false, true)
        val touch = WiiNunchukLockedDefinitions.definitionFor(false, false)
        assertEquals("ctrl-lock-wii-nunchuk-grip-portrait-stick-v1", stick.id)
        val seats = stick.zones.single().seats.associateBy { it.id }
        assertEquals(seats - "AnalogR", touch.zones.single().seats.associateBy { it.id })
        assertEquals(PivotArcBounds(16f, 57f, 80f, 121f), seats.getValue("AnalogL").bounds)
        assertEquals(PivotArcBounds(16f, 125f, 80f, 189f), seats.getValue("D").bounds)
        assertEquals(PivotArcBounds(158f, 197f, 214f, 253f), seats.getValue("program:4").bounds)
        assertEquals(PivotArcSize(51f, 43f), seats.getValue("program:4").cap)
        assertEquals(PivotArcBounds(232f, 193f, 296f, 257f), seats.getValue("AnalogR").bounds)
    }

    @Test
    fun originalGripTransformsWholeZonesWithoutRearrangingOrGrowingSeats() {
        for (landscape in listOf(false, true)) {
            val safe =
                if (landscape) PivotArcBounds(8f, 8f, 732f, 352f) else PivotArcBounds(8f, 8f, 352f, 700f)
            val viewport =
                if (landscape) PivotArcBounds(180f, 20f, 560f, 290f) else PivotArcBounds(22f, 84f, 338f, 352f)

            fun placement(stick: Boolean): GripArcCombinedPlacement {
                val inventory =
                    checkNotNull(
                        StandaloneGripArcLayout.inventoryFor(
                            TouchControllerID.WII_NUNCHUK,
                            SystemID.WII,
                            wiiPointerStick = stick,
                        ),
                    )
                val base =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandaloneBaseline(inventory, safe, viewport, landscape),
                    )
                val automatic =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, landscape),
                    )
                assertTrue(automatic.controls.getValue("D").width > base.controls.getValue("D").width)
                assertTrue(automatic.visuals.getValue("D").w > base.visuals.getValue("D").w)
                val actual =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandalone(
                            inventory,
                            safe,
                            viewport,
                            landscape,
                            directionSize = GripArcDirectionSize.ORIGINAL,
                        ),
                    )
                assertEquals(base, actual)
                return actual
            }

            val touch = placement(false)
            val stick = placement(true)
            assertEquals(stick.controls - "AnalogR", touch.controls)
            assertEquals(stick.visuals - "AnalogR", touch.visuals)
            assertEquals(stick.dock, touch.dock)
            val definition = WiiNunchukLockedDefinitions.definitionFor(landscape, true)
            assertEquals(definition.id, stick.standaloneGeometry?.fit)
            val targets = stick.controls + stick.dock.targets.mapKeys { "program:${it.key}" }
            val visuals = stick.visuals + stick.dock.visuals.mapKeys { "program:${it.key}" }
            for (zone in definition.zones) {
                val anchor = zone.seats.first()
                val anchorBounds = targets.getValue(anchor.id)
                for (seat in zone.seats) {
                    val bounds = targets.getValue(seat.id)
                    assertEquals(seat.target * stick.dock.scale, bounds.width, 0f)
                    assertEquals(seat.target * stick.dock.scale, bounds.height, 0f)
                    assertEquals((seat.x - anchor.x) * stick.dock.scale, bounds.centerX - anchorBounds.centerX, 0f)
                    assertEquals((seat.y - anchor.y) * stick.dock.scale, bounds.centerY - anchorBounds.centerY, 0f)
                    assertEquals(
                        PivotArcSize(seat.cap.w * stick.dock.scale, seat.cap.h * stick.dock.scale),
                        visuals[seat.id],
                    )
                }
            }
        }
    }

    @Test
    fun standardPortraitPointerModeDoesNotMoveAnyOtherButton() {
        val device = ControlDeckDeviceFixture(393f, 852f)
        val stick =
            checkNotNull(
                PivotArcSoloProfiles.standardWiiNunchuk(
                    PivotArcSoloProfiles.wiiNunchuk(true, fixedHolds = false),
                    device.safe,
                    device.viewport,
                ),
            )
        val touch =
            checkNotNull(
                PivotArcSoloProfiles.standardWiiNunchuk(
                    PivotArcSoloProfiles.wiiNunchuk(false, fixedHolds = false),
                    device.safe,
                    device.viewport,
                ),
            )
        assertEquals(stick.controls - "AnalogR", touch.controls)
        assertEquals(stick.visuals - "AnalogR", touch.visuals)
        assertEquals(stick.visualScale, touch.visualScale, 0f)
    }

    @Test
    fun actualNativeBindingsAndFireDefaultsAreLockedButExplicitOverridesRemainPossible() {
        for (stick in listOf(false, true)) {
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(
                        TouchControllerID.WII_NUNCHUK,
                        SystemID.WII,
                        wiiPointerStick = stick,
                    ),
                )
            assertTrue(WiiNunchukLockedDefinitions.matchesBindings(inventory, stick))
            val byId = inventory.controls.associateBy { it.key }
            assertEquals(KeyEvent.KEYCODE_BUTTON_A, byId.getValue("A").keyCode)
            assertEquals(KeyEvent.KEYCODE_BUTTON_B, byId.getValue("B").keyCode)
            assertEquals(KeyEvent.KEYCODE_BUTTON_Y, byId.getValue("Y").keyCode)
            assertEquals(ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK, byId.getValue("AnalogL").motionSource)
            assertEquals(stick, byId.containsKey("AnalogR"))
            val bad =
                inventory.copy(
                    controls =
                        inventory.controls.map {
                            if (it.key == "A") it.copy(keyCode = KeyEvent.KEYCODE_BUTTON_B) else it
                        },
                )
            assertFalse(WiiNunchukLockedDefinitions.matchesBindings(bad, stick))
        }
        val defaults = checkNotNull(standaloneGripFactory(SystemID.WII, TouchControllerID.WII_NUNCHUK))
        assertEquals(GripArcAction.AimFire(KeyEvent.KEYCODE_BUTTON_B), defaults.actionFor(4))
        assertEquals(GripArcAction.Hold(KeyEvent.KEYCODE_BUTTON_A), defaults.actionFor(1))
    }

    @Test
    fun rejectsUnsafeFitRatherThanShrinkingOrRepackingLockedTargets() {
        val definition = WiiNunchukLockedDefinitions.definitionFor(false, true)
        val safe = PivotArcBounds(0f, 0f, 299f, 700f)
        val viewport = PivotArcBounds(0f, 0f, 299f, 350f)
        val regions =
            mapOf(LockedControllerGeometry.Region.PANEL to PivotArcBounds(0f, 370f, 299f, 700f))
        assertNull(LockedControllerGeometry.fit(definition, regions, safe, viewport))
    }

    @Test
    fun liveGameplayEligibilityUsesActiveWiiControllerInsteadOfEmptyLegacyCatalogue() {
        assertTrue(GripArcInputCatalog.forSystem(SystemID.WII).isEmpty())
        for (controller in listOf(
            TouchControllerID.WII_SIDEWAYS,
            TouchControllerID.WII_CLASSIC,
            TouchControllerID.WII_NUNCHUK,
            TouchControllerID.GAMECUBE,
        )) {
            for (stick in listOf(false, true)) {
                val inventory =
                    checkNotNull(
                        StandaloneGripArcLayout.inventoryFor(controller, SystemID.WII, wiiPointerStick = stick),
                    )
                assertTrue(gripArcHasMappedInputs(SystemID.WII, inventory))
            }
        }
        assertFalse(gripArcHasMappedInputs(SystemID.WII, null))
        assertTrue(gripArcHasMappedInputs(SystemID.GBA, null))
    }
}
