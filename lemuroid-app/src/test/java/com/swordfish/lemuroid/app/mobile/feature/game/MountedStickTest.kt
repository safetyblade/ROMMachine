package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.swordfish.lemuroid.app.shared.game.viewmodel.MountedAxis
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MountedStickTest {
    @Test fun usesOnlyAvailablePanelAndSkipsFullHeightOrSmallGaps() {
        for (scale in listOf(1f, 2f, 3.5f)) {
            val root = Rect(12f, 38f, 12f + 390f * scale, 38f + 510f * scale)
            val screen = root.copy(bottom = root.top + 220f * scale)
            val stick = checkNotNull(mountedStickArea(root, screen, scale))
            assertTrue(stick.top > screen.bottom && stick.bottom < root.bottom)
            assertTrue(stick.left > root.left && stick.right < root.center.x)
            assertEquals(stick.width, stick.height, 0.001f)
            assertNull(mountedStickArea(root, root, scale))
            assertNull(mountedStickArea(root, root.copy(bottom = root.bottom - 50 * scale), scale))
        }
    }

    @Test fun rotatesContinuouslyAndRetainsPartialTravel() {
        assertEquals(Offset.Zero, stickVector(Offset.Zero, 20f))
        assertEquals(Offset(.5f, 0f), stickVector(Offset(10f, 0f), 20f))
        for (degree in 0..360) {
            val radians = Math.toRadians(degree.toDouble())
            val x = cos(radians).toFloat()
            val y = sin(radians).toFloat()
            val point = stickVector(Offset(100 * x, 100 * y), 20f)
            assertEquals(x, point.x, .0001f)
            assertEquals(y, point.y, .0001f)
        }
    }

    @Test fun onlyProfilesWithLeftStickQualify() {
        assertTrue(supportsMountedStick(TouchControllerID.PSP))
        assertTrue(supportsMountedStick(TouchControllerID.GAMECUBE))
        assertTrue(supportsMountedStick(TouchControllerID.PSX_DUALSHOCK))
        assertTrue(supportsMountedStick(TouchControllerID.DREAMCAST))
        assertFalse(supportsMountedStick(TouchControllerID.MELONDS))
        assertFalse(supportsMountedStick(TouchControllerID.NES))
        assertFalse(supportsMountedStick(null))
    }

    @Test fun releaseRestoresCurrentPhysicalDirectionAndPauseClearsBoth() {
        val axis = MountedAxis()
        assertTrue(axis.accept(0f, 1f))
        assertEquals(Offset(1f, 0f), axis.touch(Offset(1f, 0f)))
        assertFalse(axis.accept(-1f, 0f))
        assertEquals(Offset(-1f, 0f), axis.touch(null))
        axis.touch(Offset(1f, 0f))
        assertFalse(axis.accept(0f, 0f))
        assertEquals(Offset.Zero, axis.touch(null))
        assertTrue(axis.accept(1f, 0f))
        axis.touch(Offset.Zero)
        assertTrue(axis.reset())
        assertEquals(Offset.Zero, axis.touch(null))
    }
}
