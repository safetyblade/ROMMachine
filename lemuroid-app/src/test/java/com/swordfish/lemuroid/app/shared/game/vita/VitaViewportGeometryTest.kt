package com.swordfish.lemuroid.app.shared.game.vita

import com.swordfish.lemuroid.app.shared.game.vita.VitaViewportGeometry.Pixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VitaViewportGeometryTest {
    @Test
    fun rootAndParentOffsetsAreAppliedExactlyOnce() {
        val allocation =
            checkNotNull(
                VitaViewportGeometry.allocate(
                    Pixels(60, 110, 960, 616),
                    40,
                    80,
                    20,
                    50,
                    1100,
                    2300,
                    3f,
                ),
            )
        assertEquals(Pixels(80, 140, 980, 646), allocation.aperture)
        assertEquals(allocation.guest, allocation.front)
        assertTrue(allocation.aperture.contains(allocation.guest))
        assertTrue(allocation.aperture.bottom < allocation.rear.top)
        assertEquals(892, allocation.guest.width)
        assertTrue(Pixels(0, 0, 1100, 2300).contains(allocation.rear))
        assertTrue(allocation.guest.bottom < allocation.rear.top)
        assertEquals(960f / 544f, allocation.guest.width.toFloat() / allocation.guest.height, .01f)
    }

    @Test
    fun portraitLandscapeAndCompactGlassesKeepIndependentTouchRegions() {
        val apertures =
            listOf(
                Pixels(24, 90, 369, 284),
                Pixels(220, 25, 624, 252),
                Pixels(20, 55, 300, 212),
                Pixels(140, 20, 468, 204),
            )
        for (glass in apertures) {
            val allocation =
                checkNotNull(
                    VitaViewportGeometry.allocate(glass, 0, 0, 0, 0, 1000, 1000, 1f),
                )
            assertEquals(allocation.front, allocation.guest)
            assertTrue(glass.contains(allocation.guest))
            assertTrue(glass.bottom < allocation.rear.top)
            assertTrue(Pixels(0, 0, 1000, 1000).contains(allocation.rear))
            assertTrue(allocation.guest.height >= glass.height - 1)
            assertTrue(allocation.guest.bottom <= allocation.rear.top - 4)
            assertEquals(960f / 544f, allocation.guest.width.toFloat() / allocation.guest.height, .03f)
        }
    }

    @Test
    fun staleOrEmptyAperturesCannotActivateTouch() {
        assertNull(VitaViewportGeometry.allocate(Pixels(0, 0, 200, 120), 0, 0, 0, 0, 500, 130, 1f))
        assertNull(VitaViewportGeometry.allocate(Pixels(20, 20, 200, 120), 0, 0, 50, 0, 500, 500, 1f))
        assertNull(VitaViewportGeometry.allocate(Pixels(20, 20, 200, 120), 0, 0, 0, 0, 190, 500, 1f))
        assertNull(VitaViewportGeometry.allocate(Pixels(0, 0, 200, 0), 0, 0, 0, 0, 500, 500, 1f))
        assertNull(VitaViewportGeometry.allocate(Pixels(0, 0, 200, 120), 0, 0, 0, 0, 500, 500, Float.NaN))
    }

    @Test
    fun touchStartsInsideLocalSurfaceAndExistingDragClampsToItsEdges() {
        assertEquals(
            VitaViewportGeometry.Contact(.5f, .5f),
            VitaViewportGeometry.contact(90f, 24f, 180, 48, true),
        )
        assertEquals(
            VitaViewportGeometry.Contact(.5f, .5f),
            VitaViewportGeometry.contact(480f, 272f, 960, 544, true),
        )
        assertNull(VitaViewportGeometry.contact(180f, 0f, 180, 48, true))
        assertNull(VitaViewportGeometry.contact(-1f, 0f, 180, 48, true))
        assertNull(VitaViewportGeometry.contact(0f, 48f, 180, 48, true))
        assertNull(VitaViewportGeometry.contact(Float.NaN, 0f, 180, 48, false))
        assertNull(VitaViewportGeometry.contact(0f, 0f, 0, 48, false))
        assertEquals(
            VitaViewportGeometry.Contact(0f, 1f),
            VitaViewportGeometry.contact(-9f, 70f, 180, 48, false),
        )
    }
}
