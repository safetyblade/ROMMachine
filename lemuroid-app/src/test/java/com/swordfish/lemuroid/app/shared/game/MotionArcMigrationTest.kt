package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MotionArcMigrationTest {
    @Test
    fun quickSetupPressurePresetAppliesOnlyToUnconfiguredTouchTriggers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host = TriggerPressureSettings.Host.ARMSX2
        val store = TriggerPressureSettings(context, "quick-setup", host)
        assertTrue(store.applyTouchPreset(50))
        for (trigger in listOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)) {
            assertEquals(50, store.limit(trigger).touch)
            assertEquals(100, store.limit(trigger).physical)
        }
        assertFalse(store.applyTouchPreset(75))
        val other = TriggerPressureSettings(context, "other", host)
        val inherited = TriggerPressureSettings.Limit(72, TriggerPressureSettings.Scope.PHYSICAL)
        other.save(KeyEvent.KEYCODE_BUTTON_R2, inherited, TriggerPressureSettings.Defaults.CONSOLE)
        assertFalse(other.canOfferTouchPreset())
        assertEquals(inherited, other.limit(KeyEvent.KEYCODE_BUTTON_R2))
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val preferences = context.getSharedPreferences("cartdeck_motionarc_v1", Context.MODE_PRIVATE)

    @Test
    fun importsAcceptedSettingsOnceAndKeepsCartridgesIsolated() {
        preferences.edit()
            .putBoolean("first.enabled", true)
            .putInt("first.primary", KeyEvent.KEYCODE_BUTTON_B)
            .putInt("first.sensitivity", 78)
            .putBoolean("first.invertX", true)
            .putBoolean("first.invertY", true)
            .commit()
        val expected = MotionArcSettings.Selection(true, KeyEvent.KEYCODE_BUTTON_B, 78, invertX = true, invertY = true)
        val settings = MotionArcSettings(context)

        assertEquals(expected, settings.read("first"))
        assertTrue(preferences.contains("first.selection"))
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, preferences.getInt("first.primary", 0))

        preferences.edit().putInt("first.sensitivity", 30).commit()
        assertEquals(expected, MotionArcSettings(context).read("first"))
        assertEquals(MotionArcSettings.Selection(), settings.read("second"))
        assertFalse(preferences.contains("second.selection"))
    }

    @Test
    fun persistsOptOutWithoutChangingAcceptedActionOrLegacyRecord() {
        preferences.edit().putBoolean("first.enabled", true).commit()
        val settings = MotionArcSettings(context)
        val disabled = settings.read("first").copy(enabled = false)

        assertTrue(settings.save("first", disabled))
        assertEquals(disabled, MotionArcSettings(context).read("first"))
        assertTrue(preferences.getBoolean("first.enabled", false))
    }

    @Test
    fun dualShockPresetsAreIndependentAndUnsupportedActionsAreRejected() {
        val settings = MotionArcSettings(context)
        val capability = MotionArcCapabilityRegistry.ps1DualShock
        val shooter = MotionArcCapabilityRegistry.Preset.SHOOTER
        val racer = MotionArcCapabilityRegistry.Preset.RACER
        val profile =
            MotionArcCapabilityRegistry.NativeProfile(
                enabled = true,
                preset = racer,
                actionIds = mapOf(shooter to "ps1.r2", racer to "ps1.circle"),
                invertY = true,
            )
        val selection = MotionArcSettings.Selection().withProfile(capability, profile)
        assertTrue(settings.save("dualshock", selection))
        val restored = settings.read("dualshock")
        assertFalse(restored.enabled)
        assertEquals(profile, restored.profile(capability))
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, restored.profile(capability).action(capability).keyCode)
        assertEquals(
            KeyEvent.KEYCODE_BUTTON_R2,
            restored.profile(capability).copy(preset = shooter).action(capability).keyCode,
        )
        val unsupported = profile.copy(actionIds = mapOf(racer to "ps1.menu"))
        assertFalse(settings.save("dualshock", restored.withProfile(capability, unsupported)))
        assertEquals(restored, settings.read("dualshock"))
    }

    @Test
    fun playProfileAndPreviousPs1RecordStayIndependent() {
        val registry = MotionArcCapabilityRegistry
        val settings = MotionArcSettings(context)
        val legacyPs1 =
            """{"version":1,"enabled":false,"action":"wii.a","sensitivity":45,"invertX":false,"invertY":false,
                "ps1":{"enabled":true,"preset":"SHOOTER","actions":{"SHOOTER":"ps1.r2"}}}"""
        assertTrue(preferences.edit().putString("both.selection", legacyPs1).commit())
        val previous = settings.read("both")
        val ps1 = previous.profile(registry.ps1DualShock)
        assertTrue(ps1.enabled)
        assertEquals("ps1.r2", ps1.action(registry.ps1DualShock).id)
        val play =
            MotionArcCapabilityRegistry.NativeProfile(
                enabled = true,
                preset = MotionArcCapabilityRegistry.Preset.RACER,
                actionIds = mapOf(MotionArcCapabilityRegistry.Preset.RACER to "ps2-play.r2"),
            )
        assertTrue(settings.save("both", previous.withProfile(registry.playDualShock, play)))
        val updated = settings.read("both")
        assertEquals(ps1, updated.profile(registry.ps1DualShock))
        assertEquals(play, updated.profile(registry.playDualShock))
        assertEquals("ps2-play.r2", updated.profile(registry.playDualShock).action(registry.playDualShock).id)
    }

    @Test
    fun consolidatedSelectionOnlyUsesAProvenConsoleHostPair() {
        val registry = MotionArcCapabilityRegistry
        val active = MotionArcCapabilityRegistry.NativeProfile(enabled = true)
        val allEnabled =
            registry.nativeCapabilities.fold(MotionArcSettings.Selection(enabled = true)) { selection, capability ->
                selection.withProfile(capability, active)
            }
        for (capability in registry.nativeCapabilities) {
            assertEquals(
                ControllerType.MotionArc(capability),
                ControllerType.resolve(
                    ArcControlMode.STANDARD,
                    allEnabled,
                    capability.system,
                    capability.controller,
                    capability.host,
                ),
            )
        }
        for (host in MotionArcCapabilityRegistry.Host.entries) {
            for ((system, controller) in listOf(
                SystemID.PLAYSTATION_3 to TouchControllerID.PSX_DUALSHOCK,
                SystemID.NINTENDO_3DS to TouchControllerID.NINTENDO_3DS,
            )) {
                assertEquals(
                    ControllerType.Legacy(ArcControlMode.STANDARD),
                    ControllerType.resolve(ArcControlMode.STANDARD, allEnabled, system, controller, host),
                )
            }
        }
    }

    @Test
    fun pressureDefaultsAndLegacyCartridgesRetainPlayerIsolation() {
        val button = KeyEvent.KEYCODE_BUTTON_R2
        val host = TriggerPressureSettings.Host.XENIA
        val owner = TriggerPressureSettings(context, "first", host)
        val player = TriggerPressureSettings(context, "first", host, player = "second-player")
        owner.save(button, TriggerPressureSettings.Limit(70), TriggerPressureSettings.Defaults.PLAYER)
        owner.save(button, TriggerPressureSettings.Limit(55), TriggerPressureSettings.Defaults.CONSOLE)
        assertEquals(55, owner.limit(button).percent)
        assertEquals(100, player.limit(button).percent)
        val haku = TriggerPressureSettings(context, "first", TriggerPressureSettings.Host.HAKUX)
        assertEquals(70, haku.limit(button).percent)
        context.getSharedPreferences("cartdeck_touch_pressure", Context.MODE_PRIVATE)
            .edit().putInt("xenia.rt.first", 40).commit()
        assertEquals(40, owner.limit(button).percent)
        owner.save(button, TriggerPressureSettings.Limit(30, modifier = KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(30, owner.limit(button).percent)
        assertEquals(KeyEvent.KEYCODE_BUTTON_R1, owner.limit(button).modifier)
    }

    @Test
    fun gameplayAudioDefaultsResolveInOrderAndDoNotCrossPlayers() {
        val system = SystemID.XBOX360
        val store = GameplayAudioSettings(context)
        store.saveDefault(null, GameplayAudio(80))
        store.saveDefault(system, GameplayAudio(60))
        store.save("first", GameplayAudio(40, muted = true))
        assertEquals(GameplayAudio(40, muted = true), store.read(system, "first"))
        assertEquals(0, store.read(system, "first").effectivePercent)
        assertEquals(GameplayAudio(60), store.read(system, "second"))
        assertEquals(GameplayAudio(80), store.read(SystemID.XBOX, "second"))
        assertEquals(GameplayAudio(), GameplayAudioSettings(context, "another").read(system, "first"))
        val external = GameplayAudio(40, behaviour = GameplayAudioBehaviour.EXTERNAL_PRIORITY)
        store.save("first", external)
        assertEquals(external, store.read(system, "first"))
        assertEquals(0, store.read(system, "first").effectivePercent)
        assertEquals(GameplayAudio(60), store.read(system, "second"))
        store.save("first", null)
        assertEquals(GameplayAudio(60), store.read(system, "first"))
        store.resetDefault(system)
        assertEquals(GameplayAudio(80), store.read(system, "first"))
        store.save("first", GameplayAudio(25))
        store.resetDefault(null)
        assertEquals(GameplayAudio(), store.playerDefault())
        assertEquals(GameplayAudio(25), store.read(system, "first"))
    }

    @Test
    fun mixAndExternalPriorityNeverRequireExclusiveFocus() {
        val focus = GameplayAudioFocus(context) {}
        focus.acquire(GameplayAudioBehaviour.MIX)
        assertEquals(70, focus.effectivePercent(GameplayAudio(70)))
        focus.updateBehaviour(GameplayAudioBehaviour.EXTERNAL_PRIORITY)
        assertEquals(0, focus.effectivePercent(GameplayAudio(70)))
        focus.updateBehaviour(GameplayAudioBehaviour.MIX)
        assertEquals(70, focus.effectivePercent(GameplayAudio(70)))
        focus.release()
        assertEquals(0, focus.effectivePercent(GameplayAudio(70)))
    }
}
