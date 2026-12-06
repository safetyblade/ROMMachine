package com.swordfish.lemuroid.app.mobile.feature.game

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartVisualScreenScaleTest {
    private val bounds = CartdeckViewportPolicy.NormalizedRect(0f, 0f, 1f, 1f)

    @Test
    fun fitPreservesBounds() {
        assertEquals(bounds, CartdeckViewportPolicy.scaledAperture(bounds, 100, "center"))
        assertEquals(bounds, CartdeckViewportPolicy.scaledAperture(bounds, 200, "center"))
    }

    @Test
    fun compactFitsWithoutCropping() {
        val result = CartdeckViewportPolicy.scaledAperture(bounds, 75, "center")
        assertEquals(0.125f, result.left, 0.0001f)
        assertEquals(0.875f, result.right, 0.0001f)
        assertEquals(0.125f, result.top, 0.0001f)
        assertEquals(0.875f, result.bottom, 0.0001f)
    }

    @Test
    fun alignmentKeepsScaledFrameInsideBounds() {
        assertEquals(0f, CartdeckViewportPolicy.scaledAperture(bounds, 75, "top").top, 0.0001f)
        assertEquals(1f, CartdeckViewportPolicy.scaledAperture(bounds, 75, "bottom").bottom, 0.0001f)
    }
}
