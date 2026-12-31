package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuViewport
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeViewportPolicyTest {
    @Test fun everyRegisteredSystemUsesItsAvailablePortraitAperture() {
        for (system in SystemID.entries) {
            val dual = CartdeckViewportPolicy.portraitMode(system) == CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN
            for ((width, height) in listOf(945 to 1316, 1080 to 1440, 1440 to 1830, 1080 to 880)) {
                val ratio = CartdeckViewportPolicy.portraitApertureRatio(system, height / 3f)
                val aspect = if (dual)null else CartdeckViewportPolicy.aspect(ratio)
                val glass = CartdeckViewportPolicy.portraitPixels(width, height, 3f, aspect, true)
                assertTrue(glass.left >= 0 && glass.right <= width && glass.top >= 0 && glass.bottom <= height)
                if (dual) {
                    assertEquals(width - 18, glass.width)
                    assertEquals(height - 18, glass.height)
                } else {
                    assertTrue(glass.width == width - 36 || glass.height == height - 48)
                    assertEquals(glass.width.toFloat(), glass.height * requireNotNull(aspect), 1f)
                }
            }
        }
    }

    @Test fun mountedDreamcastAndNativeUseTheSameInwardOpening() {
        val dc = CartdeckViewportPolicy.aspect(CartdeckViewportPolicy.portraitApertureRatio(SystemID.DREAMCAST, 540f))
        val ps2 = NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.ARMSX2)
        for (density in listOf(1f, 2.625f, 3f, 3.5f)) {
            for ((width, height) in listOf(360 to 540, 1080 to 1440, 1391 to 623, 1536 to 2000)) {
                val ref = CartdeckViewportPolicy.portraitPixels(width, height, density, dc, true)
                assertEquals(ref, CartdeckViewportPolicy.portraitPixels(width, height, density, ps2, true))
                assertTrue(ref.left >= 0 && ref.top >= 0 && ref.right <= width && ref.bottom <= height)
                assertEquals(ref.height.toFloat(), ref.width / dc, .51f)
            }
        }
        val ref = CartdeckViewportPolicy.portraitPixels(1080, 1440, 3f, dc, true)
        assertEquals(NativeViewportPolicy.SurfacePixels(18, 24, 1062, 807), ref)
        val previous = NativeViewportPolicy.fit(1044f, 1404f, ps2, 1f)
        assertEquals(1042f, previous.width, .01f)
        assertTrue(ref.width > previous.width)
    }

    @Test fun wideAndCombinedUseReportedImageAndTouchExtents() {
        for (ratio in listOf(16f / 9f, 30f / 17f, 3f / 2f, 10f / 9f)) {
            val area = CartdeckViewportPolicy.portraitPixels(1080, 1440, 3f, ratio, true)
            assertEquals(1044, area.width)
            assertEquals(1044 / ratio, area.height.toFloat(), .5f)
            assertEquals(1080, CartdeckViewportPolicy.portraitPixels(1080, 1440, 3f, ratio, false).width)
        }
        val both = CartdeckViewportPolicy.portraitPixels(1080, 1440, 3f, 8f / 9f, true, true)
        assertEquals(1062, both.width)
        val centre = WiiuViewport.pointer(both.width / 2f, both.height / 2f, both.width, both.height, 8f / 9f)
        assertTrue(centre.inside)
        assertEquals(0, centre.x)
        assertEquals(0, centre.y)
    }

    @Test fun dualCoresOwnTheEntireMeasuredPair() {
        val area = CartdeckViewportPolicy.portraitPixels(1080, 1440, 3f, null, true)
        assertEquals(NativeViewportPolicy.SurfacePixels(9, 9, 1071, 1431), area)
        val glass =
            com.swordfish.lemuroid.app.shared.game.DualGlass(
                false,
                false,
                area.width.toFloat(),
                area.height.toFloat(),
                true,
            )
        for (three in listOf(false, true)) {
            assertFalse(glass.sideBySide(three, "Auto", true))
            assertTrue(glass.sideBySide(three, "Side-by-side", true))
            assertFalse(glass.sideBySide(three, "Stacked", true))
        }
    }

    @Test
    fun allNativeHostsHaveConservativeAspectProfiles() {
        assertEquals(4f / 3f, NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.XBOX), 0.001f)
        assertEquals(16f / 9f, NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.XBOX360), 0.001f)
        assertEquals(4f / 3f, NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.ARMSX2), 0.001f)
        assertEquals(16f / 9f, NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.CEMU), 0.001f)
        assertEquals(16f / 9f, NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.PS3), 0.001f)
        assertEquals("16:9", NativeViewportPolicy.portraitApertureRatio(NativeViewportPolicy.Host.PS3))
        assertEquals("4:3", NativeViewportPolicy.portraitApertureRatio(NativeViewportPolicy.Host.XBOX))
        assertEquals("4:3", NativeViewportPolicy.portraitApertureRatio(NativeViewportPolicy.Host.ARMSX2))
        assertEquals("16:9", NativeViewportPolicy.portraitApertureRatio(NativeViewportPolicy.Host.XBOX360))
        assertEquals("16:9", NativeViewportPolicy.portraitApertureRatio(NativeViewportPolicy.Host.CEMU))
    }

    @Test
    fun xboxPortraitFitsInsideMeasuredGlassWithoutStretching() {
        val rect = NativeViewportPolicy.fit(360f, 600f, 4f / 3f, 1f)
        assertEquals(358f, rect.width, 0.001f)
        assertEquals(268.5f, rect.height, 0.01f)
        assertEquals(1f, rect.left, 0.001f)
        assertTrue(rect.top > 1f)
        assertEquals(4f / 3f, rect.width / rect.height, 0.001f)
    }

    @Test
    fun nativeLandscapeUsesFullSafeWidthWithoutSourceCropping() {
        val rect = NativeViewportPolicy.fit(1600f, 900f, 16f / 9f, 1f)
        assertEquals(1596.44f, rect.width, 0.1f)
        assertEquals(898f, rect.height, 0.01f)
        assertEquals(16f / 9f, rect.width / rect.height, 0.001f)
        assertTrue(rect.left >= 1f)
        assertTrue(rect.right <= 1599f)
    }

    @Test
    fun tallPhoneAndTvSafeAreasRemainInsideTheWindow() {
        val tall = NativeViewportPolicy.fit(393f, 852f, 16f / 9f, 1f)
        assertEquals(391f, tall.width, 0.01f)
        assertTrue(tall.top > 300f)
        // The TV overlay has already deducted its 32dp per-side overscan
        // and safeDrawing insets before presenting this measured inner rect.
        val tv = NativeViewportPolicy.fit(1856f, 1016f, 16f / 9f, 1f)
        assertTrue(tv.width <= 1856f)
        assertTrue(tv.height <= 1016f)
        assertTrue(tv.left >= 0f && tv.top >= 0f)
    }

    @Test
    fun invalidDimensionsNeverProduceANativeSurface() {
        val zero = NativeViewportPolicy.FittedRect(0f, 0f, 0f, 0f)
        assertEquals(zero, NativeViewportPolicy.fit(0f, 1080f, 16f / 9f))
        assertEquals(zero, NativeViewportPolicy.fit(Float.NaN, 1080f, 16f / 9f))
        assertEquals(zero, NativeViewportPolicy.fit(1920f, Float.POSITIVE_INFINITY, 16f / 9f))
        assertEquals(zero, NativeViewportPolicy.fit(1920f, 1080f, -1f))
        assertEquals(zero, NativeViewportPolicy.fit(1920f, 1080f, 16f / 9f, Float.NaN))
    }

    @Test
    fun bothNativeDisplayPathsRoundFractionalBoundsInward() {
        assertEquals(
            NativeViewportPolicy.SurfacePixels(11, 31, 289, 209),
            NativeViewportPolicy.inwardPixels(10.2f, 30.8f, 289.9f, 209.7f),
        )
        assertEquals(
            NativeViewportPolicy.SurfacePixels(10, 30, 290, 210),
            NativeViewportPolicy.inwardPixels(10f, 30f, 290f, 210f),
        )
        // Measured content narrower than a raster pixel cannot escape glass.
        assertNull(NativeViewportPolicy.inwardPixels(10.2f, 20f, 10.8f, 50f))
        assertNull(NativeViewportPolicy.inwardPixels(Float.NaN, 0f, 20f, 30f))
        assertNull(NativeViewportPolicy.inwardPixels(20f, 20f, 10f, 30f))
    }

    @Test
    fun dsLayoutAndWiiuTouchCoordinateContractArePreserved() {
        assertEquals(
            CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN,
            CartdeckViewportPolicy.portraitMode(SystemID.NDS),
        )
        assertEquals(
            CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN,
            CartdeckViewportPolicy.portraitMode(SystemID.NINTENDO_3DS),
        )
        val center = WiiuViewport.pointer(960f, 540f, 1920, 1080, 16f / 9f)
        assertTrue(center.inside)
        assertTrue(center.x in -1..1 && center.y in -1..1)
        // 4:3 games in a 16:9 Cemu surface still reject touches in the bars.
        val outside = WiiuViewport.pointer(30f, 540f, 1920, 1080, 4f / 3f)
        assertFalse(outside.inside)
        assertTrue(WiiuViewport.pointer(960f, 540f, 1920, 1080, 4f / 3f).inside)
    }
}
