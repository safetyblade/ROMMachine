package com.swordfish.lemuroid.app.mobile.feature.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcDualEntryLayoutTest {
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
