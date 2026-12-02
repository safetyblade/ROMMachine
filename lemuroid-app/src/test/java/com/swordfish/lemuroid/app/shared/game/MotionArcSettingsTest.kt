package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.shared.input.MotionArcGamepadPreset
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcSettingsTest {
    @Test
    fun solutionIsExplicitlyOptInAndScopedToNunchuk() {
        val standard = MotionArcSettings.Selection()
        val motion = standard.copy(enabled = true)
        assertFalse(standard.active(SystemID.WII, TouchControllerID.WII_NUNCHUK))
        assertTrue(motion.active(SystemID.WII, TouchControllerID.WII_NUNCHUK))
        assertFalse(motion.active(SystemID.WII, TouchControllerID.WII_CLASSIC))
        assertFalse(motion.active(SystemID.WII, TouchControllerID.WII_SIDEWAYS))
        assertFalse(motion.active(SystemID.WII_U, TouchControllerID.WII_NUNCHUK))
        assertFalse(motion.active(SystemID.WII, null))
    }

    @Test
    fun productTypeResolvesOnlyForTheSupportedHostAndRestoresTheLegacyMode() {
        val original = ArcControlMode.PIVOTARC
        val selected = MotionArcSettings.Selection(enabled = true)
        val host = MotionArcCapabilityRegistry.Host.DOLPHIN_LIBRETRO
        val nunchuk = TouchControllerID.WII_NUNCHUK
        val classic = TouchControllerID.WII_CLASSIC

        assertEquals(
            ControllerType.MotionArc(MotionArcCapabilityRegistry.wiiRelativePointer),
            ControllerType.resolve(original, selected, SystemID.WII, nunchuk, host),
        )
        val expected = ControllerType.Legacy(original)
        assertEquals(
            expected,
            ControllerType.resolve(ArcControlMode.PIVOTARC_GRIPARC, selected, SystemID.WII, nunchuk, null),
        )
        assertEquals(expected, ControllerType.resolve(original, selected, SystemID.WII, nunchuk, null))
        assertEquals(expected, ControllerType.resolve(original, selected, SystemID.WII, classic, host))
        assertEquals(
            expected,
            ControllerType.resolve(original, selected.copy(enabled = false), SystemID.WII, nunchuk, host),
        )
    }

    @Test
    fun gamepadPrimarySwapsWithoutLosingOtherActionOrHostMenu() {
        val a = KeyEvent.KEYCODE_BUTTON_A
        val b = KeyEvent.KEYCODE_BUTTON_B
        val r2 = KeyEvent.KEYCODE_BUTTON_R2
        val mode = KeyEvent.KEYCODE_BUTTON_MODE
        assertEquals(a, MotionArcGamepadPreset.target(r2, r2, a))
        assertEquals(b, MotionArcGamepadPreset.target(a, a, a))
        assertEquals(b, MotionArcGamepadPreset.target(r2, r2, b))
        assertEquals(a, MotionArcGamepadPreset.target(a, a, b))
        assertEquals(mode, MotionArcGamepadPreset.target(r2, mode, a))
    }
}
