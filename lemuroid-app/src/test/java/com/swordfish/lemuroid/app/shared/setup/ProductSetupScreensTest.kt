package com.swordfish.lemuroid.app.shared.setup

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerMappingVisual
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.main.SmartVisualDestination
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.ImageQuality
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductSetupScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun portraitWelcomeHasReachableActions() {
        verifyWelcome("setup-welcome-portrait")
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun landscapeWelcomeHasReachableActions() {
        verifyWelcome("setup-welcome-landscape")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun unavailableAssessmentNeverBlocksCustomOrSkip() {
        var custom = 0
        var skipped = 0
        compose.setContent {
            ProductSetupWelcomeFixture(
                report = ProductSetupFixtures.report().copy(observedAtMillis = null),
                onCustom = { custom++ },
                onSkip = { skipped++ },
            )
        }
        compose.onNodeWithText("Recommended setup").assertIsNotEnabled()
        compose.onNodeWithText("Custom setup").assertIsDisplayed().performClick()
        compose.onNodeWithText("Skip to Shelf").assertIsDisplayed().performClick()
        assertEquals(1, custom)
        assertEquals(1, skipped)
        capture("setup-assessment-unavailable")
    }

    @Test
    fun skipIsDurableAndDoesNotCreateAppliedConfiguration() {
        val context = compose.activity.applicationContext
        val store = UnifiedSetupStore.open(context)
        store.skipSetup()
        val reopened = UnifiedSetupStore.open(context)
        assertTrue(!reopened.shouldOfferSetup)
        assertTrue(!reopened.isCompleted)
    }

    @Test
    fun guidedCompletionPreservesUncommittedCustomDraft() {
        val context = compose.activity.applicationContext
        val store = UnifiedSetupStore.open(context)
        val draft = SetupDraft(excludedSystems = setOf("ps3"))
        store.saveDraft(draft)
        store.finishGuidance()
        val reopened = UnifiedSetupStore.open(context)
        assertEquals(draft, reopened.loadDraft())
        assertTrue(!reopened.shouldOfferSetup)
        assertTrue(!reopened.isCompleted)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun deviceFitProductionSurfaceRendersAndSharesAssessment() {
        var shared = 0
        var refreshed = 0
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                DeviceFitProductSurface(
                    report = ProductSetupFixtures.report(),
                    choices = emptyMap(),
                    onReassess = { refreshed++ },
                    onOpenFirmware = {},
                    onShare = { shared++ },
                    onManualChoice = { _, _ -> },
                )
            }
        }
        compose.onNodeWithText("What your device can play").assertIsDisplayed()
        capture("devicefit-portrait", expectedSurface)
        val scroll = compose.onNode(hasScrollAction())
        scroll.performScrollToNode(hasText("Reassess device"))
        compose.onNodeWithText("Reassess device").performClick()
        scroll.performScrollToNode(hasText("Share assessment"))
        compose.onNodeWithText("Share assessment").assertIsEnabled().performClick()
        assertEquals(1, refreshed)
        assertEquals(1, shared)
    }

    @Test
    fun catalogueCoversEveryRecognisedConsoleExactlyOnce() {
        val ids = DeviceFitSystemCatalogue.all().map { it.id }
        assertTrue(SystemID.PLAYSTATION_3 !in ids)
        val retained = com.swordfish.lemuroid.lib.library.GameSystem.findById("ps3")
        assertEquals(SystemID.entries.toSet(), ids.toSet() + retained.id)
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun liveAssessmentIncludesNativeConsoleEvidence() {
        val context = compose.activity.applicationContext
        val report = DeviceFitAssessment.report(context)
        assertEquals(
            DeviceFitSystemCatalogue.all().map { it.id.dbname }.toSet(),
            report.systems.map { it.systemId }.toSet(),
        )
        assertTrue(report.isFresh(System.currentTimeMillis()))
        assertTrue(!report.assessmentRevision.isNullOrBlank())
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun productionSetupRecommendedFlowOpensGuidanceAndCompletes() {
        val context = compose.activity.applicationContext
        val fixture = ProductSetupFixtures.report()
        val visited = mutableListOf<SetupGuidanceSection>()
        var closed = 0
        compose.setContent {
            CartridgeLibraryTheme {
                UnifiedSetupScreen(
                    onFinished = {},
                    onCancelled = { closed++ },
                    authoriseFinish = { true },
                    onOpenGuidance = { visited += it },
                    assessmentProvider = { fixture to {} },
                )
            }
        }
        compose.onNodeWithText("Recommended setup").assertIsEnabled().performClick()
        compose.onNodeWithText("Get ready to play").assertIsDisplayed()
        compose.onNodeWithText("Finish setup").assertIsDisplayed()
        capture("setup-guided-portrait")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Choose systems to show or discover"))
        compose.onNodeWithText("Choose systems to show or discover").performClick()
        compose.waitForIdle()
        assertEquals(listOf(SetupGuidanceSection.SYSTEMS), visited)
        compose.onNodeWithText("Finish setup").performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
        assertTrue(!UnifiedSetupStore.open(context).shouldOfferSetup)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun setupRendersSelectedPlayerAppearanceAndScore() {
        val appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.ARCANA_GILDED_ID)
        val expectedSurface = shelfMaterials(appearance).shelfBackboard.toArgb()
        compose.setContent {
            ProductSetupWelcomeFixture(
                report = ProductSetupFixtures.report(),
                appearance = appearance,
            )
        }
        compose.onNodeWithText("67 / 100").assertIsDisplayed()
        capture("setup-welcome-player-theme", expectedSurface)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun systemManagementKeepsVisibilityAndDiscoveryIndependent() {
        val state = mutableStateOf(SystemExclusionState())
        val name = DeviceFitSystemCatalogue.all().first { it.id.dbname == "wii" }.libretroFullName
        compose.setContent {
            CartridgeLibraryTheme {
                SystemManagementProductSurface(
                    systems = listOf("wii"),
                    state = state.value,
                    report = ProductSetupFixtures.report(),
                    busy = false,
                    notice = "",
                    onReassess = {},
                    onExclude = { state.value = state.value.copy(excluded = setOf(it)) },
                    onRestore = { state.value = state.value.copy(excluded = emptySet()) },
                    onRestoreAll = { state.value = SystemManagement.restoreAll(state.value) },
                    onDiscoveryChange = { id, admitted ->
                        state.value =
                            state.value.copy(
                                automaticImportExcluded = if (admitted) emptySet() else setOf(id),
                            )
                    },
                    onRestoreDiscovery = { state.value = state.value.copy(automaticImportExcluded = emptySet()) },
                    onPreset = { _, _ -> },
                )
            }
        }
        capture("system-management-portrait")
        val scroll = compose.onNodeWithTag("system-management-scroll")
        scroll.performScrollToNode(hasContentDescription("$name visibility"))
        compose.onNodeWithContentDescription("$name visibility").performClick()
        assertEquals(setOf("wii"), state.value.excluded)
        assertTrue(state.value.automaticImportExcluded.isEmpty())
        scroll.performScrollToNode(hasContentDescription("$name automatic discovery"))
        compose.onNodeWithContentDescription("$name automatic discovery").performClick()
        assertEquals(setOf("wii"), state.value.automaticImportExcluded)
        scroll.performScrollToNode(hasText("Restore all systems"))
        compose.onNodeWithText("Restore all systems").performClick()
        assertTrue(state.value.excluded.isEmpty())
        assertEquals(setOf("wii"), state.value.automaticImportExcluded)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun physicalMappingSchematicUsesReportedInputsAndOpensTheSelectedSource() {
        var selected: Int? = null
        val south = KeyEvent.KEYCODE_BUTTON_A
        val east = KeyEvent.KEYCODE_BUTTON_B
        compose.setContent {
            CartridgeLibraryTheme {
                ControllerMappingVisual(
                    family = ControllerHardwareProfile.Family.XBOX,
                    available = setOf(south, east, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_X),
                    held = setOf(south),
                    bindings = mapOf(south to east, east to south),
                    targetName = { if (it == east) "Circle" else "Cross" },
                    enabled = true,
                    onSelect = { selected = it },
                )
            }
        }
        capture("controller-mapping-portrait")
        compose.onNodeWithContentDescription("A maps to Circle, pressed").assertIsDisplayed().performClick()
        assertEquals(south, selected)
        compose.onNodeWithContentDescription("LT maps to Unassigned").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun fullControllerArtworkShowsDetectedButtonsAndAuthenticFamilyLabels() {
        val keys =
            setOf(
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            )
        var selected: Int? = null
        compose.setContent {
            CartridgeLibraryTheme {
                ControllerMappingVisual(
                    family = ControllerHardwareProfile.Family.PLAYSTATION,
                    available = keys,
                    held = setOf(KeyEvent.KEYCODE_BUTTON_R2),
                    bindings = keys.associateWith { it },
                    targetName = { "Action $it" },
                    enabled = true,
                    onSelect = { selected = it },
                )
            }
        }
        capture("controller-mapping-full-portrait")
        compose.onNodeWithContentDescription("R2 maps to Action ${KeyEvent.KEYCODE_BUTTON_R2}, pressed")
            .assertIsDisplayed().performClick()
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, selected)
        compose.onNodeWithContentDescription("Cross maps to Action ${KeyEvent.KEYCODE_BUTTON_A}").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land")
    fun fullScreenControllerArtworkUsesLandscapeAndKeepsLiveMapping() {
        val keys =
            setOf(
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            )
        var selected: Int? = null
        var back = 0
        compose.setContent {
            CartridgeLibraryTheme {
                GameMenuPanel(
                    title = "CARTDECK",
                    console = "Controller configuration",
                    page = "Controller mapping",
                    canGoBack = true,
                    onBack = { back++ },
                    onResume = {},
                    fullScreen = true,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ControllerMappingVisual(
                            family = ControllerHardwareProfile.Family.PLAYSTATION,
                            available = keys,
                            held = setOf(KeyEvent.KEYCODE_BUTTON_R2),
                            bindings = keys.associateWith { it },
                            targetName = { "Action $it" },
                            enabled = true,
                            onSelect = { selected = it },
                        )
                    }
                }
            }
        }
        capture("controller-mapping-full-landscape")
        compose.onNodeWithContentDescription("R2 maps to Action ${KeyEvent.KEYCODE_BUTTON_R2}, pressed")
            .assertIsDisplayed().performClick()
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, selected)
        compose.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        assertEquals(1, back)
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp-port")
    fun smartVisualUsesCanonicalDisplayPreferencesAtNarrowWidth() {
        val store = DisplaySettingsStore(compose.activity.applicationContext)
        compose.setContent {
            CartridgeLibraryTheme {
                SmartVisualDestination(onSupport = {})
            }
        }
        compose.onNodeWithText("SmartVisual").assertIsDisplayed()
        openVisualSection("Graphics")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Enhanced", substring = false))
        compose.onNodeWithText("Enhanced").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5000) {
            store.readSafely(null).own.imageQuality == ImageQuality.ENHANCED
        }
        capture("smartvisual-narrow-portrait")
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land")
    fun smartVisualLandscapeComparisonKeepsCanonicalSelection() {
        val store = DisplaySettingsStore(compose.activity.applicationContext)
        compose.setContent {
            CartridgeLibraryTheme {
                SmartVisualDestination(onSupport = {})
            }
        }
        compose.onNodeWithText("SmartVisual").assertIsDisplayed()
        openVisualSection("Graphics")
        capture("smartvisual-landscape")
        val scroll = compose.onNode(hasScrollAction())
        scroll.performScrollToNode(hasText("Sharp Pixels", substring = false))
        compose.onNodeWithText("Sharp Pixels").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5000) {
            store.readSafely(null).own.imageQuality == ImageQuality.SHARP_PIXELS
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun smartVisualCatalogueSectionsAreScrollableAndRendered() {
        compose.setContent {
            CartridgeLibraryTheme {
                SmartVisualDestination(onSupport = {})
            }
        }
        val sections =
            listOf(
                "Image Quality" to "smartvisual-quality",
                "Authentic displays" to "smartvisual-authentic",
                "Precision scaling" to "smartvisual-precision",
                "More authentic displays" to "smartvisual-display-effects",
                "Authentic palettes" to "smartvisual-palettes",
                "Artistic treatments" to "smartvisual-artistic",
                "Modern graphics" to "smartvisual-graphics",
                "Colour correction and accessibility" to "smartvisual-colour",
                "Red-green colour distinction" to "smartvisual-accessibility",
                "Screen position" to "smartvisual-position",
                "Aspect ratio and layout" to "smartvisual-presentation",
                "Renderer compatibility" to "smartvisual-compatibility",
                "Screen fit and surrounds" to "smartvisual-surrounds",
            )
        val scroll = compose.onNode(hasScrollAction())
        var selected = "Display"
        val layouts =
            setOf("Precision scaling", "Screen position", "Aspect ratio and layout", "Screen fit and surrounds")
        for ((heading, image) in sections) {
            val destination = if (heading in layouts) "Display" else "Graphics"
            if (selected != destination) {
                openVisualSection(destination)
                selected = destination
            }
            scroll.performScrollToNode(hasText(heading, substring = false))
            compose.onNodeWithText(heading).assertIsDisplayed()
            capture(image)
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-port")
    fun smartVisualPsxApeEscapeModernGraphicsPopulatesAndCaptures() {
        val psxGame =
            com.swordfish.lemuroid.lib.library.db.entity.Game(
                id = 77,
                title = "Ape Escape",
                fileName = "Ape Escape.chd",
                fileUri = "content://rom/77",
                systemId = "psx",
                developer = "SCEI",
                coverFrontUrl = null,
                lastIndexedAt = 0,
                cartridgeId = "ape-escape-psx-screen",
            )
        val modernConfig =
            com.swordfish.lemuroid.lib.library.GameSystem.findById("psx").systemCoreConfigs.first()
                .copy(coreID = com.swordfish.lemuroid.lib.library.CoreID.PCSX_REARMED_MODERN)
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen(
                    game = psxGame,
                    libretroHost = true,
                    coreConfig = modernConfig,
                )
            }
        }
        openVisualSection("Graphics")
        val scroll = compose.onNode(hasScrollAction())
        compose.waitUntil(5_000) {
            runCatching {
                scroll.performScrollToNode(hasText("HD 3D", substring = false))
                true
            }.getOrDefault(false)
        }
        compose.onNodeWithText("HD 3D").assertIsDisplayed()
        compose.onNodeWithText("2× native").assertIsDisplayed()
        capture("smartvisual-psx-modern-graphics")
    }

    private fun openVisualSection(name: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(name, substring = false))
        compose.onNodeWithText(name).assertIsDisplayed().performClick()
    }

    private fun verifyWelcome(name: String) {
        var recommended = 0
        var custom = 0
        var skipped = 0
        var reassess = 0
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                ProductSetupWelcomeFixture(
                    report = ProductSetupFixtures.report(),
                    onRecommended = { recommended++ },
                    onCustom = { custom++ },
                    onSkip = { skipped++ },
                    onReassess = { reassess++ },
                )
            }
        }
        compose.onNodeWithText("Your CARTDECK").assertIsDisplayed()
        compose.onNodeWithText("Recommended setup").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Custom setup").assertIsDisplayed()
        compose.onNodeWithText("Skip to Shelf").assertIsDisplayed()
        capture(name, expectedSurface)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Reassess device"))
        compose.onNodeWithText("Reassess device").assertIsDisplayed().performClick()
        compose.onNodeWithText("Recommended setup").performClick()
        compose.onNodeWithText("Custom setup").performClick()
        compose.onNodeWithText("Skip to Shelf").performClick()
        assertEquals(1, recommended)
        assertEquals(1, custom)
        assertEquals(1, skipped)
        assertEquals(1, reassess)
    }

    private fun capture(
        name: String,
        expectedSurface: Int? = null,
    ) {
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                val image = File("build/reports/product-screens", "$name.png")
                check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
                image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                if (expectedSurface != null) {
                    val corners =
                        listOf(
                            0 to 0,
                            bitmap.width - 1 to 0,
                            0 to bitmap.height - 1,
                            bitmap.width - 1 to bitmap.height - 1,
                        )
                    corners.forEach { (x, y) ->
                        assertEquals("Unpainted screen corner at $x,$y", expectedSurface, bitmap.getPixel(x, y))
                    }
                }
                val reference = File("src/test/resources/product-screen-goldens", "$name.png")
                if (reference.isFile) {
                    val golden = requireNotNull(BitmapFactory.decodeFile(reference.path))
                    try {
                        assertEquals("Reference width", golden.width, bitmap.width)
                        assertEquals("Reference height", golden.height, bitmap.height)
                        val actual = IntArray(bitmap.width * bitmap.height)
                        val expected = IntArray(actual.size)
                        bitmap.getPixels(actual, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        golden.getPixels(expected, 0, golden.width, 0, 0, golden.width, golden.height)
                        val changed = actual.indices.count { actual[it] != expected[it] }
                        assertTrue("Visual reference mismatch: $changed pixels", changed == 0)
                    } finally {
                        golden.recycle()
                    }
                } else {
                    File(image.parentFile, "$name.reference-pending.txt").writeText(
                        "Screenshot captured; no reviewed golden reference committed yet.\n",
                    )
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
