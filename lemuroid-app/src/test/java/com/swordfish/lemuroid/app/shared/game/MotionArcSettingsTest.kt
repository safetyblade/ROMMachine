package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.input.MotionArcGamepadPreset
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcSettingsTest {
    @Test
    fun settingsNativeHostMatchesVerifiedGameplayRoutes() {
        val host = MotionArcCapabilityRegistry::nativeHost
        assertEquals(MotionArcCapabilityRegistry.Host.HAKUX, host(NativeEngineRegistry.Host.HAKUX_SDL3, false))
        assertEquals(MotionArcCapabilityRegistry.Host.ARMSX2, host(NativeEngineRegistry.Host.ARMSX2_ANDROID, false))
        assertEquals(MotionArcCapabilityRegistry.Host.XENIA, host(NativeEngineRegistry.Host.XENIA_ANDROID, false))
        assertEquals(MotionArcCapabilityRegistry.Host.CEMU_GAMEPAD, host(NativeEngineRegistry.Host.CEMU_VULKAN, false))
        assertEquals(MotionArcCapabilityRegistry.Host.CEMU_PRO, host(NativeEngineRegistry.Host.CEMU_VULKAN, true))
        assertEquals(null, host(NativeEngineRegistry.Host.ARMSX3_ANDROID, false))
        assertEquals(null, host(null, false))
    }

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
    fun ps1ProfilesRequireDualShockAndAConfirmedLibretroRoute() {
        val profile = MotionArcCapabilityRegistry.NativeProfile(enabled = true)
        val saved = MotionArcSettings.Selection().withProfile(MotionArcCapabilityRegistry.ps1DualShock, profile)
        val legacy = ArcControlMode.STANDARD_GRIPARC
        for (core in listOf(CoreID.PCSX_REARMED, CoreID.PCSX_REARMED_MODERN)) {
            val host = MotionArcCapabilityRegistry.libretroHost(core)
            assertEquals(
                ControllerType.MotionArc(MotionArcCapabilityRegistry.ps1DualShock),
                ControllerType.resolve(legacy, saved, SystemID.PSX, TouchControllerID.PSX_DUALSHOCK, host),
            )
            assertEquals(
                ControllerType.Legacy(legacy),
                ControllerType.resolve(legacy, saved, SystemID.PSX, TouchControllerID.PSX, host),
            )
        }
        assertEquals(
            ControllerType.Legacy(legacy),
            ControllerType.resolve(legacy, saved, SystemID.PSX, TouchControllerID.PSX_DUALSHOCK, null),
        )
    }

    @Test
    fun playProfileRequiresThePlayLibretroHost() {
        val capability = MotionArcCapabilityRegistry.playDualShock
        val profile = MotionArcCapabilityRegistry.NativeProfile(enabled = true)
        val selection = MotionArcSettings.Selection().withProfile(capability, profile)
        val native = TouchControllerID.PSX_DUALSHOCK
        val host = MotionArcCapabilityRegistry.libretroHost(CoreID.PLAY_MODERN)
        val legacy = ArcControlMode.STANDARD
        assertEquals(
            ControllerType.MotionArc(capability),
            ControllerType.resolve(legacy, selection, SystemID.PLAYSTATION_2, native, host),
        )
        assertEquals(
            ControllerType.Legacy(legacy),
            ControllerType.resolve(legacy, selection, SystemID.PLAYSTATION_2, native, null),
        )
        assertEquals(KeyEvent.KEYCODE_BUTTON_R1, profile.action(capability).keyCode)
        assertEquals(
            KeyEvent.KEYCODE_BUTTON_B,
            profile.copy(preset = MotionArcCapabilityRegistry.Preset.RACER).action(capability).keyCode,
        )
    }

    @Test
    fun dolphinGameCubeProfileDoesNotEnableWiiRelativeInput() {
        val capability = MotionArcCapabilityRegistry.gameCube
        val profile = MotionArcCapabilityRegistry.NativeProfile(enabled = true)
        val selected = MotionArcSettings.Selection(enabled = true).withProfile(capability, profile)
        val host = MotionArcCapabilityRegistry.libretroHost(CoreID.DOLPHIN_MODERN)
        val controller = TouchControllerID.GAMECUBE
        assertFalse(selected.active(SystemID.GAMECUBE, controller))
        assertEquals(
            ControllerType.MotionArc(capability),
            ControllerType.resolve(ArcControlMode.STANDARD, selected, SystemID.GAMECUBE, controller, host),
        )
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, profile.action(capability).keyCode)
        assertEquals(
            KeyEvent.KEYCODE_BUTTON_A,
            profile.copy(preset = MotionArcCapabilityRegistry.Preset.RACER).action(capability).keyCode,
        )
    }

    @Test
    fun classicProfileKeepsNunchukRelativeIrAndOtherWiiControllersSeparate() {
        val capability = MotionArcCapabilityRegistry.wiiClassic
        val profile = MotionArcCapabilityRegistry.NativeProfile(enabled = true)
        val selection = MotionArcSettings.Selection().withProfile(capability, profile)
        val host = MotionArcCapabilityRegistry.Host.DOLPHIN_LIBRETRO
        val classic = TouchControllerID.WII_CLASSIC
        val legacy = ArcControlMode.STANDARD
        assertFalse(selection.copy(enabled = true).active(SystemID.WII, classic))
        assertEquals(
            ControllerType.MotionArc(capability),
            ControllerType.resolve(legacy, selection, SystemID.WII, classic, host),
        )
        assertEquals(
            ControllerType.Legacy(legacy),
            ControllerType.resolve(legacy, selection, SystemID.WII, TouchControllerID.WII_NUNCHUK, host),
        )
        assertEquals(
            ControllerType.Legacy(legacy),
            ControllerType.resolve(legacy, selection, SystemID.WII, TouchControllerID.WII_SIDEWAYS, host),
        )
        assertEquals(KeyEvent.KEYCODE_BUTTON_R1, profile.action(capability).keyCode)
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
