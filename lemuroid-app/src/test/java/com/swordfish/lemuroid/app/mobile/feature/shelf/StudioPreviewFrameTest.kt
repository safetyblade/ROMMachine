package com.swordfish.lemuroid.app.mobile.feature.shelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioPreviewFrameTest {
    @Test
    fun portraitFrameFitsWithinHostWithoutStretching() {
        val scale = studioPreviewScale(320f, 360f, 393f, 852f)
        assertEquals(360f, 852f * scale, 0.01f)
        assertTrue(393f * scale <= 320f)
    }

    @Test
    fun landscapeFrameUsesAvailableWidthWithoutOverflow() {
        val scale = studioPreviewScale(320f, 216f, 740f, 360f)
        assertEquals(320f, 740f * scale, 0.01f)
        assertTrue(360f * scale <= 216f)
    }

    @Test
    fun noSpaceDoesNotForceAnOversizedFrame() {
        assertEquals(0f, studioPreviewScale(0f, 216f, 740f, 360f), 0f)
    }
}
