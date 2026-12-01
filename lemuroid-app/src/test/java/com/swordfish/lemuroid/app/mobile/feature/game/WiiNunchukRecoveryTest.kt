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
                val targets = fitted.controls.values.toList() + fitted.dock.targets.values
                for ((index, target) in targets.withIndex()) {
                    assertTrue(target.inside(safe))
                    assertFalse(target.intersects(viewport))
                    assertTrue(target.width >= 48f && target.height >= 48f)
                    assertTrue(targets.drop(index + 1).none(target::intersects))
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
}
