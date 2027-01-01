package com.swordfish.lemuroid.app.mobile.feature.game

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionTokens
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.VitaControlContract
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.viewmodel.dispatchPadKitDirection
import com.swordfish.lemuroid.app.shared.game.vita.VitaRearPadView
import com.swordfish.lemuroid.app.shared.game.vita.VitaViewportGeometry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.NativeControlKind
import com.swordfish.touchinput.radial.settings.TouchControllerID
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputevents.InputEvent
import gg.padkit.inputstate.InputState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Exercise the production draw gate and actual accessory composables, beyond solver eligibility. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h852dp-mdpi")
class GripArcRenderingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mountedStickTracksRotationReleasesAndCancelsWhenHidden() {
        val events = mutableListOf<Offset?>()
        var visible by mutableStateOf(true)
        val root = Rect(0f, 0f, 390f, 510f)
        val area = checkNotNull(mountedStickArea(root, Rect(0f, 0f, 390f, 220f), 1f))
        compose.setContent {
            Box(Modifier.requiredSize(390.dp, 510.dp)) {
                if (visible) MountedStick(area, root, Color.Cyan) { events.add(it) }
            }
        }
        val stick = compose.onNodeWithContentDescription("Left analogue stick")
        stick.assertIsDisplayed().performTouchInput {
            down(center)
            moveTo(center + Offset(40f, 0f))
            moveTo(center + Offset(30f, 30f))
            moveTo(center + Offset(0f, 40f))
            up()
        }
        compose.runOnIdle {
            assertTrue(events.filterNotNull().any { it.x > .6f && it.y > .6f })
            assertNull(events.last())
        }
        stick.performTouchInput { down(center + Offset(-40f, 0f)) }
        compose.runOnIdle {
            assertTrue(checkNotNull(events.last()).x < -.9f)
            visible = false
        }
        compose.runOnIdle { assertNull(events.last()) }
    }

    @Test
    fun mountedPreferenceSurvivesReloadAndKeepsOtherControls() {
        val store = PivotArcSettingsStore(compose.activity)
        val original = store.read()
        try {
            store.save(original.copy(mountedStick = true))
            assertEquals(original.copy(mountedStick = true), PivotArcSettingsStore(compose.activity).read())
            store.save(store.read().copy(mountedStick = false))
            assertEquals(original.copy(mountedStick = false), store.read())
        } finally {
            store.save(original)
        }
    }

    @Test
    fun vitaLandscapeTracksIndependentPointersAndNeutralAfterRelease() {
        val safe = fixtureSafe(true)
        val preferred = PivotArcBounds(138f, 25f, 582f, 274.75f)
        val inventory = VitaControlContract.inventory()
        val glass =
            checkNotNull(
                VitaControllerGeometry.fit(
                    inventory,
                    safe,
                    preferred,
                    true,
                    null,
                    null,
                    PivotArcSettings(),
                    grip = true,
                ),
            )
        val layout = checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, glass, true))
        val targets = layout.controls.values + layout.dock.targets.values
        assertTrue(targets.none { it.intersects(glass.inset(4f)) })
        val pressed = mutableSetOf<Int>()
        val sticks = mutableMapOf<Int, Offset>()
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(),
            ) {
                Box(Modifier.requiredSize(740.dp, 360.dp).testTag("vita-chord")) {
                    PadKit(
                        onInputEvents = { events ->
                            for (event in events) when (event) {
                                is InputEvent.Button -> {
                                    if (event.pressed) pressed.add(event.id) else pressed.remove(event.id)
                                }
                                is InputEvent.ContinuousDirection -> {
                                    dispatchPadKitDirection(event.id, event.direction) { id, x, y ->
                                        sticks[id] = Offset(x, y)
                                    }
                                }
                                else -> Unit
                            }
                        },
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        GripArcCombinedControls(layout, standalone = true)
                    }
                }
            }
        }

        fun center(key: String) = layout.controls.getValue(key).let { Offset(it.centerX, it.centerY) }
        val deck = compose.onNodeWithTag("vita-chord")
        val left = center("AnalogL")
        deck.performTouchInput {
            down(7, left)
            moveTo(7, left + Offset(20f, 18f))
            down(3, center("A"))
            down(11, center("B"))
        }
        compose.runOnIdle {
            assertTrue("chord $pressed", pressed.size >= 2)
            assertTrue(sticks.getValue(1).getDistance() > 0f)
        }
        deck.performTouchInput { up(7) }
        compose.runOnIdle {
            assertEquals(Offset.Zero, sticks.getValue(1))
            assertTrue(pressed.size >= 2)
        }
        deck.performTouchInput { up(3) }
        compose.runOnIdle { assertEquals(1, pressed.size) }
        deck.performTouchInput { up(11) }
        compose.runOnIdle { assertTrue(pressed.isEmpty()) }
        deck.performTouchInput {
            down(9, left)
            moveTo(9, left + Offset(18f, 12f))
            down(4, center("A"))
            cancel()
        }
        compose.runOnIdle {
            assertTrue(pressed.isEmpty())
            assertEquals(Offset.Zero, sticks.getValue(1))
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun standalonePortraitFixturesUseTheProductionRenderer() = renderStandaloneFixtures(false)

    @Test
    @Config(qualifiers = "w740dp-h360dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun standaloneLandscapeFixturesUseTheProductionRenderer() = renderStandaloneFixtures(true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun vitaPortraitProductionDeck() = captureVitaDeck(false)

    @Test
    @Config(qualifiers = "w740dp-h360dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun vitaLandscapeProductionDeck() = captureVitaDeck(true)

    /** Exercise the host's real Compose entry point, including its measured viewport callback. */
    private fun captureVitaDeck(wide: Boolean) {
        val game =
            Game(
                fileName = "TEST",
                fileUri = "cartdeck-vita://title/TEST",
                title = "Controller test",
                systemId = SystemID.PLAYSTATION_VITA.dbname,
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0,
            )
        val profiles = GripArcProfileStore(compose.activity)
        val motion = MotionArcSettings(compose.activity)
        val gate = PivotArcHeldInputGate { _, _ -> }
        val session = MotionArcNativeSession(gate) { _, _, _ -> }
        val width = if (wide) 740 else 393
        val height = if (wide) 360 else 852
        val orientation = if (wide) "landscape" else "portrait"
        val output = File("build/reports/gc01-menu-screens/griparc/vita")
        output.mkdirs()
        var mode by mutableStateOf("")
        var grip = false
        var viewport: android.graphics.Rect? = null
        compose.setContent {
            if (mode.isNotEmpty()) {
                androidx.compose.runtime.key(mode) {
                    Box(Modifier.requiredSize(width.dp, height.dp).testTag("vita-deck")) {
                        XboxGameControls(
                            onInput = {},
                            controllerId = TouchControllerID.PSX_DUALSHOCK,
                            game = game,
                            presentationAspect = 16f / 9f,
                            pivotSystem = SystemID.PLAYSTATION_VITA,
                            pivotGate = gate,
                            nativeMotionArc = session,
                            nativeMotionArcHost = MotionArcCapabilityRegistry.Host.VITA3K,
                            onLayoutFallback = { error("Unexpected recovery for $mode") },
                            onVitaViewport = { rect, mounted ->
                                viewport = rect
                                grip = mounted
                            },
                            onViewportUnavailable = { viewport = null },
                            onViewport = { viewport = it },
                        )
                    }
                }
            }
        }
        for ((name, layout) in listOf(
            "standard" to ArcControlMode.STANDARD,
            "grip" to ArcControlMode.STANDARD_GRIPARC,
            "motion" to ArcControlMode.STANDARD,
            "pivot" to ArcControlMode.PIVOTARC,
        )) {
            compose.runOnIdle {
                viewport = null
                check(profiles.saveLayout(game, layout))
                val profile = MotionArcCapabilityRegistry.NativeProfile(enabled = name == "motion")
                check(
                    motion.save(
                        game.cartridgeId,
                        MotionArcSettings.Selection()
                            .withProfile(MotionArcCapabilityRegistry.vita, profile),
                    ),
                )
                mode = name
            }
            compose.waitForIdle()
            val bounds = compose.onNodeWithTag("vita-deck").getUnclippedBoundsInRoot()
            compose.runOnIdle {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.translate(-bounds.left.value, -bounds.top.value)
                compose.activity.window.decorView.draw(canvas)
                val glass = checkNotNull(viewport) { "No measured $orientation $name aperture" }
                val pixels = VitaViewportGeometry.Pixels(glass.left, glass.top, glass.right, glass.bottom)
                val fitted = checkNotNull(VitaViewportGeometry.allocate(pixels, 0, 0, 0, 0, width, height, 1f, grip))
                assertEquals(fitted.guest, fitted.front)
                assertTrue(fitted.front.bottom < fitted.rear.top)
                assertTrue(fitted.rear.top > glass.bottom)
                assertTrue(fitted.guest.height >= glass.height() - 2)
                assertEquals(name == "grip", grip)
                val rear = fitted.rear
                val pad = VitaRearPadView(compose.activity, null) { _, _, _, _ -> true }
                pad.layout(0, 0, rear.width, rear.height)
                canvas.translate(bounds.left.value + rear.left, bounds.top.value + rear.top)
                pad.draw(canvas)
                File(output, "$orientation-$name.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
                assertEquals(layout, profiles.read(game).mode)
            }
        }
    }

    /**
     * C01 regression: GameCube landscape must fit the reference handheld
     * fixture through its authored left/right hardware panels and utility
     * rail — never the legacy seat projection and never compact
     * directional targets — with the aperture allocated together with the
     * controller space.
     */
    @Test
    fun gameCubeLandscapeUsesAuthoredPanelsAndUtilityRail() {
        val inventory =
            checkNotNull(
                StandaloneGripArcLayout.inventoryFor(TouchControllerID.GAMECUBE, SystemID.GAMECUBE),
            )
        val safe = fixtureSafe(true)
        val viewport = fixtureViewport(SystemID.GAMECUBE, true)
        val placement =
            checkNotNull(
                StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true),
            ) { "GameCube landscape did not fit its authored panels on the reference fixture" }
        assertTrue(placement.complete)
        val fit = checkNotNull(placement.standaloneGeometry).fit
        assertEquals(StandaloneGripArcLayout.GAMECUBE_LANDSCAPE_FIT, fit)
        assertTrue("Legacy projection used for GameCube landscape: $fit", !fit.contains("legacy"))
        assertTrue("Compact fallback used for GameCube landscape: $fit", !fit.contains("compact"))

        val gap = 6f
        val leftPanel = PivotArcBounds(safe.left, safe.top, viewport.left - gap, safe.bottom)
        val rightPanel = PivotArcBounds(viewport.right + gap, safe.top, safe.right, safe.bottom)
        val rail = PivotArcBounds(viewport.left, viewport.bottom + gap, viewport.right, safe.bottom)
        val leftKeys = setOf("L", "HalfL", "AnalogL", "D")
        val rightKeys = setOf("HalfR", "Z", "R", "Y", "X", "A", "B", "AnalogR")
        for (key in leftKeys) {
            assertTrue("$key is outside the left panel", placement.controls.getValue(key).inside(leftPanel))
        }
        for (key in rightKeys) {
            assertTrue("$key is outside the right panel", placement.controls.getValue(key).inside(rightPanel))
        }
        for (key in setOf("Menu", "Start")) {
            assertTrue("$key is outside the utility rail", placement.controls.getValue(key).inside(rail))
        }
        for ((slot, target) in placement.dock.targets) {
            val panel = if (slot <= 2) leftPanel else rightPanel
            assertTrue("program:$slot is outside its panel", target.inside(panel))
        }
        val display = viewport.inset(1.5f)
        val allTargets =
            placement.controls.values.toList() +
                placement.dock.targets.values
                    .toList()
        for (target in allTargets) {
            assertTrue("Target is outside the safe area: $target", target.inside(safe))
            assertTrue("Target overlaps the gameplay aperture: $target", !target.intersects(display))
        }
        for (index in allTargets.indices) {
            for (other in index + 1 until allTargets.size) {
                assertTrue(
                    "Targets overlap: ${allTargets[index]} / ${allTargets[other]}",
                    !allTargets[index].intersects(allTargets[other]),
                )
            }
        }
        // Larger directional and analogue controls; no compact shrink.
        assertTrue("D-pad was compact-shrunk", placement.controls.getValue("D").width >= 80f)
        assertTrue("Analogue stick was compact-shrunk", placement.controls.getValue("AnalogL").width >= 88f)
        assertGameCubePrimaryActions(placement)
        // The gameplay aperture itself is untouched by the allocation.
        assertEquals(viewport, placement.standaloneGeometry?.viewport)
    }

    private fun assertGameCubePrimaryActions(placement: GripArcCombinedPlacement) {
        val a = placement.controls.getValue("A")
        val b = placement.controls.getValue("B")
        assertEquals(a.width, b.width, 0.01f)
        assertEquals(a.centerY, b.centerY, 0.01f)
        assertTrue(b.centerX < a.centerX)
        assertEquals(placement.visuals.getValue("A").w, placement.visuals.getValue("B").w, 0.01f)
        for (key in setOf("X", "Y", "Z")) {
            val secondary = placement.controls.getValue(key)
            assertTrue(secondary.centerY < a.centerY)
            assertTrue(a.width > secondary.width)
            assertTrue(placement.visuals.getValue("A").w > placement.visuals.getValue(key).w)
        }
    }

    @Test
    fun gameCubeLandscapeFitsCompactMeasuredPanelsAndRail() {
        val inventory =
            checkNotNull(StandaloneGripArcLayout.inventoryFor(TouchControllerID.GAMECUBE, SystemID.GAMECUBE))
        // Deliberately narrower and shorter than the previous reference fixture.
        val safe = PivotArcBounds(28f, 8f, 672f, 298f)
        val viewport = PivotArcBounds(178f, 25f, 522f, 244f)
        val placement =
            checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true))
        assertTrue(placement.complete)
        assertEquals(18, placement.controls.size + placement.dock.targets.size)
        assertEquals(StandaloneGripArcLayout.GAMECUBE_LANDSCAPE_FIT, placement.standaloneGeometry?.fit)
        assertGameCubePrimaryActions(placement)
        val targets = placement.controls.values.toList() + placement.dock.targets.values
        for ((index, target) in targets.withIndex()) {
            assertTrue(target.inside(safe))
            assertTrue(!target.intersects(viewport))
            assertTrue(targets.drop(index + 1).none { target.intersects(it) })
        }
    }

    /**
     * C05-A: GameCube portrait uses the authored transform with explicit
     * dimensions — all 14 native and four programmable targets inside the
     * portrait panel, aperture untouched, analogue and D-pad at their
     * authored sizes (no compact shrink, no legacy route).
     */
    @Test
    fun gameCubePortraitUsesAuthoredGeometryWithExplicitSizes() {
        val inventory =
            checkNotNull(
                StandaloneGripArcLayout.inventoryFor(TouchControllerID.GAMECUBE, SystemID.GAMECUBE),
            )
        val safe = fixtureSafe(false)
        val viewport = fixtureViewport(SystemID.GAMECUBE, false)
        val placement =
            checkNotNull(
                StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, false),
            ) { "GameCube portrait did not fit its authored geometry on the reference fixture" }
        assertTrue(placement.complete)
        assertEquals("uniform chassis transform", checkNotNull(placement.standaloneGeometry).fit)
        val panel =
            PivotArcBounds(
                safe.left + 4f,
                maxOf(safe.top, viewport.bottom + 16f),
                safe.right - 4f,
                safe.bottom - 12f,
            )
        val display = viewport.inset(1.5f)
        val allTargets =
            placement.controls.values.toList() +
                placement.dock.targets.values
                    .toList()
        assertEquals(18, allTargets.size)
        for (target in allTargets) {
            assertTrue("Target is outside the portrait panel: $target", target.inside(panel))
            assertTrue("Target overlaps the gameplay aperture: $target", !target.intersects(display))
        }
        for (index in allTargets.indices) {
            for (other in index + 1 until allTargets.size) {
                assertTrue(
                    "Targets overlap: ${allTargets[index]} / ${allTargets[other]}",
                    !allTargets[index].intersects(allTargets[other]),
                )
            }
        }
        // Portrait authored sizes are 74dp (D-pad) and 78dp (analogue) —
        // smaller than the landscape authored sizes by design, and they
        // must not be compact-shrunk below them.
        assertTrue("D-pad below its authored size", placement.controls.getValue("D").width >= 74f)
        assertTrue("Analogue below its authored size", placement.controls.getValue("AnalogL").width >= 78f)
        assertGameCubePrimaryActions(placement)
        // C07-C01: larger wells and moving caps retain the distinct C-stick.
        assertEquals(
            placement.controls.getValue("AnalogL").width * 0.94f,
            placement.visuals.getValue("AnalogL").w,
            0.01f,
        )
        assertEquals(
            placement.controls.getValue("AnalogR").width * 0.86f,
            placement.visuals.getValue("AnalogR").w,
            0.01f,
        )
        assertTrue(
            GripArcMaximumSize.thumbDiameter(placement, "AnalogL") >
                GripArcMaximumSize.thumbDiameter(placement, "AnalogR"),
        )
        assertEquals(viewport, placement.standaloneGeometry?.viewport)
    }

    /**
     * C05-A live-setting regression: the PSP analogue-primary setting is a
     * live layout input — flipping it must change the effective placement
     * (D-pad and analogue swap seats), proving a setting change reaches
     * the displayed controller rather than a cached calculation.
     */
    @Test
    fun pspAnaloguePrimarySettingChangesEffectivePlacement() {
        val inventory =
            checkNotNull(StandaloneGripArcLayout.inventoryFor(TouchControllerID.PSP, SystemID.PSP))
        val safe = fixtureSafe(true)
        val viewport = fixtureViewport(SystemID.PSP, true)
        val standard =
            checkNotNull(
                StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true, pspAnalogPrimary = false),
            )
        val swapped =
            checkNotNull(
                StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true, pspAnalogPrimary = true),
            )
        assertEquals(standard.controls.getValue("AnalogL"), swapped.controls.getValue("D"))
        assertEquals(standard.controls.getValue("D"), swapped.controls.getValue("AnalogL"))
    }

    /**
     * C06-A, harness corrected under C07-A: the standalone GameCube deck
     * is rendered from live state, not a cached calculation. Changing the
     * edition (theme) recolours the displayed deck, and changing the
     * measured safe area moves the displayed utility-rail controls — both
     * proven against captured pixels of the actual composed deck, with
     * the rail controls (Menu/Start) rendered below the aperture.
     *
     * The method-level landscape qualifier replaces the class-level
     * portrait phone configuration for this fixture (780x360 root). Each
     * capture is taken from the deck semantics node after idle, which
     * forces a fresh render of the recomposed deck; the earlier manual
     * window draw replayed the frame recorded before a state change, so
     * two different edition-painted surfaces (bezel background, panel
     * secondary) both appeared invariant across two hosted runs. All
     * three captures are saved under build/reports/gc01-menu-screens/griparc/live-deck/
     * before any assertion is evaluated, and assertion messages carry
     * the resolved palette values and measured colours.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [28], application = Application::class, qualifiers = "w780dp-h360dp-mdpi")
    fun gameCubeStandaloneDeckAppliesLiveThemeAndLayoutChanges() {
        var edition by mutableStateOf(CartdeckEditionPreset.ORIGINAL)
        var shifted by mutableStateOf(false)
        var latestPlacement: GripArcCombinedPlacement? = null
        var latestTokens: CartdeckEditionTokens? = null
        compose.setContent {
            val tokens = compose.activity.resolveCartdeckEdition(edition)
            latestTokens = tokens
            // Both geometries satisfy the dedicated GameCube resolver:
            // panels >= 160dp wide and a rail >= 48dp high. The shift
            // re-measures the aperture 40dp to the right (a different
            // measured layout), trading panel width between the sides:
            // left 166 -> 206dp, right 206 -> 166dp.
            val safe = PivotArcBounds(8f, 8f, 772f, 352f)
            val viewport =
                if (shifted) PivotArcBounds(220f, 20f, 600f, 290f) else PivotArcBounds(180f, 20f, 560f, 290f)
            val glass = Rect(viewport.left, viewport.top, viewport.right, viewport.bottom)
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(TouchControllerID.GAMECUBE, SystemID.GAMECUBE),
                )
            val fitted =
                checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true)) {
                    "No standalone GameCube fit for the live-render fixture"
                }
            latestPlacement = fitted
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(),
            ) {
                Box(Modifier.requiredSize(780.dp, 360.dp).background(tokens.bezel).testTag("gc-live-deck")) {
                    CartdeckConsoleShell(
                        tokens,
                        glass,
                        Rect(0f, 0f, 780f, 360f),
                        true,
                        (fitted.controls.values + fitted.dock.targets.values)
                            .map { Rect(it.left, it.top, it.right, it.bottom) },
                    )
                    StandaloneGripArcHardware(fitted, tokens, true)
                    PadKit(
                        onInputEvents = {},
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        GripArcCombinedControls(fitted, standalone = true)
                    }
                    GripArcAccessory(
                        fitted.dock,
                        checkNotNull(standaloneGripFactory(SystemID.GAMECUBE, TouchControllerID.GAMECUBE)),
                        tokens,
                        fullscreenWithGamepad = false,
                        isLoading = false,
                        onPressed = { _, _, _ -> },
                        drawHousing = false,
                        inputLabels = StandaloneGripArcLayout.actionLabels(inventory),
                        typedActions = true,
                    )
                }
            }
        }

        fun hex(argb: Int): String = String.format("#%06X", 0xFFFFFF and argb)

        // Node capture forces a fresh render of the recomposed deck.
        // The capture is saved before any assertion reads it, so a
        // failure retains the actual pixels alongside the message.
        fun capture(name: String): Bitmap {
            compose.waitForIdle()
            val node = compose.onNodeWithTag("gc-live-deck")
            val bounds = node.getUnclippedBoundsInRoot()
            val bitmap =
                try {
                    node.captureToImage().asAndroidBitmap()
                } catch (failure: Throwable) {
                    // Node capture unsupported in this environment:
                    // force a fresh traversal, then draw the window.
                    compose.runOnIdle {
                        compose.activity.window.decorView
                            .requestLayout()
                        compose.activity.window.decorView
                            .invalidate()
                    }
                    compose.mainClock.advanceTimeBy(32L)
                    compose.waitForIdle()
                    lateinit var drawn: Bitmap
                    compose.runOnIdle {
                        drawn = Bitmap.createBitmap(780, 360, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(drawn)
                        canvas.translate(-bounds.left.value, -bounds.top.value)
                        compose.activity.window.decorView
                            .draw(canvas)
                    }
                    drawn
                }
            val folder = File("build/reports/gc01-menu-screens/griparc/live-deck")
            folder.mkdirs()
            File(folder, "$name.png").outputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            check(bitmap.width == 780 && bitmap.height == 360) {
                "Unexpected capture size ${bitmap.width}x${bitmap.height} for $name (node bounds $bounds)"
            }
            return bitmap
        }

        // The deck background is sampled from a chassis strip in the
        // left panel (below the D-pad, above the programmable seats,
        // clear of the aperture and every control): the dominant
        // colour of that strip. The strip is the panel face, which the
        // console shell paints with the edition's secondary colour
        // (ORIGINAL #1C2430, PINK #C873A0, GREEN #446F5C — measured
        // uniformly #1C2430 in the retained full-size render). A single
        // corner pixel is NOT the deck: the shell's chamfered octagon
        // starts 8dp in, so the corner samples the window behind it.
        fun chassisColour(
            bitmap: Bitmap,
            placement: GripArcCombinedPlacement,
        ): Int {
            val counts = HashMap<Int, Int>()
            val occupied = (placement.controls.values + placement.dock.targets.values).map { it.inset(2f) }
            // Expanded direction seats can enter the old witness strip.
            // Sample only its exposed panel face in both editions.
            for (x in 20..160 step 2) {
                for (y in 284..292 step 2) {
                    if (occupied.any { x.toFloat() in it.left..it.right && y.toFloat() in it.top..it.bottom }) continue
                    val pixel = bitmap.getPixel(x, y)
                    counts[pixel] = (counts[pixel] ?: 0) + 1
                }
            }
            check(counts.isNotEmpty()) { "No exposed chassis in the live-deck witness strip" }
            return counts.maxBy { it.value }.key
        }

        // Stage 1: the original edition, captured and saved first.
        val placementBefore = checkNotNull(latestPlacement)
        val menuBefore = placementBefore.controls.getValue("Menu")
        val analogBefore = placementBefore.controls.getValue("AnalogL")
        val tokensBefore = checkNotNull(latestTokens)
        val first = capture("gc-live-original")
        val background = chassisColour(first, placementBefore)
        val menuPixelBefore = first.getPixel(menuBefore.centerX.toInt(), menuBefore.centerY.toInt())

        // Stage 2: a live theme change. Recomposition must consume the
        // new edition's tokens before the recoloured capture is taken.
        val otherEdition = CartdeckEditionPreset.values().first { it != CartdeckEditionPreset.ORIGINAL }
        compose.runOnIdle { edition = otherEdition }
        compose.waitForIdle()
        val tokensThemed = checkNotNull(latestTokens)
        val second = capture("gc-live-recoloured")
        val themedBackground = chassisColour(second, placementBefore)
        val menuThemedPixel = second.getPixel(menuBefore.centerX.toInt(), menuBefore.centerY.toInt())

        // Stage 3: a live layout change (the aperture re-measured 40dp
        // to the right) moves the displayed controls. The rail Menu is
        // the pixel witness: it moves the full 40dp, so its old centre
        // is completely vacated — unlike the analogue cap, whose old
        // and new positions overlap, the stick is therefore asserted at
        // resolver level only.
        compose.runOnIdle { shifted = true }
        compose.waitForIdle()
        val shiftedPlacement = checkNotNull(latestPlacement)
        val analogAfter = shiftedPlacement.controls.getValue("AnalogL")
        val menuAfter = shiftedPlacement.controls.getValue("Menu")
        val third = capture("gc-live-shifted")
        val vacatedPixel = third.getPixel(menuBefore.centerX.toInt(), menuBefore.centerY.toInt())
        val menuNewPixel = third.getPixel(menuAfter.centerX.toInt(), menuAfter.centerY.toInt())

        // All three captures are saved; assertions evaluate them now.
        assertTrue(
            "Utility rail Menu control did not render below the aperture",
            menuPixelBefore != background,
        )
        assertTrue(
            "Recomposition did not consume the new edition tokens: " +
                "secondary stayed ${hex(tokensBefore.secondary.toArgb())} for $otherEdition",
            tokensThemed.secondary != tokensBefore.secondary,
        )
        assertTrue(
            "Theme change did not recolour the displayed deck: " +
                "ORIGINAL secondary ${hex(tokensBefore.secondary.toArgb())} -> " +
                "$otherEdition secondary ${hex(tokensThemed.secondary.toArgb())}, " +
                "measured strip ${hex(background)} -> ${hex(themedBackground)}, " +
                "captures in build/reports/gc01-menu-screens/griparc/live-deck",
            themedBackground != background,
        )
        assertTrue(
            "Utility rail Menu control missing after the theme change",
            menuThemedPixel != themedBackground,
        )
        assertTrue(
            "Layout change did not move the displayed analogue stick",
            analogAfter.centerX > analogBefore.centerX + 12f,
        )
        assertTrue(
            "Layout change did not move the rail Menu by the aperture shift",
            menuAfter.centerX > menuBefore.centerX + 30f,
        )
        assertTrue(
            "Old rail Menu position still drawn after the layout change",
            vacatedPixel != menuThemedPixel,
        )
        assertEquals(
            "Rail Menu did not render at its new position",
            menuThemedPixel,
            menuNewPixel,
        )
        first.recycle()
        second.recycle()
        third.recycle()
    }

    /**
     * C02-A regression (priority console 1): Nintendo 64 landscape must fit
     * through the generalised authored panels + utility rail, with its own
     * authentic arrangement — D-pad and analogue on the left panel, C-button
     * cluster and A/B on the right — and no legacy or compact route.
     */
    @Test
    fun n64LandscapeUsesAuthoredPanelsWithoutLegacyProjection() {
        val inventory =
            checkNotNull(StandaloneGripArcLayout.inventoryFor(TouchControllerID.N64, SystemID.N64))
        val safe = fixtureSafe(true)
        val viewport = fixtureViewport(SystemID.N64, true)
        val placement =
            checkNotNull(
                StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, true),
            ) { "N64 landscape did not fit its authored panels on the reference fixture" }
        assertTrue(placement.complete)
        assertEquals(
            StandaloneGripArcLayout.AUTHORED_LANDSCAPE_FIT,
            placement.standaloneGeometry?.fit,
        )
        val gap = 6f
        val leftPanel = PivotArcBounds(safe.left, safe.top, viewport.left - gap, safe.bottom)
        val rightPanel = PivotArcBounds(viewport.right + gap, safe.top, safe.right, safe.bottom)
        for (key in setOf("L", "D", "AnalogL", "Z")) {
            val target = placement.controls.getValue(key)
            assertTrue("$key is outside the left panel column", target.left >= leftPanel.left - 0.05f)
            assertTrue("$key is outside the left panel column", target.right <= leftPanel.right + 0.05f)
        }
        for (key in setOf("R", "CDirection", "B", "A")) {
            val target = placement.controls.getValue(key)
            assertTrue("$key is outside the right panel column", target.left >= rightPanel.left - 0.05f)
            assertTrue("$key is outside the right panel column", target.right <= rightPanel.right + 0.05f)
        }
        val display = viewport.inset(1.5f)
        val allTargets =
            placement.controls.values.toList() +
                placement.dock.targets.values
                    .toList()
        for (target in allTargets) {
            assertTrue("Target is outside the safe area: $target", target.inside(safe))
            assertTrue("Target overlaps the gameplay aperture: $target", !target.intersects(display))
        }
        assertTrue("D-pad was compact-shrunk", placement.controls.getValue("D").width >= 58f)
        assertTrue("Analogue stick was compact-shrunk", placement.controls.getValue("AnalogL").width >= 58f)
    }

    private val standaloneModes =
        listOf(
            SystemID.GBA to TouchControllerID.GBA,
            SystemID.GB to TouchControllerID.GB,
            SystemID.GBC to TouchControllerID.GB,
            SystemID.NES to TouchControllerID.NES,
            SystemID.SMS to TouchControllerID.SMS,
            SystemID.GG to TouchControllerID.GG,
            SystemID.NGP to TouchControllerID.NGP,
            SystemID.NGC to TouchControllerID.NGP,
            SystemID.PC_ENGINE to TouchControllerID.PCE,
            SystemID.PC_ENGINE to TouchControllerID.PCE_SIX,
            SystemID.SNES to TouchControllerID.SNES,
            SystemID.GENESIS to TouchControllerID.GENESIS_3,
            SystemID.GENESIS to TouchControllerID.GENESIS_6,
            SystemID.SEGACD to TouchControllerID.GENESIS_3,
            SystemID.SEGACD to TouchControllerID.GENESIS_6,
            SystemID.ATARI2600 to TouchControllerID.ATARI2600,
            SystemID.ATARI7800 to TouchControllerID.ATARI7800,
            SystemID.LYNX to TouchControllerID.LYNX,
            SystemID.PSP to TouchControllerID.PSP,
            SystemID.DREAMCAST to TouchControllerID.DREAMCAST,
            SystemID.GAMECUBE to TouchControllerID.GAMECUBE,
            SystemID.PSX to TouchControllerID.PSX,
            SystemID.PSX to TouchControllerID.PSX_DUALSHOCK,
            SystemID.NINTENDO_3DS to TouchControllerID.NINTENDO_3DS,
            SystemID.NDS to TouchControllerID.MELONDS,
            SystemID.WS to TouchControllerID.WS_LANDSCAPE,
            SystemID.WS to TouchControllerID.WS_PORTRAIT,
            SystemID.WSC to TouchControllerID.WS_LANDSCAPE,
            SystemID.WSC to TouchControllerID.WS_PORTRAIT,
            SystemID.FBNEO to TouchControllerID.ARCADE_2,
            SystemID.FBNEO to TouchControllerID.ARCADE_3,
            SystemID.FBNEO to TouchControllerID.ARCADE_4,
            SystemID.FBNEO to TouchControllerID.ARCADE_6,
            SystemID.MAME2003PLUS to TouchControllerID.ARCADE_2,
            SystemID.MAME2003PLUS to TouchControllerID.ARCADE_3,
            SystemID.MAME2003PLUS to TouchControllerID.ARCADE_4,
            SystemID.MAME2003PLUS to TouchControllerID.ARCADE_6,
            SystemID.N64 to TouchControllerID.N64,
            SystemID.XBOX to TouchControllerID.XBOX,
            SystemID.XBOX360 to TouchControllerID.XBOX360,
            SystemID.PLAYSTATION_2 to TouchControllerID.PSX_DUALSHOCK,
            SystemID.PLAYSTATION_3 to TouchControllerID.PSX_DUALSHOCK,
            SystemID.WII_U to TouchControllerID.WII_CLASSIC,
            SystemID.WII to TouchControllerID.WII_SIDEWAYS,
            SystemID.WII to TouchControllerID.WII_CLASSIC,
            SystemID.WII to TouchControllerID.GAMECUBE,
        ).map { (system, controller) -> Triple(system, controller, false) } +
            listOf(
                Triple(SystemID.PSP, TouchControllerID.PSP, true),
                Triple(SystemID.WII_U, TouchControllerID.WII_CLASSIC, true),
            )

    @Test
    fun wiiuNativeDeckRetainsGamePadAndProIdentity() {
        for (pro in listOf(false, true)) {
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(TouchControllerID.WII_CLASSIC, SystemID.WII_U, wiiuPro = pro),
                )
            val controls = inventory.controls.associateBy { it.key }
            assertEquals(!pro, "Screen" in controls)
            assertEquals(
                setOf("L", "R", "L2", "R2"),
                controls.values.filter { it.kind == NativeControlKind.SHOULDER }.map { it.key }.toSet(),
            )
            assertEquals("ZL", controls.getValue("L2").label)
            assertEquals("ZR", controls.getValue("R2").label)
            assertEquals("+", controls.getValue("Start").label)
            assertEquals("−", controls.getValue("Select").label)
            assertTrue(listOf("LS", "RS", "AnalogL", "AnalogR", "D", "A", "B", "X", "Y").all { it in controls })
            for (landscape in listOf(false, true)) {
                val viewport = fixtureViewport(SystemID.WII_U, landscape)
                val fitted =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandalone(
                            inventory,
                            fixtureSafe(landscape),
                            viewport,
                            landscape,
                        ),
                    )
                assertTrue(fitted.complete)
                assertTrue(fitted.controls.getValue("AnalogL").centerY < fitted.controls.getValue("D").centerY)
                assertTrue(fitted.controls.getValue("AnalogR").centerY < fitted.controls.getValue("X").centerY)
                assertTrue(GripArcMaximumSize.usesWiiuCaps(fitted))
                assertTrue(fitted.controls.values.none { it.intersects(viewport.inset(1.5f)) })
            }
        }
    }

    @Test
    fun vitaNativeInventoryAndTransportUseExactlySupportedInputs() {
        val inventory = VitaControlContract.inventory()
        val expected = setOf("D", "A", "B", "X", "Y", "L", "R", "Select", "Start", "Menu", "AnalogL", "AnalogR")
        assertEquals(expected, inventory.controls.map { it.key }.toSet())
        assertEquals(
            inventory,
            StandaloneGripArcLayout.inventoryFor(TouchControllerID.PSX_DUALSHOCK, SystemID.PLAYSTATION_VITA),
        )
        assertTrue(inventory.controls.all { it.pressCode == null })
        assertEquals(
            setOf(
                ComposeTouchLayouts.MOTION_SOURCE_DPAD,
                ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK,
                ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK,
            ),
            inventory.controls.mapNotNull { it.motionSource }.toSet(),
        )
        val buttons = inventory.controls.mapNotNull { it.keyCode }.toSet() - KeyEvent.KEYCODE_BUTTON_MODE
        val labels = StandaloneGripArcLayout.actionLabels(inventory)
        assertEquals(buttons, labels.keys)
        assertEquals("Circle", labels[KeyEvent.KEYCODE_BUTTON_A])
        assertEquals("Cross", labels[KeyEvent.KEYCODE_BUTTON_B])
        assertEquals("Triangle", labels[KeyEvent.KEYCODE_BUTTON_X])
        assertEquals("Square", labels[KeyEvent.KEYCODE_BUTTON_Y])
        assertEquals("L", labels[KeyEvent.KEYCODE_BUTTON_L1])
        assertEquals("R", labels[KeyEvent.KEYCODE_BUTTON_R1])
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, VitaControlContract.nativeAndroidKey(KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, VitaControlContract.nativeAndroidKey(KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(KeyEvent.KEYCODE_BUTTON_Y, VitaControlContract.nativeAndroidKey(KeyEvent.KEYCODE_BUTTON_X))
        assertEquals(KeyEvent.KEYCODE_BUTTON_X, VitaControlContract.nativeAndroidKey(KeyEvent.KEYCODE_BUTTON_Y))
        assertTrue(buttons.all { VitaControlContract.nativeAndroidKey(it) != null })
        val unsupportedKeys =
            listOf(
                KeyEvent.KEYCODE_BUTTON_L2,
                KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_BUTTON_THUMBL,
                KeyEvent.KEYCODE_BUTTON_THUMBR,
                KeyEvent.KEYCODE_BUTTON_MODE,
            )
        for (unsupported in unsupportedKeys) {
            assertNull(VitaControlContract.nativeAndroidKey(unsupported))
        }
        val dualShock = checkNotNull(NativeControlInventory.forController(TouchControllerID.PSX_DUALSHOCK))
        assertTrue(dualShock.controls.any { it.key == "L2" })
        assertTrue(dualShock.controls.any { it.key == "R2" })
    }

    @Test
    fun vitaMotionArcFitsBothApprovedStickDesignsAndPreservesEveryNativeInput() {
        val inventory = VitaControlContract.inventory()
        val cases =
            listOf(
                Triple(PivotArcBounds(8f, 8f, 385f, 844f), PivotArcBounds(22f, 76f, 371f, 272.3125f), false),
                Triple(PivotArcBounds(8f, 24f, 352f, 700f), PivotArcBounds(22f, 76f, 338f, 253.75f), false),
                Triple(PivotArcBounds(8f, 8f, 844f, 385f), PivotArcBounds(225f, 25f, 627f, 251.125f), true),
                Triple(PivotArcBounds(24f, 8f, 696f, 352f), PivotArcBounds(138f, 25f, 582f, 274.75f), true),
            )
        for ((safe, preferred, landscape) in cases) {
            for (stick in MotionArcCapabilityRegistry.Stick.entries) {
                val profile =
                    MotionArcCapabilityRegistry.NativeProfile(
                        enabled = true,
                        preset = MotionArcCapabilityRegistry.Preset.CUSTOM,
                        customStick = stick,
                    )
                val viewport =
                    checkNotNull(
                        VitaControllerGeometry.fit(
                            inventory,
                            safe,
                            preferred,
                            landscape,
                            profile,
                            null,
                            PivotArcSettings(),
                        ),
                    ) { "Vita MotionARC must fit landscape=$landscape stick=$stick safe=$safe" }
                val definition = MotionArcDualEntryLayout.native(landscape, stick, SystemID.PLAYSTATION_VITA)
                val fit = checkNotNull(MotionArcDualEntryLayout.fit(safe, viewport, landscape, definition))
                val replaced = if (stick == MotionArcCapabilityRegistry.Stick.LEFT) "AnalogL" else "AnalogR"
                val expected = VitaControlContract.seatKeys - replaced + setOf("AimEntry", "ActionEntry")
                assertEquals(expected, fit.bounds.keys)
                assertEquals(expected, fit.visuals.keys)
                assertTrue(viewport.inside(safe, tolerance = 0f))
                assertEquals(16f / 9f, viewport.width / viewport.height, 0.001f)
                val targets = fit.bounds.values.toList()
                assertTrue(targets.all { it.inside(safe) && !it.intersects(viewport.inset(1.5f)) })
                assertTrue(targets.all { it.width >= 48f && it.height >= 48f })
                assertTrue(
                    targets.indices.all { index ->
                        (index + 1 until targets.size).none { targets[index].intersects(targets[it]) }
                    },
                )
            }
        }
    }

    @Test
    fun vitaPivotArcUsesApprovedPortraitGeometryAndRestoresSavedModeAfterRotation() {
        val inventory = VitaControlContract.inventory()
        val pivot =
            checkNotNull(
                PivotArcSoloProfiles.forNativeHost(SystemID.PLAYSTATION_VITA, TouchControllerID.PSX_DUALSHOCK),
            )
        val safe = PivotArcBounds(8f, 32f, 385f, 820f)
        val preferred = PivotArcBounds(22f, 76f, 371f, 272.3125f)
        val expected = VitaControlContract.seatKeys + setOf("HoldA", "HoldB", "HoldX", "HoldY")
        assertEquals(expected, pivot.seats.map { it.id }.toSet())
        for (hand in PivotArcHand.entries) {
            val settings = PivotArcSettings(hand = hand)
            val viewport =
                checkNotNull(VitaControllerGeometry.fit(inventory, safe, preferred, false, null, pivot, settings))
            val fit =
                PivotArcSoloSolver.resolve(pivot, safe, viewport, hand == PivotArcHand.LEFT, 0f, 0f, false)
                    as PivotArcResolution.Fits
            assertEquals(expected, fit.placement.controls.keys)
            val targets = fit.placement.controls.values.toList()
            assertTrue(targets.all { it.inside(safe) && !it.intersects(viewport.inset(1.5f)) })
            assertTrue(
                targets.indices.all { index ->
                    (index + 1 until targets.size).none { targets[index].intersects(targets[it]) }
                },
            )
        }
        val saved = GripArcProfile(mode = ArcControlMode.PIVOTARC)
        assertEquals(ArcControlMode.STANDARD, VitaControllerGeometry.orientationMode(saved.mode, true))
        assertEquals(ArcControlMode.PIVOTARC, VitaControllerGeometry.orientationMode(saved.mode, false))
        assertEquals(ArcControlMode.PIVOTARC, saved.mode)
        assertEquals(
            ArcControlMode.STANDARD_GRIPARC,
            VitaControllerGeometry.orientationMode(ArcControlMode.STANDARD_GRIPARC, true),
        )
    }

    @Test
    fun vitaMeasuredAperturePreservesApprovedSeatGeometryInBothOrientations() {
        val inventory = VitaControlContract.inventory()
        val cases =
            listOf(
                Triple(PivotArcBounds(8f, 8f, 385f, 844f), PivotArcBounds(22f, 76f, 371f, 272.3125f), false),
                Triple(PivotArcBounds(8f, 24f, 352f, 700f), PivotArcBounds(22f, 76f, 338f, 253.75f), false),
                Triple(PivotArcBounds(8f, 8f, 844f, 385f), PivotArcBounds(225f, 25f, 627f, 251.125f), true),
                Triple(PivotArcBounds(24f, 8f, 696f, 352f), PivotArcBounds(138f, 25f, 582f, 274.75f), true),
            )
        for ((safe, preferred, landscape) in cases) {
            val viewport =
                checkNotNull(StandaloneGripArcLayout.fitVitaAperture(inventory, safe, preferred, landscape)) {
                    "Approved Vita deck must fit safe=$safe preferred=$preferred landscape=$landscape"
                }
            val placement =
                checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, landscape))
            assertTrue(viewport.inside(safe, tolerance = 0f))
            assertTrue(viewport.width <= preferred.width + 0.001f)
            assertEquals(16f / 9f, viewport.width / viewport.height, 0.001f)
            assertTrue(placement.complete)
            assertEquals(inventory.inputIds, placement.observedInputIds)
            assertEquals(VitaControlContract.seatKeys, placement.controls.keys)
            assertEquals(setOf(1, 2, 3, 4), placement.dock.targets.keys)
            assertEquals(viewport, placement.standaloneGeometry?.viewport)
            val targets = placement.controls.values.toList() + placement.dock.targets.values
            assertTrue(targets.all { it.inside(safe) && !it.intersects(viewport.inset(1.5f)) })
            assertTrue(
                targets.indices.all { index ->
                    (index + 1 until targets.size).none { targets[index].intersects(targets[it]) }
                },
            )
        }
        val impossible = PivotArcBounds(0f, 0f, 120f, 120f)
        assertNull(StandaloneGripArcLayout.fitVitaAperture(inventory, impossible, impossible, false))
    }

    @Test
    fun vitaGripArcFitsSharedHostWithoutUnsupportedDualShockSeats() {
        val inventory =
            checkNotNull(
                StandaloneGripArcLayout.inventoryFor(
                    TouchControllerID.PSX_DUALSHOCK,
                    SystemID.PLAYSTATION_VITA,
                ),
            )
        val expected = setOf("L", "R", "D", "X", "A", "B", "Y", "Select", "Menu", "Start", "AnalogL", "AnalogR")
        assertEquals(expected, inventory.controls.map { it.key }.toSet())
        val fixtures =
            listOf(
                Triple(PivotArcBounds(8f, 8f, 385f, 844f), PivotArcBounds(22f, 70f, 371f, 290f), false),
                Triple(PivotArcBounds(8f, 8f, 844f, 385f), PivotArcBounds(225f, 25f, 627f, 251f), true),
            )
        for ((safe, viewport, landscape) in fixtures) {
            val placement =
                checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, landscape)) {
                    "Vita shared layout must fit landscape=$landscape"
                }
            assertTrue(placement.complete)
            assertEquals(expected, placement.controls.keys)
            assertEquals(inventory.inputIds, placement.observedInputIds)
            assertEquals(setOf(1, 2, 3, 4), placement.dock.targets.keys)
            val targets = placement.controls.values.toList() + placement.dock.targets.values
            assertTrue(targets.all { it.inside(safe) && !it.intersects(viewport.inset(1.5f)) })
            assertTrue(
                targets.indices.all { index ->
                    (index + 1 until targets.size).none { targets[index].intersects(targets[it]) }
                },
            )
        }
    }

    @Test
    fun n64GripArcFitsCompactMeasuredHandsetWithoutDroppingControls() {
        val inventory =
            checkNotNull(StandaloneGripArcLayout.inventoryFor(TouchControllerID.N64, SystemID.N64))
        val fixtures =
            listOf(
                Triple(PivotArcBounds(8f, 32f, 352f, 700f), PivotArcBounds(22f, 84f, 338f, 390f), false),
                Triple(PivotArcBounds(24f, 8f, 656f, 312f), PivotArcBounds(142f, 20f, 538f, 250f), true),
            )
        for ((safe, viewport, landscape) in fixtures) {
            val placement =
                checkNotNull(StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, landscape))
            assertEquals(StandaloneGripArcLayout.N64_COMPACT_FIT, placement.standaloneGeometry?.fit)
            assertTrue(placement.complete)
            assertEquals(inventory.inputIds, placement.observedInputIds)
            assertEquals(setOf(1, 2, 3, 4), placement.dock.targets.keys)
            assertEquals(viewport, placement.standaloneGeometry?.viewport)
            val all = placement.controls.values.toList() + placement.dock.targets.values
            // Float subtraction at fractional row centres can produce 47.999996dp for a nominal 48dp target.
            val tolerance = 0.001f
            val namedTargets = placement.controls + placement.dock.targets.mapKeys { "program:${it.key}" }
            for ((key, target) in namedTargets) {
                assertTrue(
                    "landscape=$landscape $key: ${target.width} x ${target.height}dp, safe=$safe, target=$target",
                    target.width >= 48f - tolerance && target.height >= 48f - tolerance && target.inside(safe),
                )
            }
            assertTrue(all.none { it.intersects(viewport.inset(1.5f)) })
            assertTrue(
                all.indices.all { index ->
                    (index + 1 until all.size).none { all[index].intersects(all[it]) }
                },
            )
            for (key in listOf("D", "AnalogL", "CDirection")) {
                val target = placement.controls.getValue(key)
                assertTrue(
                    "landscape=$landscape $key: ${target.width} x ${target.height}dp",
                    target.width >= 56f - tolerance && target.height >= 56f - tolerance,
                )
            }
            assertTrue(GripArcMaximumSize.thumbDiameter(placement, "AnalogL") >= 37f)
            assertEquals(
                3,
                inventory.controls.filter { it.motionSource != null }.map { it.motionSource }.distinct().size,
            )
        }
    }

    @Test
    fun reflowPreservesInventoryAndIncreasesVisibleControls() {
        val measurements = File("build/reports/direction.csv")
        checkNotNull(measurements.parentFile).mkdirs()
        measurements.writeText("system,profile,landscape,alternate,key,hitBefore,hitAfter,visualBefore,visualAfter\n")
        val modes =
            standaloneModes.filterNot { it.first == SystemID.PLAYSTATION_3 } +
                listOf(
                    Triple(SystemID.PLAYSTATION_VITA, TouchControllerID.PSX_DUALSHOCK, false),
                    Triple(SystemID.WII, TouchControllerID.WII_NUNCHUK, false),
                    Triple(SystemID.WII, TouchControllerID.WII_NUNCHUK, true),
                )
        for ((system, controller, alternate) in modes) {
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(
                        controller,
                        system,
                        wiiuPro = system == SystemID.WII_U && alternate,
                        wiiPointerStick = !alternate,
                    ),
                )
            for (landscape in listOf(false, true)) {
                val safe = fixtureSafe(landscape)
                val viewport = fixtureViewport(system, landscape)
                val before =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandaloneBaseline(
                            inventory,
                            safe,
                            viewport,
                            landscape,
                            alternate,
                        ),
                    )
                val after =
                    checkNotNull(
                        StandaloneGripArcLayout.resolveStandalone(
                            inventory,
                            safe,
                            viewport,
                            landscape,
                            alternate,
                        ),
                    )
                val label = "$system / $controller / landscape=$landscape / alternate=$alternate"
                val shipped = GripArcMaximumSize.apply(before, landscape)
                assertTrue(label, after.complete)
                assertEquals(label, before.native, after.native)
                assertEquals(label, before.dock.copy(targets = after.dock.targets), after.dock)
                assertEquals(label, before.dock.targets.keys, after.dock.targets.keys)
                for ((id, rect) in after.dock.targets) {
                    assertEquals(label, before.dock.targets.getValue(id).width, rect.width, 0.01f)
                }
                assertEquals(label, before.standaloneGeometry, after.standaloneGeometry)
                assertEquals(label, before.controls.keys, after.controls.keys)
                val all = after.controls.values.toList() + after.dock.targets.values
                assertTrue(label, all.all { it.inside(safe) && !it.intersects(viewport.inset(1.5f)) })
                assertTrue(
                    label,
                    all.indices.all { index ->
                        (index + 1 until all.size).none { all[index].intersects(all[it]) }
                    },
                )
                for (spec in inventory.controls) {
                    val key = spec.key
                    val old = before.controls.getValue(key)
                    val target = after.controls.getValue(key)
                    val oldVisual = before.visuals.getValue(key)
                    val visual = after.visuals.getValue(key)
                    assertTrue(label, target.width >= old.width - 0.01f && target.height >= old.height - 0.01f)
                    assertTrue(label, visual.w >= oldVisual.w - 0.01f && visual.h >= oldVisual.h - 0.01f)
                    assertTrue(label, visual.w <= target.width + 0.01f && visual.h <= target.height + 0.01f)
                    if (spec.kind == NativeControlKind.DPAD || spec.kind == NativeControlKind.ANALOG) {
                        val prior = shipped.controls.getValue(key)
                        val cap = shipped.visuals.getValue(key)
                        assertTrue(label, target.width >= prior.width - 0.01f && visual.w >= cap.w - 0.01f)
                        measurements.appendText(
                            "$system,$controller,$landscape,$alternate,$key," +
                                "${prior.width},${target.width},${cap.w},${visual.w}\n",
                        )
                    } else {
                        assertEquals(label, shipped.visuals.getValue(key), visual)
                        assertEquals(label, shipped.controls.getValue(key).width, target.width, 0.01f)
                    }
                }
            }
        }
    }

    @Test
    fun reportStandaloneCoverageAgainstLockedDesignManifest() {
        val relative = "docs/engineering/gc01/griparc-design-packets/manifest.json"
        val manifest =
            JSONObject(
                listOf(File(relative), File("..", relative)).first(File::isFile).readText(),
            )
        val declared =
            manifest
                .getJSONArray("systems")
                .entries()
                .flatMap { system ->
                    val id = SystemID.valueOf(system.getString("id"))
                    val variants =
                        system.optJSONArray("variants")?.entries()?.map { it.getString("id") } ?: listOf("base")
                    variants.map { id to it }
                }.toSet()
        assertEquals(50, declared.size)
        assertEquals(32, declared.map { it.first }.toSet().size)

        val fixtures =
            standaloneModes.associateBy { (system, controller, alternate) ->
                val variant =
                    when (controller) {
                        TouchControllerID.PCE -> "digital2"
                        TouchControllerID.PSX -> "digital"
                        TouchControllerID.PSX_DUALSHOCK -> if (system == SystemID.PSX) "dualshock" else "base"
                        TouchControllerID.WII_CLASSIC ->
                            if (system == SystemID.WII) {
                                "classic"
                            } else if (alternate) {
                                "pro"
                            } else {
                                "gamepad"
                            }
                        TouchControllerID.WII_SIDEWAYS -> "sideways"
                        TouchControllerID.GAMECUBE -> if (system == SystemID.WII) "gamecube" else "base"
                        TouchControllerID.PSP -> if (alternate) "analogue_primary" else "dpad_primary"
                        TouchControllerID.WS_PORTRAIT -> "guest_vertical"
                        TouchControllerID.WS_LANDSCAPE -> "guest_horizontal"
                        TouchControllerID.GENESIS_3 -> "digital3"
                        TouchControllerID.ARCADE_2 -> "digital2"
                        TouchControllerID.ARCADE_3 -> "digital3"
                        TouchControllerID.ARCADE_4 -> "digital4"
                        TouchControllerID.GENESIS_6, TouchControllerID.ARCADE_6, TouchControllerID.PCE_SIX -> "digital6"
                        else -> "base"
                    }
                system to variant
            }
        assertEquals(standaloneModes.size, fixtures.size)
        assertTrue("Fixture has no design authority", declared.containsAll(fixtures.keys))
        val problems = mutableListOf<String>()
        val report =
            declared.map { key ->
                val (system, variant) = key
                val fixture = fixtures[key]
                val controller = fixture?.second
                val registration = supportsStandaloneGripActions(system) && StandaloneGripArcLayout.supports(controller)
                val preset = fixture?.let { standaloneGripFactory(system, controller) }
                val inventory =
                    controller?.let {
                        StandaloneGripArcLayout.inventoryFor(
                            it,
                            system,
                            wiiuPro = system == SystemID.WII_U && fixture?.third == true,
                        )
                    }
                val portrait =
                    inventory?.let {
                        StandaloneGripArcLayout.resolveStandalone(
                            it,
                            fixtureSafe(false),
                            fixtureViewport(system, false),
                            false,
                            fixture?.third == true,
                        )
                    }
                val landscape =
                    inventory?.let {
                        StandaloneGripArcLayout.resolveStandalone(
                            it,
                            fixtureSafe(true),
                            fixtureViewport(system, true),
                            true,
                            fixture?.third == true,
                        )
                    }
                val nativeRoute =
                    when (system) {
                        SystemID.XBOX -> controller == TouchControllerID.XBOX
                        SystemID.XBOX360 -> controller == TouchControllerID.XBOX360
                        SystemID.PLAYSTATION_2, SystemID.PLAYSTATION_3 -> controller == TouchControllerID.PSX_DUALSHOCK
                        SystemID.WII_U -> controller == TouchControllerID.WII_CLASSIC
                        else ->
                            controller != null &&
                                GameSystem.findById(system.dbname).systemCoreConfigs.any { config ->
                                    config.controllerConfigs[0].orEmpty().any { it.touchControllerID == controller }
                                }
                    }
                val renderer = portrait?.complete == true && landscape?.complete == true
                val dispatch =
                    nativeRoute &&
                        inventory?.controls?.all {
                            it.keyCode != null || it.motionSource != null
                        } == true
                val checks =
                    linkedMapOf(
                        "registration" to registration,
                        "preset" to (preset != null),
                        "portrait" to (portrait != null),
                        "landscape" to (landscape != null),
                        // C02-A: landscape must come from an authored route —
                        // never the legacy projection or compact fallback.
                        "landscapeAuthored" to
                            (
                                landscape == null ||
                                    landscape.standaloneGeometry?.fit in
                                    setOf(
                                        "uniform chassis transform",
                                        StandaloneGripArcLayout.AUTHORED_LANDSCAPE_FIT,
                                        StandaloneGripArcLayout.GAMECUBE_LANDSCAPE_FIT,
                                    )
                            ),
                        // C05-B: portrait must also come from the authored
                        // transform — never the legacy projection or the
                        // compact directional fallback.
                        "portraitAuthored" to
                            (
                                portrait == null ||
                                    portrait.standaloneGeometry?.fit == "uniform chassis transform"
                            ),
                        "renderer" to renderer,
                        "dispatchRegistration" to dispatch,
                    )
                if (fixture != null && checks.containsValue(false)) problems += "$system/$variant $checks"
                JSONObject(checks + mapOf("system" to system.name, "configuration" to variant))
                    .put("portraitGeometry", geometryEvidence(system, false, portrait))
                    .put("landscapeGeometry", geometryEvidence(system, true, landscape))
            }
        val folder = File("build/reports/gc01-menu-screens/griparc")
        folder.mkdirs()
        File(folder, "standalone-manifest-coverage.json").writeText(JSONArray(report).toString(2))
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun geometryEvidence(
        system: SystemID,
        wide: Boolean,
        placement: GripArcCombinedPlacement?,
    ): JSONObject {
        fun bounds(rect: PivotArcBounds) = JSONArray(listOf(rect.left, rect.top, rect.right, rect.bottom))
        val geometry = placement?.standaloneGeometry
        val evidence =
            JSONObject()
                .put("units", "dp")
                .put("fixture", "reference handheld, no device measurements")
                .put("safe", bounds(fixtureSafe(wide)))
                .put("viewport", bounds(fixtureViewport(system, wide)))
        if (placement == null || geometry == null) return evidence.put("fit", "unregistered or no fit")
        val touches = placement.controls + placement.dock.targets.mapKeys { (slot, _) -> "program:$slot" }
        val caps = placement.visuals + placement.dock.visuals.mapKeys { (slot, _) -> "program:$slot" }
        val routes =
            placement.native.controls.associate { control ->
                control.key to
                    JSONObject()
                        .put("keyCode", control.keyCode ?: JSONObject.NULL)
                        .put("motionSource", control.motionSource ?: JSONObject.NULL)
            }
        return evidence
            .put("fit", geometry.fit)
            .put("panel", bounds(placement.dock.housing))
            .put("authoredPanelSize", JSONArray(listOf(geometry.reference.w, geometry.reference.h)))
            .put("authoredSeats", JSONObject(geometry.authoredSeats.mapValues { bounds(it.value) }))
            .put("touchTargets", JSONObject(touches.mapValues { bounds(it.value) }))
            .put("capSizes", JSONObject(caps.mapValues { JSONArray(listOf(it.value.w, it.value.h)) }))
            .put("configuredNativeRoutes", JSONObject(routes))
            .put(
                "analogueThumbCapDiameter",
                JSONObject(
                    placement.native.controls
                        .filter { it.kind == com.swordfish.touchinput.radial.settings.NativeControlKind.ANALOG }
                        .associate { it.key to (placement.visuals.getValue(it.key).w * 0.52f) },
                ),
            )
    }

    private fun JSONArray.entries(): List<JSONObject> = (0 until length()).map(::getJSONObject)

    private fun fixtureSafe(wide: Boolean) =
        if (wide) PivotArcBounds(8f, 8f, 732f, 352f) else PivotArcBounds(8f, 8f, 385f, 844f)

    private fun fixtureViewport(
        system: SystemID,
        wide: Boolean,
    ) = when {
        wide -> PivotArcBounds(180f, 20f, 560f, 290f)
        system in setOf(SystemID.NDS, SystemID.NINTENDO_3DS) -> PivotArcBounds(22f, 84f, 371f, 484f)
        else -> PivotArcBounds(22f, 84f, 371f, 340f)
    }

    private fun renderStandaloneFixtures(wide: Boolean) {
        // Vita uses the existing Sony artwork and its fitted aperture, not the
        // separate catalogue of previously captured console fixtures.
        val modes = standaloneModes + Triple(SystemID.PLAYSTATION_VITA, TouchControllerID.PSX_DUALSHOCK, false)
        val width = if (wide) 740 else 393
        val height = if (wide) 360 else 852
        val root = Rect(0f, 0f, width.toFloat(), height.toFloat())
        val safe = fixtureSafe(wide)
        val motion = mutableStateOf(modes.first())
        compose.setContent {
            val (system, id, analogPrimary) = motion.value
            val tokens = compose.activity.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL)
            val preferred = fixtureViewport(system, wide)
            val inventory =
                checkNotNull(
                    StandaloneGripArcLayout.inventoryFor(
                        id,
                        system,
                        wiiuPro = system == SystemID.WII_U && analogPrimary,
                    ),
                )
            val viewport =
                if (system == SystemID.PLAYSTATION_VITA) {
                    val vitaPreferred =
                        if (wide) {
                            PivotArcBounds(169f, 25f, 571f, 251.125f)
                        } else {
                            PivotArcBounds(22f, 76f, 371f, 272.3125f)
                        }
                    checkNotNull(StandaloneGripArcLayout.fitVitaAperture(inventory, safe, vitaPreferred, wide))
                } else {
                    preferred
                }
            val glass = Rect(viewport.left, viewport.top, viewport.right, viewport.bottom)
            val fitted =
                checkNotNull(
                    StandaloneGripArcLayout.resolveStandalone(inventory, safe, viewport, wide, analogPrimary),
                ) {
                    "No standalone fit for $system / $id, landscape=$wide"
                }
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(),
            ) {
                Box(Modifier.requiredSize(width.dp, height.dp).background(tokens.bezel).testTag("standalone-deck")) {
                    CartdeckConsoleShell(
                        tokens,
                        glass,
                        root,
                        wide,
                        (fitted.controls.values + fitted.dock.targets.values)
                            .map { Rect(it.left, it.top, it.right, it.bottom) },
                    )
                    StandaloneGripArcHardware(fitted, tokens, wide)
                    PadKit(
                        onInputEvents = {},
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        GripArcCombinedControls(fitted, standalone = true)
                    }
                    GripArcAccessory(
                        fitted.dock,
                        checkNotNull(standaloneGripFactory(system, id)),
                        tokens,
                        fullscreenWithGamepad = false,
                        isLoading = false,
                        onPressed = { _, _, _ -> },
                        drawHousing = false,
                        inputLabels = StandaloneGripArcLayout.actionLabels(inventory),
                        typedActions = true,
                    )
                }
            }
        }
        val folder = File("build/reports/gc01-menu-screens/griparc/standalone-full-size")
        folder.mkdirs()
        for (mode in modes) {
            val (system, controller, analogPrimary) = mode
            compose.runOnIdle { motion.value = mode }
            val rect = compose.onNodeWithTag("standalone-deck").getUnclippedBoundsInRoot()
            if (system == SystemID.PLAYSTATION_VITA) {
                listOf("Menu", "Select", "Start").forEach { name ->
                    compose.onNodeWithContentDescription(name, useUnmergedTree = true).assertIsDisplayed()
                }
            }
            if (wide) {
                val brandNodes = compose.onAllNodesWithContentDescription("CARTDECK").fetchSemanticsNodes()
                assertTrue(
                    "Landscape GripARC must not draw a top wordmark: $system / $controller",
                    brandNodes.all { it.boundsInRoot.top >= height / 2f },
                )
            }
            compose.runOnIdle {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    canvas.translate(-rect.left.value, -rect.top.value)
                    compose.activity.window.decorView
                        .draw(canvas)
                    val orientation = if (wide) "landscape" else "portrait"
                    val priority =
                        when {
                            system == SystemID.WII_U && analogPrimary -> "-pro"
                            analogPrimary -> "-analogue"
                            else -> ""
                        }
                    File(folder, "${system.name.lowercase()}-${controller.name.lowercase()}$priority-$orientation.png")
                        .outputStream()
                        .use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pspPivotArcRendersAndDispatchesAnIndependentAnalogStick() {
        val manifest = GripArcManifest.parse(File("src/main/assets/griparc/griparc-v22-manifest.json").readText())
        val baseline =
            PivotArcLayoutProfile.parse(
                File("src/main/assets/pivotarc/candidate-c-baseline.json").readText(),
            )
        val device = ControlDeckDeviceFixture(393f, 852f)
        val side = GripArcSide.RIGHT
        val result =
            CompositeControlDeckSolver.resolve(manifest, baseline, SystemID.PSP, device.safe, device.viewport, side)
        val joint = (result as CompositeDeckResolution.Fits).placement
        val motions = java.util.concurrent.CopyOnWriteArrayList<Offset>()
        compose.setContent {
            val tokens = compose.activity.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL)
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(),
            ) {
                Box(Modifier.requiredSize(393.dp, 852.dp).testTag("psp-pivotarc")) {
                    PadKit(
                        onInputEvents = { events ->
                            events.filterIsInstance<InputEvent.ContinuousDirection>().forEach { event ->
                                dispatchPadKitDirection(event.id, event.direction) { id, x, y ->
                                    if (id == ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK) motions.add(Offset(x, y))
                                }
                            }
                        },
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        CompositeControlDeckHousing(joint, tokens)
                        PivotArcControlGroup(joint.pivot, SystemID.PSP, emptySet(), tokens.accent, {}, combined = true)
                        GripArcAccessory(
                            joint.dock,
                            GripArcProfile(ArcControlMode.PIVOTARC_GRIPARC, side, 4),
                            tokens,
                            fullscreenWithGamepad = false,
                            isLoading = false,
                            onPressed = { _, _, _ -> },
                            drawHousing = false,
                        )
                    }
                }
            }
        }
        val analog = compose.onNodeWithContentDescription("Analog stick")
        analog.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        for (slot in 1..4) compose.onNodeWithTag("griparc-slot-$slot").assertIsDisplayed()
        compose.onNodeWithTag("griparc-engraving").assertIsDisplayed().assertHeightIsAtLeast(16.dp)
        val seat = joint.pivot.controls.getValue("Analog")
        val stickCenter = Offset(seat.centerX, seat.centerY)
        val deck = compose.onNodeWithTag("psp-pivotarc")
        deck.performTouchInput { down(stickCenter) }
        compose.runOnIdle { assertTrue("Analog down did not reach PadKit: $motions", motions.isNotEmpty()) }
        deck.performTouchInput { moveTo(stickCenter + Offset(22f, 18f)) }
        compose.runOnIdle {
            assertTrue(
                "Expected a finite diagonal before release, received $motions",
                motions.any { it.x.isFinite() && it.y.isFinite() && it.x != 0f && it.y != 0f },
            )
        }
        deck.performTouchInput { up() }
        compose.runOnIdle {
            val last = motions.last()
            assertTrue("Expected a neutral release, received $motions", last.x == 0f && last.y == 0f)
        }
        val rect = compose.onNodeWithTag("psp-pivotarc").getUnclippedBoundsInRoot()
        compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(393, 852, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-rect.left.value, -rect.top.value)
            compose.activity.window.decorView
                .draw(canvas)
            val image = File("build/reports/gc01-menu-screens/griparc", "psp-pivotarc-griparc.png")
            image.parentFile!!.mkdirs()
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun dsPivotArcRendersAndDispatchesTheSelectedCoresNativeAuxiliaries() {
        val baseline =
            PivotArcLayoutProfile.parse(
                File("src/main/assets/pivotarc/candidate-c-baseline.json").readText(),
            )
        val safe = PivotArcBounds(8f, 8f, 385f, 844f)
        val viewport = PivotArcBounds(22f, 36f, 371f, 452f)
        val result =
            PivotArcPositionSolver.resolve(
                baseline,
                PivotArcLayoutProfile.activeFor(SystemID.NDS).orEmpty(),
                safe,
                viewport,
                false,
                0f,
                0f,
                false,
            ) as PivotArcResolution.Fits
        val placement = result.placement
        val controller = mutableStateOf(TouchControllerID.MELONDS)
        val buttons = mutableListOf<InputEvent.Button>()
        compose.setContent {
            val tokens = compose.activity.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL)
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(),
            ) {
                Box(Modifier.requiredSize(393.dp, 852.dp).testTag("ds-pivotarc")) {
                    PadKit(
                        onInputEvents = { buttons.addAll(it.filterIsInstance<InputEvent.Button>()) },
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        PivotArcControlGroup(
                            placement,
                            SystemID.NDS,
                            emptySet(),
                            tokens.accent,
                            {},
                            touchController = controller.value,
                        )
                    }
                }
            }
        }
        val deck = compose.onNodeWithTag("ds-pivotarc")
        for (backend in listOf(TouchControllerID.MELONDS, TouchControllerID.DESMUME)) {
            compose.runOnIdle { controller.value = backend }
            for (key in listOf("Mic", "Lid")) {
                compose
                    .onNodeWithContentDescription(
                        key,
                    ).assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                val bounds = placement.controls.getValue(key)
                val code = pivotArcDsAuxiliaryKey(backend, key)
                deck.performTouchInput { down(Offset(bounds.centerX, bounds.centerY)) }
                compose.runOnIdle {
                    assertTrue(
                        "$backend $key should press $code: $buttons",
                        buttons.last().let { it.id == code && it.pressed },
                    )
                }
                deck.performTouchInput { up() }
                compose.runOnIdle {
                    assertTrue(
                        "$backend $key should release $code: $buttons",
                        buttons.last().let { it.id == code && !it.pressed },
                    )
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun portraitFixtureRendersNativeControlsAndFourAccessoryTargetsTogether() {
        val manifest = GripArcManifest.parse(File("src/main/assets/griparc/griparc-v22-manifest.json").readText())
        val baseline =
            PivotArcLayoutProfile.parse(
                File("src/main/assets/pivotarc/candidate-c-baseline.json").readText(),
            )
        val device = ControlDeckDeviceFixture(393f, 852f)
        val native = NativeControlInventory.forController(TouchControllerID.GBA)!!
        var mode by mutableStateOf(ArcControlMode.STANDARD_GRIPARC)
        val side = GripArcSide.RIGHT
        val standard =
            GripArcCombinedLayout.resolveDockFirst(
                manifest,
                native,
                device.safe,
                device.viewport,
                side,
                0f,
                0f,
            )!!
        for (key in listOf("A", "B")) {
            assertTrue(standard.hardwareSeats.getValue("face-${key.lowercase()}") == standard.controls.getValue(key))
        }
        assertTrue("face-ab" !in standard.hardwareSeats)
        val joint =
            (
                CompositeControlDeckSolver.resolve(
                    manifest,
                    baseline,
                    SystemID.GBA,
                    device.safe,
                    device.viewport,
                    side,
                ) as CompositeDeckResolution.Fits
            ).placement
        val background = Color(0xFF272233)
        val root = device.screen.asRect()
        val video = device.viewport.asRect()
        compose.setContent {
            val appearance = referenceAppearance()
            val tokens = appearance.tokens
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(appearance.controllerPalette),
            ) {
                Box(Modifier.requiredSize(393.dp, 852.dp).background(background).testTag("griparc-render")) {
                    val controls = if (mode.hasPivot) joint.pivot.controls else standard.hardwareSeats
                    val dock = if (mode.hasPivot) joint.dock else standard.dock
                    CartdeckConsoleShell(tokens, video, root, false, controls.values.map { it.asRect() })
                    PadKit(
                        onInputEvents = {},
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        CartdeckHardwareSeats(
                            rootBounds = root,
                            videoBounds = video,
                            inputBounds =
                                controls
                                    .map { (key, bounds) ->
                                        (if (mode.hasPivot) pivotArcHardwareSeatKey(key) else key) to bounds.asRect()
                                    }.toMap(),
                            tokens = tokens,
                            edition = CartdeckEditionPreset.ORIGINAL,
                            isDualScreen = false,
                            customColours = true,
                            pivotArc = mode.hasPivot,
                            measuredStandard = !mode.hasPivot,
                            joint = joint.takeIf { mode.hasPivot },
                        )
                        if (mode.hasPivot) {
                            CompositeControlDeckHousing(joint, tokens)
                            PivotArcControlGroup(
                                joint.pivot,
                                SystemID.GBA,
                                emptySet(),
                                tokens.accent,
                                {},
                                combined = true,
                            )
                        } else {
                            StandardGripArcDockJoint(standard, tokens)
                            GripArcHousing(dock, tokens)
                            GripArcCombinedControls(standard)
                        }
                        GripArcAccessory(
                            dock,
                            GripArcProfile(mode, side, 4),
                            tokens,
                            fullscreenWithGamepad = false,
                            isLoading = false,
                            onPressed = { _, _, _ -> },
                            drawHousing = false,
                        )
                    }
                }
            }
        }
        for (fixtureMode in listOf(ArcControlMode.STANDARD_GRIPARC, ArcControlMode.PIVOTARC_GRIPARC)) {
            compose.runOnIdle { mode = fixtureMode }
            for (slot in 1..4) {
                compose
                    .onNodeWithTag("griparc-slot-$slot")
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
            }
            val expectedPivotWordmarks = if (fixtureMode.hasPivot) 1 else 0
            val wordmarks = compose.onAllNodesWithText("PivotArc").fetchSemanticsNodes()
            assertTrue(
                "$fixtureMode wordmarks=${wordmarks.size}, placement=${joint.wordmark}, " +
                    "upper=${joint.island.upper}, controls=${joint.pivot.controls}, future=${joint.futureFaces}",
                wordmarks.size == expectedPivotWordmarks,
            )
            val surround = compose.onNodeWithTag("griparc-housing").getUnclippedBoundsInRoot()
            val engraving = compose.onNodeWithTag("griparc-engraving").getUnclippedBoundsInRoot()
            val surroundWidth = surround.right - surround.left
            assertTrue(engraving.left > surround.left + surroundWidth * (106f / 160f))
            assertTrue(engraving.right < surround.right - surroundWidth * (10f / 160f))
            val dock = if (fixtureMode.hasPivot) joint.dock else standard.dock
            val nativeTargets = if (fixtureMode.hasPivot) joint.pivot.controls.values else standard.controls.values
            assertClearTargets(nativeTargets + dock.targets.values, device.viewport)
            captureHardware(fixtureMode.name.lowercase(), background, video) { bitmap ->
                val cap = dock.targets.getValue(1)
                bitmap.getPixel(cap.centerX.toInt(), cap.centerY.toInt()) != background.toArgb()
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun soloGbaAndPspRenderFromTheirNativePivotPlacements() {
        val baseline =
            PivotArcLayoutProfile.parse(
                File("src/main/assets/pivotarc/candidate-c-baseline.json").readText(),
            )
        val device = ControlDeckDeviceFixture(393f, 852f)
        val systems = listOf(SystemID.GBA, SystemID.PSP)

        fun resolve(
            system: SystemID,
            leftHand: Boolean,
            dx: Float = 0f,
        ): PivotArcPlacement =
            (
                PivotArcPositionSolver.resolve(
                    baseline,
                    PivotArcLayoutProfile.activeFor(system)!!,
                    device.safe,
                    device.viewport,
                    leftHand,
                    dx,
                    0f,
                    false,
                ) as PivotArcResolution.Fits
            ).placement

        val placements = systems.associateWith { resolve(it, leftHand = it == SystemID.GBA) }
        val adjusted = resolve(SystemID.GBA, leftHand = false, dx = 12f)
        assertTrue(placements.getValue(SystemID.GBA).controls.getValue("D") != adjusted.controls.getValue("D"))
        val background = Color(0xFF272233)
        val video = device.viewport.asRect()
        var system by mutableStateOf(SystemID.GBA)
        var useAdjustedLayout by mutableStateOf(false)
        compose.setContent {
            val appearance = referenceAppearance()
            val tokens = appearance.tokens
            val placement = if (useAdjustedLayout) adjusted else placements.getValue(system)
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalLemuroidPadTheme provides LemuroidPadTheme(appearance.controllerPalette),
            ) {
                Box(Modifier.requiredSize(393.dp, 852.dp).background(background).testTag("griparc-render")) {
                    CartdeckConsoleShell(
                        tokens,
                        video,
                        device.screen.asRect(),
                        false,
                        placement.controls.values.map { it.asRect() },
                    )
                    CartdeckHardwareSeats(
                        rootBounds = device.screen.asRect(),
                        videoBounds = video,
                        inputBounds =
                            placement.controls.mapKeys { pivotArcHardwareSeatKey(it.key) }.mapValues {
                                it.value.asRect()
                            },
                        tokens = tokens,
                        edition = CartdeckEditionPreset.ORIGINAL,
                        isDualScreen = false,
                        customColours = true,
                        pivotArc = true,
                    )
                    PadKit(
                        onInputEvents = {},
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        PivotArcControlGroup(placement, system, emptySet(), tokens.accent, {})
                    }
                }
            }
        }
        for (fixtureSystem in systems) {
            compose.runOnIdle { system = fixtureSystem }
            val controls = placements.getValue(fixtureSystem).controls
            assertClearTargets(controls.values.toList(), device.viewport)
            if (fixtureSystem == SystemID.PSP) {
                compose.onNodeWithContentDescription("Analog stick").assertIsDisplayed()
                assertTrue(!controls.getValue("D").intersects(controls.getValue("Analog")))
            }
            assertTrue(compose.onAllNodesWithText("PivotArc").fetchSemanticsNodes().size <= 1)
            captureHardware("solo-${fixtureSystem.name.lowercase()}", background, video) { bitmap ->
                val dpad = controls.getValue("D")
                bitmap.getPixel(dpad.centerX.toInt(), dpad.centerY.toInt()) != background.toArgb()
            }
        }
        compose.runOnIdle {
            system = SystemID.GBA
            useAdjustedLayout = true
        }
        assertClearTargets(adjusted.controls.values.toList(), device.viewport)
        captureHardware("solo-gba-adjusted", background, video) { bitmap ->
            val dpad = adjusted.controls.getValue("D")
            bitmap.getPixel(dpad.centerX.toInt(), dpad.centerY.toInt()) != background.toArgb()
        }
    }

    private fun referenceAppearance() =
        resolveCartdeckAppearance(
            ShelfAppearance(
                custom =
                    mapOf(
                        "chassis" to 0xFF17171E,
                        "secondary" to 0xFF2C2538,
                        "bezel" to 0xFF111015,
                        "glass" to 0xFF100E14,
                        "button" to 0xFF402A4C,
                        "accent" to 0xFFE9599E,
                    ),
            ),
            compose.activity.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL),
        )

    private fun assertClearTargets(
        targets: List<PivotArcBounds>,
        viewport: PivotArcBounds,
    ) {
        targets.forEachIndexed { index, target ->
            assertTrue(
                "Target must have a usable 48dp area: $target",
                target.width >= 47.99f && target.height >= 47.99f,
            )
            assertTrue("Target overlaps viewport: $target", !target.intersects(viewport))
            assertTrue("Overlapping targets near $target", targets.drop(index + 1).none(target::intersects))
        }
    }

    private fun PivotArcBounds.asRect(): Rect = Rect(left, top, right, bottom)

    private fun captureHardware(
        name: String,
        background: Color,
        viewport: Rect,
        hasHardware: (Bitmap) -> Boolean,
    ) {
        val rect = compose.onNodeWithTag("griparc-render").getUnclippedBoundsInRoot()
        compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(393, 852, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-rect.left.value, -rect.top.value)
            compose.activity.window.decorView
                .draw(canvas)
            assertTrue("Hardware must render at the measured control", hasHardware(bitmap))
            assertTrue(
                "Controller material reached the viewport",
                bitmap.getPixel(viewport.center.x.toInt(), viewport.center.y.toInt()) == background.toArgb(),
            )
            val file = File("build/reports/gc01-menu-screens/griparc", "$name.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
    }

    @Test fun combinedAccessoriesRemainDisplayedAcrossCountsThemesPressesAndRecomposition() {
        val manifest = GripArcManifest.parse(File("src/main/assets/griparc/griparc-v22-manifest.json").readText())
        val baseline =
            PivotArcLayoutProfile.parse(
                File("src/main/assets/pivotarc/candidate-c-baseline.json").readText(),
            )
        val device = ControlDeckDeviceFixture(393f, 852f)
        val native = NativeControlInventory.forController(TouchControllerID.GBA)!!
        var profile by mutableStateOf(GripArcProfile(mode = ArcControlMode.STANDARD_GRIPARC))
        var edition by mutableStateOf(CartdeckEditionPreset.ORIGINAL)
        var loading by mutableStateOf(false)
        var fullscreen by mutableStateOf(false)
        val events = mutableListOf<Triple<Int, Boolean, Set<Int>>>()
        compose.setContent {
            val joint =
                if (profile.mode.hasPivot) {
                    (
                        CompositeControlDeckSolver.resolve(
                            manifest,
                            baseline,
                            SystemID.GBA,
                            device.safe,
                            device.viewport,
                            profile.side,
                        ) as CompositeDeckResolution.Fits
                    ).placement
                } else {
                    null
                }
            val dock =
                joint?.dock ?: GripArcCombinedLayout
                    .resolveDockFirst(
                        manifest,
                        native,
                        device.safe,
                        device.viewport,
                        profile.side,
                        0f,
                        0f,
                    )!!
                    .dock
            val tokens = compose.activity.resolveCartdeckEdition(edition)
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.requiredSize(393.dp, 852.dp)) {
                    if (joint != null && !loading && !fullscreen) CompositeControlDeckHousing(joint, tokens)
                    GripArcAccessory(
                        dock,
                        profile,
                        tokens,
                        fullscreen,
                        loading,
                        onPressed = { slot, pressed, mapping -> events += Triple(slot, pressed, mapping) },
                        drawHousing = joint == null,
                    )
                }
            }
        }
        for (mode in listOf(ArcControlMode.STANDARD_GRIPARC, ArcControlMode.PIVOTARC_GRIPARC)) {
            for (side in GripArcSide.values()) {
                for (count in 1..4) {
                    for (theme in CartdeckEditionPreset.values()) {
                        compose.runOnIdle {
                            edition = theme
                            profile = GripArcProfile(mode, side, count, List(4) { listOf(KeyEvent.KEYCODE_BUTTON_A) })
                        }
                        for (slot in 1..count) {
                            compose
                                .onNodeWithTag("griparc-slot-$slot")
                                .assertIsDisplayed()
                                .assertWidthIsAtLeast(48.dp)
                                .assertHeightIsAtLeast(48.dp)
                        }
                        for (slot in count + 1..4) compose.onNodeWithTag("griparc-slot-$slot").assertDoesNotExist()
                        if (mode == ArcControlMode.STANDARD_GRIPARC) {
                            compose.onNodeWithTag("griparc-housing").assertIsDisplayed()
                        }
                    }
                }
            }
        }
        for (slot in 1..4) {
            compose.runOnIdle { events.clear() }
            val target = compose.onNodeWithTag("griparc-slot-$slot")
            target.performTouchInput { down(center) }
            compose.runOnIdle {
                assertTrue(events.any { it == Triple(slot, true, setOf(KeyEvent.KEYCODE_BUTTON_A)) })
            }
            target.performTouchInput { up() }
            compose.runOnIdle {
                assertTrue(events.any { it == Triple(slot, false, setOf(KeyEvent.KEYCODE_BUTTON_A)) })
            }
        }
        compose.runOnIdle { loading = true }
        compose.onNodeWithTag("griparc-slot-1").assertDoesNotExist()
        compose.runOnIdle {
            loading = false
            fullscreen = true
        }
        compose.onNodeWithTag("griparc-slot-1").assertDoesNotExist()
        compose.runOnIdle { fullscreen = false }
        compose.onNodeWithTag("griparc-slot-1").assertIsDisplayed()
    }
}
