package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckConsoleShell
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckMaximisedFrame
import com.swordfish.lemuroid.app.mobile.feature.game.mountedAperture
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkCartridgePrefs
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkProtocol
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRegistry
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionState
import com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay
import com.swordfish.lemuroid.app.mobile.feature.main.settings
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.ControllerProfileStore
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.InputDeviceBuilder
import org.robolectric.shadows.ShadowInputManager
import org.robolectric.shadows.ShadowInputManagerGlobal
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w900dp-h1000dp-mdpi",
    // Keep the custom Android 14 input shadows in a dedicated Robolectric sandbox.
    // The default InputManagerGlobal singleton may otherwise retain an incompatible shadow.
    instrumentedPackages = ["com.swordfish.lemuroid.app.mobile.feature.gamemenu"],
    shadows = [MenuFixtureInputManager::class, MenuFixtureInputManagerGlobal::class],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactMenuScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun mountedNativeSurfaceAndRetroApertureCoincide() {
        val ratio = mutableStateOf(4f / 3f)
        var native = android.graphics.Rect()
        var retro = androidx.compose.ui.geometry.Rect.Zero
        val tokens = compose.activity.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL)
        compose.setContent {
            Box(
                Modifier.requiredSize(360.dp, 540.dp).consumeWindowInsets(WindowInsets.safeDrawing).testTag("fixture"),
            ) {
                CartdeckMaximisedFrame(
                    tokens,
                    { native = it },
                    presentationAspect = ratio.value,
                    showBorder = false,
                    mountedPortrait = true,
                    mountedShell = { video, root -> CartdeckConsoleShell(tokens, video, root, false) },
                )
                Box(
                    Modifier.fillMaxSize().mountedAperture(ratio.value, true).onGloballyPositioned {
                        retro = it.boundsInRoot()
                    },
                )
            }
        }
        for ((label, aspect) in listOf("four-three" to 4f / 3f, "wide" to 16f / 9f)) {
            compose.runOnIdle { ratio.value = aspect }
            compose.waitForIdle()
            val outer = compose.onNodeWithTag("fixture").getUnclippedBoundsInRoot()
            compose.runOnIdle {
                assertEquals(348, native.width())
                assertEquals(outer.top.value + 8f, native.top.toFloat(), .5f)
                assertEquals(348 / aspect, native.height().toFloat(), .5f)
                assertEquals(retro.left, native.left.toFloat(), .01f)
                assertEquals(retro.top, native.top.toFloat(), .01f)
                assertEquals(retro.bottom, native.bottom.toFloat(), .01f)
            }
            capture("mounted-$label") { image ->
                val centre = image.getPixel(180, 90)
                for (x in listOf(6, 12, 347, 353)) {
                    assertEquals(centre, image.getPixel(x, 12))
                    assertEquals(centre, image.getPixel(x, 8 + native.height() - 1))
                }
            }
        }
    }

    @Test fun adaptiveSetupFitsTheVisibleClipRegion() {
        val device =
            InputDeviceBuilder.newBuilder().setId(42)
                .setName("Gamesir -Pocket 1").setDescriptor("clip-ui").setControllerNumber(1)
                .setExternal(true).setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK).build()
        MenuFixtureInputManager.device = device
        val application = compose.activity.application
        val store = ControllerProfileStore(application)
        compose.runOnIdle { AdaptiveControllers.update(application, listOf(device)) }
        try {
            compose.setContent {
                GameMenuTheme {
                    Box(Modifier.requiredSize(400.dp, 432.dp).testTag("fixture")) {
                        GameMenuPanel(
                            title = "Controllers",
                            console = "Physical setup",
                            page = "Connected",
                            canGoBack = true,
                            fullScreen = true,
                            onBack = {},
                            onResume = {},
                        ) {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                PhysicalProfilePanel(device, store)
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("Gamesir -Pocket 1", substring = true).performClick()
            compose.onNodeWithText("More visible screen").performScrollTo()
            capture("clip-adjust")
            compose.onNodeWithText("Four-direction lock", substring = true).performScrollTo()
            capture("clip-input")
            compose.onNodeWithText("Reset physical setup", substring = true).performScrollTo()
        } finally {
            compose.runOnIdle { AdaptiveControllers.update(application, emptyList()) }
        }
    }

    @Test fun consoleEditorShowsInheritedMappingsAndController() {
        MenuFixtureInputManager.device =
            InputDeviceBuilder.newBuilder().setId(41)
                .setName("Xbox Wireless Controller").setDescriptor("console-editor").setControllerNumber(1)
                .setVendorId(0x045e).setProductId(1).setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK).build()
        val editor =
            NativeControllerMappingSession(
                compose.activity,
                compose.activity.lifecycleScope,
                TouchControllerID.XBOX,
                runtime = false,
                console = "xbox",
                portCapacity = 4,
            ) { 0 }
        compose.setContent {
            DisposableEffect(editor) {
                editor.start()
                onDispose { editor.stop() }
            }
            GameMenuTheme {
                Box(Modifier.requiredSize(420.dp, 880.dp).testTag("fixture")) {
                    GameMenuPanel(
                        title = "Microsoft Xbox",
                        console = "Controller configuration",
                        page = "Controller mapping",
                        canGoBack = true,
                        fullScreen = true,
                        onBack = {},
                        onResume = {},
                    ) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { editor.Panel() }
                    }
                }
            }
        }
        compose.waitUntil(
            10000,
        ) { compose.onAllNodesWithText("View current mappings").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("View current mappings").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Map · A → A").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Console default · Inherited").performScrollTo().assertIsDisplayed()
        capture("mapping-editor")
    }

    @After
    fun clearControllerFixture() {
        MenuFixtureInputManager.device = null
    }

    @Test fun xboxNestedScreensUseCompactRowsAndKeepInternalsInsideDiagnostics() {
        MenuFixtureInputManager.device =
            InputDeviceBuilder.newBuilder().setId(41)
                .setName("Xbox Wireless Controller").setDescriptor("gc01-ui-fixture").setControllerNumber(1)
                .setVendorId(0x045e).setProductId(1).setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK).build()
        val session =
            NativeControllerMappingSession(
                compose.activity,
                compose.activity.lifecycleScope,
                TouchControllerID.XBOX,
                "menu-fixture",
            ) { 0 }
        val size = mutableStateOf(393 to 852)
        val appearance = mutableStateOf(ShelfAppearance())
        val engine = "hakuX · commit 0123456789abcdef0123456789abcdef01234567"
        compose.setContent {
            DisposableEffect(session) {
                session.start()
                onDispose { session.stop() }
            }
            Box(Modifier.requiredSize(size.value.first.dp, size.value.second.dp).testTag("fixture")) {
                XboxGameMenu(
                    "Fixture game.iso", engine, XboxMenuCapabilities(false, false, false),
                    {}, {}, {}, {}, {}, appearance = appearance.value,
                    pauseFeedback = "Engine pause is not confirmed.",
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        session.Panel()
                    }
                }
            }
        }
        for ((width, height) in listOf(393 to 852, 800 to 360)) {
            compose.runOnIdle { size.value = width to height }
            capture("xbox-main-${width}x$height")
            compose.onNodeWithText("Controls").performScrollTo().performClick()
            compose.onNodeWithText("View current mappings").performScrollTo().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Map · A → A").fetchSemanticsNodes().isNotEmpty()
            }
            val row = compose.onNodeWithText("Map · A → A")
            row.performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val bounds = row.getUnclippedBoundsInRoot()
            assertTrue((bounds.bottom - bounds.top).value <= 60f)
            compose.onNodeWithText("Last input: KEYCODE_BUTTON_A").assertDoesNotExist()
            capture("xbox-controls-${width}x$height")
            compose.onNodeWithText("Map a button").performScrollTo().performClick()
            compose.onNodeWithText("Press and release a physical button").performScrollTo().assertIsDisplayed()
            compose.runOnIdle {
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    assertTrue(
                        session.captureKey(
                            KeyEvent(
                                100L,
                                110L,
                                action,
                                KeyEvent.KEYCODE_BUTTON_A,
                                0,
                                0,
                                41,
                                0,
                                0,
                                InputDevice.SOURCE_GAMEPAD,
                            ),
                        ),
                    )
                }
            }
            compose.onNodeWithText("Choose an action").performScrollTo().assertIsDisplayed()
            capture("xbox-press-assignment-${width}x$height")
            if (width == 393) {
                compose.onNodeWithText("B").performScrollTo().performClick()
                compose.onNodeWithText("Confirm Swap").performScrollTo().performClick()
                compose.onNodeWithText("Unsaved mapping changes").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("Discard changes").performScrollTo().performClick()
            } else {
                compose.onNodeWithText("Cancel assignment").performScrollTo().performClick()
            }
            compose.onNodeWithText("Map a button").performScrollTo().assertIsDisplayed()
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Advanced").performScrollTo().performClick()
            compose.onNodeWithText(engine).assertDoesNotExist()
            compose.onNodeWithText("Engine pause is not confirmed.").assertDoesNotExist()
            capture("xbox-advanced-${width}x$height")
            compose.onNodeWithText("Diagnostics").performClick()
            compose.onNodeWithText(engine).assertIsDisplayed()
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        }
        for (edition in listOf("pink", "green", "custom")) {
            compose.runOnIdle {
                appearance.value =
                    ShelfAppearance(
                        edition,
                        custom = if (edition == "custom") mapOf("accent" to 0xff00aaffL) else emptyMap(),
                    )
            }
            capture("xbox-main-$edition")
        }
        assertEquals("Fixture game", playerMenuTitle("Fixture game.iso"))
    }

    @Test
    fun globalControlsShowsStandaloneCardsAndRespectsOrientationAvailability() {
        compose.setContent {
            Box(Modifier.requiredSize(393.dp, 852.dp).testTag("fixture")) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalControls(game = null)
                }
            }
        }

        compose.onNodeWithText("Standard").performScrollTo().assertIsDisplayed()
        capture("universal-controls-portrait")
        compose.onNodeWithText("Use PivotARC").performScrollTo().performClick()
        compose.onNodeWithText("PivotARC").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Preview landscape").performScrollTo().performClick()
        compose.onNodeWithText("PivotARC uses Standard controls in landscape.").performScrollTo().assertIsDisplayed()
        capture("universal-controls-landscape")
        compose.onNodeWithText("GripARC").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("PivotARC + GripARC", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Use Standard").performScrollTo().performClick()
    }

    @Test fun consoleManagementAndPresentationPages() {
        val page = mutableStateOf("controllers")
        val sys =
            com.swordfish.lemuroid.lib.library.NativeGameSystems.configurations().first {
                it.id == com.swordfish.lemuroid.lib.library.SystemID.DREAMCAST
            }
        val config =
            sys.systemCoreConfigs.first { it.coreID == com.swordfish.lemuroid.lib.library.CoreID.FLYCAST_MODERN }
        val game =
            com.swordfish.lemuroid.lib.library.db.entity.Game(
                id = 2, fileName = "Dreamcast.gdi",
                fileUri = "file:///Dreamcast.gdi", title = "Dreamcast", systemId = sys.id.dbname,
                developer = null, coverFrontUrl = null,
                lastIndexedAt = 1L, cartridgeId = "dc-ui",
            )
        compose.setContent {
            GameMenuTheme {
                Box(Modifier.requiredSize(420.dp, 820.dp).testTag("fixture")) {
                    if (page.value == "controllers") {
                        com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                            enabled = true,
                            games = emptyList(),
                            onOpenGuest = {
                            },
                            onOpenShelf = {},
                            onChooseSource = {},
                            initialPage = "controllers",
                        )
                    } else {
                        DisplaySettingsScreen(
                            game,
                            true,
                            Modifier.matchParentSize(),
                            coreConfig = config,
                            initialSection = page.value,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Controller Management").assertIsDisplayed()
        capture("controller-management")
        for (name in listOf("Display", "Appearance", "Graphics")) {
            compose.runOnIdle { page.value = name }
            compose.waitForIdle()
            if (name == "Graphics") {
                compose.onNodeWithText("Threaded rendering", substring = true).performScrollTo().assertIsDisplayed()
            }
            capture("menu-$name")
        }
    }

    @Test fun fightdexMenuCommitRefreshesHiddenGameplayOverlay() {
        val game =
            com.swordfish.lemuroid.lib.library.db.entity.Game(
                id = 3, fileName = "Fighter.gdi",
                fileUri = "file:///Fighter.gdi", title = "Fighter", systemId = "dc",
                developer = null, coverFrontUrl = null,
                lastIndexedAt = 1L, cartridgeId = "fight-ui",
            )
        val context = compose.activity
        CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion("fightdex"))
        val key = settings(context, game).name
        val host = CompanionState()
        val menu = CompanionState().apply { bindWorkspace(context, game, key) }
        compose.setContent {
            GameMenuTheme {
                Box(Modifier.requiredSize(800.dp, 360.dp).testTag("fixture")) {
                    ReferenceOverlay(game, host, true, play = {}, open = {})
                }
            }
        }
        compose.waitForIdle()
        val base = """{"v":2,"nonce":"test","companionId":"fightdex","type":"reference","body":"Move info","title":"""
        val move = """{"id":"move","kind":"combo","steps":[{"input":"A","note":"Jab"}]}"""
        for ((label, payload) in listOf(
            "Basic" to """$base"Basic"}""",
            "Punch" to """$base"Punch","interactive":$move}""",
        )) {
            compose.runOnIdle {
                host.fullyHidden = true
                host.hidden = true
                val parsed = requireNotNull(CartlinkProtocol.parseMessage(payload, "test", CartlinkRegistry.fightdex))
                assertTrue(menu.commitPin(parsed))
            }
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(label, host.displayReference?.title) }
            compose.onNodeWithText(label).assertIsDisplayed()
            capture("fightdex-$label")
        }
        compose.runOnIdle {
            host.nextPin()
            assertEquals("Basic", host.displayReference?.title)
            host.removeCurrentPin()
            assertEquals("Punch", host.displayReference?.title)
        }
    }

    private fun capture(
        name: String,
        inspect: (Bitmap) -> Unit = {},
    ) {
        val rect = compose.onNodeWithTag("fixture").getUnclippedBoundsInRoot()
        compose.runOnIdle {
            val bitmap =
                Bitmap.createBitmap(
                    (rect.right - rect.left).value.toInt(),
                    (rect.bottom - rect.top).value.toInt(),
                    Bitmap.Config.ARGB_8888,
                )
            val canvas = Canvas(bitmap)
            canvas.translate(-rect.left.value, -rect.top.value)
            compose.activity.window.decorView.draw(canvas)
            val output = File("build/reports/gc01-menu-screens", "$name.png")
            output.parentFile!!.mkdirs()
            output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            inspect(bitmap)
            bitmap.recycle()
        }
    }
}

// Android 14 routes InputDevice's static queries through InputManagerGlobal.
@Implements(className = "android.hardware.input.InputManagerGlobal", minSdk = 34, isInAndroidSdk = false)
class MenuFixtureInputManagerGlobal : ShadowInputManagerGlobal() {
    @Implementation override fun getInputDeviceIds(): IntArray =
        MenuFixtureInputManager.device?.let { intArrayOf(it.id) } ?: intArrayOf()

    @Implementation fun getInputDevice(id: Int): InputDevice? = MenuFixtureInputManager.device?.takeIf { it.id == id }

    @Implementation fun deviceHasKeys(
        deviceId: Int,
        keyCodes: IntArray,
    ): BooleanArray = BooleanArray(keyCodes.size) { true }
}

@Implements(InputManager::class)
class MenuFixtureInputManager : ShadowInputManager() {
    companion object {
        var device: InputDevice? = null
    }

    @Implementation override fun getInputDeviceIds(): IntArray = device?.let { intArrayOf(it.id) } ?: intArrayOf()

    @Implementation fun getInputDevice(id: Int): InputDevice? = device?.takeIf { it.id == id }

    @Implementation override fun deviceHasKeys(
        deviceId: Int,
        keyCodes: IntArray,
    ): BooleanArray = BooleanArray(keyCodes.size) { true }
}
