package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.ImageQuality
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w700dp-h1000dp-mdpi")
class DisplaySettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun globalGraphicsAndAppearanceRespectExistingCartridgeOverrides() {
        val store = DisplaySettingsStore(compose.activity)
        store.set("custom", "landscapeBorder", "OFF")
        val pane = mutableStateOf("Appearance")
        compose.setContent {
            MaterialTheme { DisplaySettingsScreen(initialSection = pane.value) }
        }
        compose.onAllNodesWithText("Minimal")[0].performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(null).own.landscapeBorder == DisplaySettingsStore.Border.MINIMAL }
        assertEquals(DisplaySettingsStore.Border.OFF, store.read("custom").effective.border(true))
        compose.waitUntil(5000) { compose.onAllNodesWithText("Reset to Hardware").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Reset to Hardware").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(null).own.landscapeBorder == null }
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("inherited").effective.border(true))
        compose.waitUntil(5000) { compose.onAllNodesWithText("Reset to Hardware").fetchSemanticsNodes().isEmpty() }
        compose.runOnIdle { pane.value = "Graphics" }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Enhanced").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Enhanced").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(null).own.imageQuality == ImageQuality.ENHANCED }
        assertEquals(DisplaySettingsStore.Border.OFF, store.read("custom").effective.border(true))
    }

    @Test fun setupAndNativeMenuUseSameRomOverrideAndUnsupportedFeaturesStayHidden() {
        val game =
            Game(
                id = 4, title = "Fixture", fileName = "fixture.gb", fileUri = "content://rom/4",
                systemId = "gb", developer = null, coverFrontUrl = null,
                lastIndexedAt = 0, cartridgeId = "display-fixture",
            )
        val store = DisplaySettingsStore(compose.activity)
        store.set(null, "landscapeBorder", "STANDARD")
        store.set(game.cartridgeId, "landscapeBorder", "OFF")
        val nativeRoute = mutableStateOf(false)
        compose.setContent {
            MaterialTheme { DisplaySettingsScreen(game, libretroHost = !nativeRoute.value) }
        }
        compose.onNodeWithText("Graphics").performScrollTo().performClick()
        compose.onNodeWithText("Enhanced").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).own.imageQuality == ImageQuality.ENHANCED }
        assertEquals(DisplaySettingsStore.Border.OFF, store.read(game.cartridgeId).effective.border(true))
        compose.onNodeWithText("Enhanced+").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).own.imageQuality == ImageQuality.ENHANCED_PLUS }
        compose.onNodeWithText("CRT").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).own.imageQuality == ImageQuality.CRT }
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Saved visual style: CRT").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Saved visual style: CRT").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Use Global Default").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(ImageQuality.CRT, store.read(game.cartridgeId).own.imageQuality)
        assertEquals(DisplaySettingsStore.Border.OFF, store.read(game.cartridgeId).effective.border(true))
        store.set("another", "landscapeBorder", "OFF")
        compose.onNodeWithText("Use Global Default").performScrollTo().performClick()
        compose.onNodeWithText("Reset display and graphics").performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).own.landscapeBorder == null }
        assertEquals(null, store.read(game.cartridgeId).own.imageQuality)
        assertEquals(DisplaySettingsStore.Border.OFF, store.read("another").effective.border(true))
        compose.runOnIdle { nativeRoute.value = true }
        compose.onNodeWithText("Image Quality is controlled by this game's native renderer.").assertExists()
        compose.onNodeWithText("Enhanced").assertDoesNotExist()
        compose.onNodeWithText("Display").performScrollTo().performClick()
        compose.onNodeWithText("Pixel Perfect").assertDoesNotExist()
        compose.onNodeWithText("Aspect ratio and layout").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Widescreen", substring = true).assertDoesNotExist()
        compose.onNodeWithText("HD scaling:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Help").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onAllNodesWithText("Hardware · selected")[0].performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Use Global Default").performScrollTo().assertIsDisplayed()
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read(game.cartridgeId).effective.border(true))
    }

    @Test fun psxApeEscapePopulatesModernGraphicsBeforeLaunchAndPersists() {
        val psxGame =
            Game(
                id = 77,
                title = "Ape Escape",
                fileName = "Ape Escape.chd",
                fileUri = "content://rom/77",
                systemId = "psx",
                developer = "SCEI",
                coverFrontUrl = null,
                lastIndexedAt = 0,
                cartridgeId = "ape-escape-psx",
            )
        val modernConfig =
            com.swordfish.lemuroid.lib.library.GameSystem.findById("psx").systemCoreConfigs.first()
                .copy(coreID = com.swordfish.lemuroid.lib.library.CoreID.PCSX_REARMED_MODERN)
        val namespace = com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions.namespace("psx", modernConfig)
        val store = DisplaySettingsStore(compose.activity)
        compose.setContent {
            MaterialTheme { DisplaySettingsScreen(psxGame, libretroHost = true, coreConfig = modernConfig) }
        }
        compose.onNodeWithText("Graphics").performScrollTo().performClick()
        compose.onNodeWithText("HD 3D").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2× native").performScrollTo().performClick()
        compose.waitUntil(5000) {
            store.read(psxGame.cartridgeId).own.engineOptions[
                "$namespace:${com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions.PSX_ENHANCED_RESOLUTION}",
            ] == "enabled"
        }
        compose.onNodeWithText("HD Textures").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Texture Clarity").performScrollTo().assertIsDisplayed()
        // Decorative trim option must not exist and cannot be written.
        compose.onNodeWithText("Arcade trim", substring = true).assertDoesNotExist()
        org.junit.Assert.assertTrue(runCatching { store.set(psxGame.cartridgeId, "surroundArt", "arcade") }.isFailure)
    }
}
