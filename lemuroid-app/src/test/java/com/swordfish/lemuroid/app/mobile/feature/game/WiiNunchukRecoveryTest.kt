package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiiNunchukRecoveryTest {
    @Test
    fun compactPortraitAndLandscapeKeepEveryNativeAndProgrammableTarget() {
        for (stick in listOf(false, true)) {
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(
                        TouchControllerID.WII_NUNCHUK,
                        SystemID.WII,
                        wiiPointerStick = stick,
                    ),
                )
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) PivotArcBounds(8f, 8f, 732f, 352f) else PivotArcBounds(8f, 8f, 352f, 700f)
                val viewport =
                    if (landscape) PivotArcBounds(180f, 20f, 560f, 290f) else PivotArcBounds(22f, 84f, 338f, 352f)
                val fitted =
                    checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, landscape))
                assertTrue(fitted.complete)
                assertEquals(setOf(1, 2, 3, 4), fitted.dock.targets.keys)
                assertEquals(stick, fitted.controls.containsKey("AnalogR"))
                assertTrue(fitted.controls.getValue("D").width >= 60f)
                assertTrue(fitted.controls.getValue("AnalogL").width >= 60f)
                val targets = fitted.controls + fitted.dock.targets.mapKeys { "program:${it.key}" }
                val entries = targets.entries.toList()
                for ((index, entry) in entries.withIndex()) {
                    val (key, target) = entry
                    val context = "stick=$stick landscape=$landscape key=$key bounds=$target"
                    assertTrue(context, target.inside(safe))
                    assertFalse(context, target.intersects(viewport))
                    assertTrue(context, target.width >= 48f && target.height >= 48f)
                    assertTrue(context, entries.drop(index + 1).none { target.intersects(it.value) })
                }
            }
        }
    }

    @Test
    fun quickToggleRetainsCompactFallbackWithoutCoveringGameplay() {
        val safe = PivotArcBounds(0f, 0f, 130f, 100f)
        val viewport = PivotArcBounds(0f, 49f, 130f, 100f)
        val seat = checkNotNull(wiiPointerQuickSeat(safe, listOf(viewport)))
        assertEquals(128f, seat.width)
        assertFalse(seat.intersects(viewport))
    }

    @Test
    fun standardAndBothPivotHandsRetainTheCorrectPointerAndManualFireSeats() {
        val device = ControlDeckDeviceFixture(393f, 852f)
        for (stick in listOf(false, true)) {
            val standard = PivotArcSoloProfiles.wiiNunchuk(stick, fixedHolds = false)
            val standardFit =
                checkNotNull(PivotArcSoloProfiles.standardWiiNunchuk(standard, device.safe, device.viewport))
            assertEquals(standard.seats.map { it.id }.toSet(), standardFit.controls.keys)
            assertEquals(stick, standardFit.controls.containsKey("AnalogR"))
            assertTrue(setOf("AnalogL", "D", "A", "B", "X", "Y").all(standardFit.controls::containsKey))
            val pivot = PivotArcSoloProfiles.wiiNunchuk(stick)
            for (left in listOf(false, true)) {
                val fit = PivotArcSoloSolver.resolve(pivot, device.safe, device.viewport, left, 0f, 0f, false)
                assertTrue(fit is PivotArcResolution.Fits)
                val controls = (fit as PivotArcResolution.Fits).placement.controls
                assertEquals(pivot.seats.map { it.id }.toSet(), controls.keys)
                assertEquals(stick, controls.containsKey("AnalogR"))
                assertTrue(setOf("AnalogL", "D", "A", "B", "X", "Y").all(controls::containsKey))
                val targets = controls.values.toList()
                for ((index, target) in targets.withIndex()) {
                    assertFalse(target.intersects(device.viewport))
                    assertTrue(targets.drop(index + 1).none(target::intersects))
                }
            }
        }
    }

    @Test
    fun landscapePivotIsNotFalselyCertifiedAsAnAuthoredOneHandedLayout() {
        val safe = PivotArcBounds(8f, 8f, 732f, 352f)
        val viewport = PivotArcBounds(180f, 20f, 560f, 290f)
        for (stick in listOf(false, true)) {
            val profile = PivotArcSoloProfiles.wiiNunchuk(stick)
            assertTrue(
                PivotArcSoloSolver.resolve(profile, safe, viewport, false, 0f, 0f, true)
                    is PivotArcResolution.Unavailable,
            )
        }
    }
}
