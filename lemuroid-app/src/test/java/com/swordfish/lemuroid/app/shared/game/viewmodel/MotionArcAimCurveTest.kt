package com.swordfish.lemuroid.app.shared.game.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class MotionArcAimCurveTest {
    @Test
    fun balancedTouchEngagesEarlierWithoutIncreasingMaximumVelocity() {
        assertEquals(0f to 0f, MotionArcAimCurve.shapeTouch(0.05f, 0.05f, 45))
        val old = MotionArcAimCurve.shape(0.25f, 0f, 45).first
        val revised = MotionArcAimCurve.shapeTouch(0.25f, 0f, 45).first
        assertTrue(revised > old && revised < 0.04f)
        assertEquals(0.45f, MotionArcAimCurve.shapeTouch(1f, 0f, 45).first, 0.0001f)
        assertEquals(MotionArcAimCurve.shape(0.25f, 0f, 25), MotionArcAimCurve.shapeTouch(0.25f, 0f, 25))
    }

    @Test
    fun slightContactAndInvalidInputStopWithoutDrift() {
        assertEquals(0f to 0f, MotionArcAimCurve.shape(0.05f, 0.05f, 45))
        assertEquals(0f to 0f, MotionArcAimCurve.shape(Float.NaN, 0f, 45))
        assertEquals(0f to 0f, MotionArcAimCurve.shape(0f, 0f, 45))
    }

    @Test
    fun smallMovementIsPreciseAndFullTravelUsesChosenSpeed() {
        val fine = MotionArcAimCurve.shape(0.25f, 0f, 45).first
        assertTrue(fine in 0f..0.01f)
        assertEquals(0.45f, MotionArcAimCurve.shape(1f, 0f, 45).first, 0.0001f)
        assertEquals(0.25f, MotionArcAimCurve.shape(1f, 0f, 25).first, 0.0001f)
    }

    @Test
    fun diagonalIsRadiallyCappedAndPreservesHeading() {
        val (x, y) = MotionArcAimCurve.shape(1f, -1f, 45)
        assertEquals(x, -y, 0.0001f)
        assertEquals(0.45f, sqrt(x * x + y * y), 0.0001f)
    }
}
