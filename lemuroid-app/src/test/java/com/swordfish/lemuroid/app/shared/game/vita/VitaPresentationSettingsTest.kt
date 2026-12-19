package com.swordfish.lemuroid.app.shared.game.vita

import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class VitaPresentationSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun profileAndCartridgeOpacityArePersistedWithoutChangingOtherProfiles() {
        val profileA = folder.newFolder("player-a")
        val profileB = folder.newFolder("player-b")
        val first = VitaPresentationSettings(DisplaySettingsStore(profileA)) { 80 }
        val second = VitaPresentationSettings(DisplaySettingsStore(profileB))
        assertEquals(80, first.readOpacity("game-a"))
        assertTrue(first.saveOpacity(null, 60))
        assertEquals(60, first.readOpacity("game-b"))
        assertTrue(first.saveOpacity("game-a", 40))
        assertEquals(40, VitaPresentationSettings(DisplaySettingsStore(profileA)).readOpacity("game-a"))
        assertEquals(60, first.readOpacity("game-b"))
        assertEquals(100, second.readOpacity("game-a"))
        assertFalse(first.saveOpacity("game-a", 0))
        assertEquals(40, first.readOpacity("game-a"))
    }

    @Test
    fun existingOpacityLevelsRemainReadableAndCycleSafely() {
        assertEquals(100, VitaPresentationSettings.normalize(200))
        assertEquals(40, VitaPresentationSettings.normalize(-1))
        assertEquals(80, VitaPresentationSettings.nextOpacity(100))
        assertEquals(60, VitaPresentationSettings.nextOpacity(80))
        assertEquals(40, VitaPresentationSettings.nextOpacity(60))
        assertEquals(100, VitaPresentationSettings.nextOpacity(40))
    }
}
