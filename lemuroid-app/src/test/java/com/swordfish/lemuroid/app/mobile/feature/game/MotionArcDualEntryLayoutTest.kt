package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcDualEntryLayoutTest {
    @Test
    fun compactLandscapeBudgetPreservesBothThumbZonesAndRail() {
        // Hardware and Minimal share this no-overlay control allocation; shell paint is independent.
        for ((width, height) in listOf(600 to 320, 740 to 360, 852 to 393)) {
            val insets = landscapeHardwareInsets(width.dp, height.dp)
            val side = GameScreenLayout.motionArcLandscapeSideWidth(width.dp, height.dp).value
            val glassLeft = side + insets.sideInset.value + insets.screenHorizontal.value
            val safe = PivotArcBounds(8f, 8f, width - 8f, height - 8f)
            val glass = PivotArcBounds(glassLeft, 25f, width - glassLeft, height - 66f)
            checkFit(MotionArcDualEntryLayout.fit(safe, glass, true), glass)
        }
    }

    @Test
    fun portraitFitsCompactPhoneWithAllNativeActions() {
        val safe = PivotArcBounds(8f, 8f, 352f, 792f)
        val glass = PivotArcBounds(8f, 88f, 352f, 458f)
        checkFit(MotionArcDualEntryLayout.fit(safe, glass, false), glass)
    }

    @Test
    fun landscapeFitsSeparateThumbZonesAndUtilityRail() {
        val safe = PivotArcBounds(8f, 8f, 792f, 352f)
        val glass = PivotArcBounds(124f, 8f, 676f, 294f)
        checkFit(MotionArcDualEntryLayout.fit(safe, glass, true), glass)
    }

    @Test
    fun insufficientSpaceDoesNotSilentlyShrinkOrCoverGlass() {
        val safe = PivotArcBounds(8f, 8f, 328f, 700f)
        val glass = PivotArcBounds(8f, 80f, 328f, 460f)
        assertNull(MotionArcDualEntryLayout.fit(safe, glass, false))
    }

    @Test
    fun dualShockKeepsNativeSeatsAndFitsBothCoupledSides() {
        val native = setOf("D", "A", "B", "X", "Y", "L", "R", "L2", "R2", "L3", "R3", "Select", "Start", "Menu")
        for (stick in Stick.entries) {
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) {
                        PivotArcBounds(8f, 8f, 732f, 352f)
                    } else {
                        PivotArcBounds(8f, 8f, 352f, 792f)
                    }
                val glass =
                    if (landscape) {
                        PivotArcBounds(166f, 20f, 574f, 294f)
                    } else {
                        PivotArcBounds(8f, 88f, 352f, 458f)
                    }
                for (system in listOf(SystemID.PSX, SystemID.PLAYSTATION_2)) {
                    val definition = MotionArcDualEntryLayout.dualShock(landscape, stick, system)
                    val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                    val otherStick = if (stick == Stick.LEFT) "AnalogR" else "AnalogL"
                    assertEquals(native + setOf(otherStick, "AimEntry", "ActionEntry"), fit.bounds.keys)
                    assertTrue(fit.bounds.values.none { it.intersects(glass) })
                    assertTrue(fit.bounds.values.all { it.width >= 48f && it.height >= 48f })
                }
            }
        }
    }

    @Test
    fun gameCubeKeepsSoftAndFullTriggersAndItsCStickForBothPresetSides() {
        val seatIds = motionArcGameCubeSeats.seats.map { it.id }.toSet()
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R2, motionArcGameCubeSeats.seat("R")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_THUMBR, motionArcGameCubeSeats.seat("HalfR")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R1, motionArcGameCubeSeats.seat("Z")?.keyCode)
        assertEquals(null, motionArcGameCubeSeats.seat("R3"))
        for (stick in Stick.entries) {
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) {
                        PivotArcBounds(8f, 8f, 732f, 352f)
                    } else {
                        PivotArcBounds(8f, 8f, 352f, 792f)
                    }
                val glass =
                    if (landscape) {
                        PivotArcBounds(166f, 20f, 574f, 294f)
                    } else {
                        PivotArcBounds(8f, 88f, 352f, 458f)
                    }
                val definition = MotionArcDualEntryLayout.native(landscape, stick, SystemID.GAMECUBE)
                val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                val replaced = if (stick == Stick.LEFT) "AnalogL" else "AnalogR"
                assertEquals(seatIds - replaced + setOf("AimEntry", "ActionEntry"), fit.bounds.keys)
                assertTrue(fit.bounds.values.none { it.intersects(glass) })
                assertTrue(fit.bounds.values.all { it.width >= 48f && it.height >= 48f })
            }
        }
    }

    @Test
    fun wiiClassicKeepsHomePlusMinusAndBothShoulderPairs() {
        val seats = motionArcWiiClassicSeats
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R1, seats.seat("R")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R2, seats.seat("R2")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_THUMBR, seats.seat("Home")?.keyCode)
        val nativeIds = seats.seats.map { it.id }.toSet()
        for (stick in Stick.entries) {
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) {
                        PivotArcBounds(8f, 8f, 732f, 352f)
                    } else {
                        PivotArcBounds(8f, 8f, 352f, 792f)
                    }
                val glass =
                    if (landscape) {
                        PivotArcBounds(166f, 20f, 574f, 294f)
                    } else {
                        PivotArcBounds(8f, 88f, 352f, 458f)
                    }
                val definition = MotionArcDualEntryLayout.native(landscape, stick, SystemID.WII)
                val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                val replaced = if (stick == Stick.LEFT) "AnalogL" else "AnalogR"
                assertEquals(nativeIds - replaced + setOf("AimEntry", "ActionEntry"), fit.bounds.keys)
                assertTrue(fit.bounds.values.none { it.intersects(glass) })
                assertTrue(fit.bounds.values.all { it.width >= 48f && it.height >= 48f })
            }
        }
    }

    @Test
    fun xboxPreservesBlackWhiteAndClicksInBothOrientations() {
        val seats = motionArcXboxSeats
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R1, seats.seat("R")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_L1, seats.seat("L")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_THUMBL, seats.seat("LS")?.keyCode)
        for (stick in Stick.entries) {
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) {
                        PivotArcBounds(8f, 8f, 732f, 352f)
                    } else {
                        PivotArcBounds(8f, 8f, 352f, 792f)
                    }
                val glass =
                    if (landscape) {
                        PivotArcBounds(166f, 20f, 574f, 294f)
                    } else {
                        PivotArcBounds(8f, 88f, 352f, 458f)
                    }
                val definition = MotionArcDualEntryLayout.native(landscape, stick, SystemID.XBOX)
                val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                val replaced = if (stick == Stick.LEFT) "AnalogL" else "AnalogR"
                val expected = seats.seats.map { it.id }.toSet() - replaced + setOf("AimEntry", "ActionEntry")
                assertEquals(expected, fit.bounds.keys)
                assertTrue(fit.bounds.values.none { it.intersects(glass) })
            }
        }
    }

    @Test
    fun xeniaKeepsItsNativeBumpersTriggersAndThumbClicks() {
        val seats = motionArcXeniaSeats
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R1, seats.seat("R")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R2, seats.seat("R2")?.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_THUMBR, seats.seat("RS")?.keyCode)
        for (side in Stick.entries) {
            for (landscape in listOf(false, true)) {
                val safe =
                    if (landscape) {
                        PivotArcBounds(8f, 8f, 732f, 352f)
                    } else {
                        PivotArcBounds(8f, 8f, 352f, 792f)
                    }
                val glass =
                    if (landscape) {
                        PivotArcBounds(166f, 20f, 574f, 294f)
                    } else {
                        PivotArcBounds(8f, 88f, 352f, 458f)
                    }
                val definition = MotionArcDualEntryLayout.native(landscape, side, SystemID.XBOX360)
                val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                val replaced = if (side == Stick.LEFT) "AnalogL" else "AnalogR"
                val expected = seats.seats.map { it.id }.toSet() - replaced + setOf("AimEntry", "ActionEntry")
                assertEquals(expected, fit.bounds.keys)
                assertTrue(fit.bounds.values.none { it.intersects(glass) })
            }
        }
    }

    @Test
    fun cemuGamePadAndProKeepDistinctUtilitiesOutsideTheViewport() {
        for (pro in listOf(false, true)) {
            val seats = if (pro) motionArcCemuProSeats else motionArcCemuGamePadSeats
            assertEquals(!pro, seats.seat("Screen") != null)
            assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_R1, seats.seat("R2")?.keyCode)
            assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_THUMBR, seats.seat("RS")?.keyCode)
            for (side in Stick.entries) {
                for (landscape in listOf(false, true)) {
                    val safe =
                        if (landscape) PivotArcBounds(8f, 8f, 732f, 352f) else PivotArcBounds(8f, 8f, 352f, 792f)
                    val glass =
                        if (landscape) PivotArcBounds(166f, 20f, 574f, 294f) else PivotArcBounds(8f, 88f, 352f, 458f)
                    val definition = MotionArcDualEntryLayout.native(landscape, side, SystemID.WII_U, pro)
                    val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, glass, landscape, definition))
                    val replaced = if (side == Stick.LEFT) "AnalogL" else "AnalogR"
                    val expected = seats.seats.map { it.id }.toSet() - replaced + setOf("AimEntry", "ActionEntry")
                    assertEquals(expected, fit.bounds.keys)
                    assertTrue(fit.bounds.values.none { it.intersects(glass) })
                }
            }
        }
    }

    private fun checkFit(
        candidate: LockedControllerGeometry.Fit?,
        glass: PivotArcBounds,
    ) {
        assertNotNull(candidate)
        val fit = checkNotNull(candidate)
        val expected =
            WiiNunchukLockedDefinitions.digitalBindings.keys +
                setOf("D", "AnalogL", "AimEntry", "ActionEntry")
        assertEquals(expected, fit.bounds.keys)
        assertEquals(fit.bounds.getValue("AimEntry").width, fit.bounds.getValue("ActionEntry").width)
        assertTrue(fit.bounds.values.all { it.width >= 48f && it.height >= 48f })
        assertTrue(fit.bounds.values.none { it.intersects(glass) })
        val targets = fit.bounds.values.toList()
        assertTrue(targets.indices.all { index -> targets.drop(index + 1).none(targets[index]::intersects) })
    }
}
