package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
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
}
