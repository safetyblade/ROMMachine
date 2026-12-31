package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class FinishQa01CartlinkVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun game(
        id: Int,
        title: String,
        fileName: String,
        systemId: String = "gba",
    ) = Game(
        id = id,
        fileName = fileName,
        fileUri = "file:///roms/$systemId/$fileName",
        title = title,
        systemId = systemId,
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 1L,
        cartridgeId = "cart-$systemId-$id",
    )

    private fun SemanticsNodeInteraction.reveal(): SemanticsNodeInteraction {
        if (!isDisplayed()) performScrollTo()
        return assertIsDisplayed()
    }

    private fun savePng(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        compose.runOnIdle {
            val bitmap =
                Bitmap.createBitmap(
                    view.width.coerceAtLeast(1),
                    view.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
            view.draw(Canvas(bitmap))
            val outDir = File("build/reports/finish-qa-01").apply { mkdirs() }
            File(outDir, "$name.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun brandIdentityUsesInterlockingCartMarkAndRendersCleanlyInNavigation() {
        assertEquals(R.drawable.cartdeck_brand_cartlink, ProductDestination.CARTLINK.mark)
        assertTrue(ProductDestination.CARTLINK.mark != R.drawable.cartdeck_action_controller)
        val velocity = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    CartlinkManagement(authorise = { true }, modifier = Modifier.weight(1f))
                    MainNavigationBar(
                        currentRoute = MainRoute.CARTLINK,
                        navController = rememberNavController(),
                    )
                }
            }
        }
        compose.onNodeWithText("Gameplay companions").assertIsDisplayed()
        compose.onNodeWithText("PokeDesk").assertIsDisplayed()
        savePng("after-cartlink-brand-dock")
    }

    @Test
    fun universalDiscoveryRecommendationsManualAssignmentAndLegacyMigration() {
        val ctx = compose.activity
        setCompanionEnabled(ctx, true)

        val recognised = game(10, "Pokémon Emerald Version", "emerald.gba", "gba")
        val renamed = game(11, "Custom Adventure Edition", "custom-rom.gba", "gba")
        val unknownMeta = game(12, "Untitled Cartridge 001", "001.bin", "md")
        val nonMatching = game(13, "Apex Rally Racer", "rally.psx", "psx")

        // Universal discovery: EVERY cartridge is eligible for authorised profiles, never gated by title.
        listOf(recognised, renamed, unknownMeta, nonMatching).forEach { g ->
            assertTrue("Expected universal CARTLINK eligibility for ${g.title}", eligible(ctx, g))
        }

        // Title matching recommends rather than gating access.
        val recognisedRec = CartlinkRegistry.recommendationsFor(recognised).first()
        assertEquals(CartlinkMatchKind.RECOMMENDED, recognisedRec.second.kind)
        assertEquals(3, recognisedRec.second.suggestedGeneration)

        val renamedRec = CartlinkRegistry.recommendationsFor(renamed).first()
        assertEquals(CartlinkMatchKind.AVAILABLE, renamedRec.second.kind)

        // Explicit opt-in (QA03-D): newly added cartridges start inactive with shortcut hidden.
        val defaultPrefs = CartlinkPreferencesStore.load(ctx, renamed)
        assertNull("New cartridges must start with no active companion", defaultPrefs.assignedCompanionId)
        assertFalse("Gameplay shortcut must stay hidden until explicit opt-in", defaultPrefs.effectiveShortcutVisible)

        // Manual assignment activates the companion and enables shortcut; manual generation & ruleset persist.
        val assigned =
            defaultPrefs
                .withAssignedCompanion(CartlinkRegistry.POKEDECK_ID)
                .withSetting(CartlinkRegistry.POKEDECK_ID, "generation", "4")
                .withSetting(CartlinkRegistry.POKEDECK_ID, "ruleset", "modern")
        CartlinkPreferencesStore.save(ctx, renamed, assigned)
        val reloaded = CartlinkPreferencesStore.load(ctx, renamed)
        assertEquals(CartlinkRegistry.POKEDECK_ID, reloaded.assignedCompanionId)
        assertTrue("Shortcut becomes available after explicit opt-in", reloaded.effectiveShortcutVisible)
        assertEquals("4", reloaded.setting(CartlinkRegistry.POKEDECK_ID, "generation"))
        assertEquals("modern", reloaded.setting(CartlinkRegistry.POKEDECK_ID, "ruleset"))

        // Removing assignment clears active companion and removes shortcut.
        CartlinkPreferencesStore.save(ctx, renamed, reloaded.withoutAssignment())
        val cleared = CartlinkPreferencesStore.load(ctx, renamed)
        assertNull(cleared.assignedCompanionId)
        assertFalse("Removing assignment must hide shortcut", cleared.effectiveShortcutVisible)

        // Legacy generation file migrates seamlessly without losing preferences.
        val legacyGame = game(99, "Legacy Cartridge", "legacy.gbc", "gbc")
        val legacyFile = settings(ctx, legacyGame)
        legacyFile.parentFile?.mkdirs()
        legacyFile.writeText("2")
        val migrated = CartlinkPreferencesStore.load(ctx, legacyGame)
        assertEquals(CartlinkRegistry.POKEDECK_ID, migrated.assignedCompanionId)
        assertEquals("2", migrated.setting(CartlinkRegistry.POKEDECK_ID, "generation"))
        assertEquals(2, generation(ctx, legacyGame))
    }

    @Test
    fun boundedVersionedProtocolValidatesV1V2AndRejectsUnsafePayloads() {
        val spec = CartlinkRegistry.pokedeck
        val nonce = "session-nonce-1234"

        // Valid v1 PokeDeck pin upgrades cleanly into structured reference.
        val v1Raw =
            """{"v":1,"type":"pin","nonce":"$nonce","title":"Pikachu",""" +
                """"body":"Type: Electric\nWeak: Ground\nQuick summary note"}"""
        val v1 = CartlinkProtocol.parseMessage(v1Raw, nonce, spec, profileAllowed = true)
        assertNotNull(v1)
        assertEquals("Pikachu", v1!!.title)
        assertEquals(listOf("Type" to "Electric", "Weak" to "Ground"), v1.attributes)

        // Valid v2 generic structured reference (attributes, items, table, sequences, tags).
        val v2Raw =
            """
            {
              "v": 2,
              "type": "reference",
              "nonce": "$nonce",
              "companionId": "pokedeck",
              "title": "Match-up Sheet",
              "subtitle": "Gen 3 · Emerald",
              "tags": ["Electric", "2x Ground"],
              "attributes": [{"k": "Ability", "v": "Static"}, {"k": "Speed", "v": "90"}],
              "items": ["Learns Thunderbolt at Lv. 26"],
              "sequences": [{"name": "Combo", "input": "↓ ↘ → + A"}],
              "table": {"headers": ["Move", "Pwr"], "rows": [["Thunderbolt", "95"], ["Quick Attack", "40"]]}
            }
            """.trimIndent()
        val v2 = CartlinkProtocol.parseMessage(v2Raw, nonce, spec, profileAllowed = true)
        assertNotNull(v2)
        assertEquals("Match-up Sheet", v2!!.title)
        assertEquals(2, v2.tags.size)
        assertEquals(2, v2.attributes.size)
        assertEquals(1, v2.sequences.size)
        assertEquals(2, v2.tableRows.size)

        // JSON round-trip preserves full structured content across rotation/recreation.
        val roundTripped = CartlinkReference.fromJson(v2.toJson())
        assertEquals(v2, roundTripped)

        // Security rejections: wrong nonce, oversized payload, unsupported version, BiDi control, disallowed profile.
        assertNull(CartlinkProtocol.parseMessage(v1Raw, "wrong-nonce", spec, profileAllowed = true))
        assertNull(CartlinkProtocol.parseMessage(v1Raw, nonce, spec, profileAllowed = false))
        assertNull(
            CartlinkProtocol.parseMessage(
                """{"v":99,"type":"pin","nonce":"$nonce","title":"Bad","body":"Bad"}""",
                nonce,
                spec,
            ),
        )
        assertNull(
            CartlinkProtocol.parseMessage(
                """{"v":1,"type":"eval","nonce":"$nonce","title":"Bad","body":"Bad"}""",
                nonce,
                spec,
            ),
        )
        assertNull(
            CartlinkProtocol.parseMessage(
                """{"v":1,"type":"pin","nonce":"$nonce","title":"Bad\u202e","body":"Text"}""",
                nonce,
                spec,
            ),
        )
        val hugeBody = "x".repeat(5000)
        assertNull(
            CartlinkProtocol.parseMessage(
                """{"v":2,"type":"reference","nonce":"$nonce","title":"Huge","body":"$hugeBody"}""",
                nonce,
                spec,
            ),
        )

        // Strict origin & subresource allowlist verification.
        assertTrue(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://pokecartdex.vercel.app/?cartlink=1"),
                "GET",
                isMainFrame = true,
            ),
        )
        assertTrue(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://pokeapi.co/api/v2/pokemon/25"),
                "GET",
                isMainFrame = false,
            ),
        )
        assertFalse(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("http://pokecartdex.vercel.app/"),
                "GET",
                isMainFrame = true,
            ),
        )
        assertFalse(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://evil.example/script.js"),
                "GET",
                isMainFrame = false,
            ),
        )
        assertFalse(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://pokecartdex.vercel.app/"),
                "POST",
                isMainFrame = true,
            ),
        )
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun gameplayShortcutAndPinnedStructuredReferenceWorkInPortrait() {
        val velocity = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")
        val targetGame = game(20, "Custom Adventure Build", "adventure.gba", "gba")
        val state = CompanionState().apply { quick = true }
        var opened = 0
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                ReferenceOverlay(
                    game = targetGame,
                    state = state,
                    enabled = true,
                    play = {
                        Box(
                            Modifier.fillMaxSize().background(Color(0xFF0A1222)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Active Gameplay Viewport", color = Color.White)
                        }
                    },
                    open = { opened++ },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Open CARTLINK companion").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        savePng("after-cartlink-gameplay-shortcut-portrait")

        // Pin structured native reference card and verify controls (Hide / Restore / Lock / Unlock / Unpin).
        compose.runOnIdle {
            state.reference =
                CartlinkReference(
                    title = "Pikachu · Gen 3",
                    subtitle = "PokeDeck · Electric",
                    body = "Fast special attacker with paralysis support.",
                    tags = listOf("Electric", "2x Ground", "½x Flying"),
                    attributes = listOf("Ability" to "Static", "Base Speed" to "90"),
                    tableHeaders = listOf("Move", "Power", "Acc"),
                    tableRows = listOf(listOf("Thunderbolt", "95", "100%"), listOf("Thunder Wave", "—", "100%")),
                    protocolVersion = 2,
                )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Pikachu · Gen 3").assertIsDisplayed()
        compose.onNodeWithText("Thunderbolt").assertIsDisplayed()
        savePng("after-cartlink-pinned-reference")

        // Open collapsible Tools drawer, then Lock hides editing chrome while keeping Unlock reachable.
        compose.onNodeWithContentDescription("Card settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Lock position").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Unlock").assertIsDisplayed().performClick()
        compose.waitForIdle()

        // Open Tools -> Hide collapses to Show badge, tapping restores.
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Minimise to icon").reveal().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Show").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pikachu · Gen 3").assertIsDisplayed()

        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Large").reveal().performClick()
        compose.onNodeWithTag("cartlink-opacity").reveal().performTouchInput { click(center) }
        compose.onNodeWithText("Hide all").reveal().performClick()
        compose.onNodeWithText("Show").assertDoesNotExist()
        compose.onNodeWithText("Pikachu · Gen 3").assertDoesNotExist()
        compose.activity.getSharedPreferences("cartlink", 0).edit()
            .putLong("restore-" + settings(compose.activity, targetGame).name, 1L).apply()
        compose.onNodeWithText("Pikachu · Gen 3").assertIsDisplayed()

        // Open Tools -> Unpin clears reference and returns to gameplay shortcut.
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Unpin").reveal().performClick()
        compose.waitForIdle()
        assertNull(state.reference)
        compose.onNodeWithContentDescription("Open CARTLINK companion").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun dockedReferenceAndPanelToFullScreenTransitionsWorkInLandscape() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        val targetGame = game(21, "Championship Fighter", "fighter.psx", "psx")
        // A restored workspace may only be shown for an explicitly assigned companion.
        CartlinkPreferencesStore.save(
            compose.activity,
            targetGame,
            CartlinkCartridgePrefs().withAssignedCompanion(CartlinkRegistry.POKEDECK_ID),
        )
        val state =
            CompanionState().apply {
                quick = true
                reference =
                    CartlinkReference(
                        title = "Fighter Reference",
                        subtitle = "Docked Native Card",
                        body = "Side-docked reference keeps gameplay aspect ratio intact.",
                        tags = listOf("Docked", "Native"),
                        sequences = listOf("Fireball" to "↓ ↘ → + P", "Uppercut" to "→ ↓ ↘ + P"),
                        protocolVersion = 2,
                    )
            }
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                ReferenceOverlay(
                    game = targetGame,
                    state = state,
                    enabled = true,
                    play = {
                        Box(
                            Modifier.fillMaxSize().background(Color(0xFF141414)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Landscape Gameplay Area", color = Color.White)
                        }
                    },
                    open = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Right dock").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fireball").assertIsDisplayed()
        compose.onNodeWithContentDescription("Card settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Float").assertIsDisplayed()
        savePng("after-cartlink-docked-landscape")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun panelAndFullScreenCompanionSelectorPreservesControls() {
        val velocity = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")
        val targetGame = game(22, "Renamed Cartridge", "renamed.gba", "gba")
        var fullScreen by mutableStateOf(false)
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                GameMenuPanel(
                    title = targetGame.displayName(),
                    console = "GBA",
                    page = "CARTLINK",
                    canGoBack = true,
                    onBack = {},
                    onResume = {},
                    fullScreen = fullScreen,
                ) {
                    Consult(
                        game = targetGame,
                        close = {},
                        pin = {},
                        fullScreen = fullScreen,
                        onToggleFullScreen = { fullScreen = it },
                        initialShowSelector = true,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("CARTLINK companions").assertIsDisplayed()
        for (id in listOf(CartlinkRegistry.POKEDECK_ID, CartlinkRegistry.FIGHTDEX_ID)) {
            compose.onNodeWithTag("cartlink-assign-$id").reveal().assertIsDisplayed()
        }
        compose.onNodeWithTag("cartlink-assign-${CartlinkRegistry.POKEDECK_ID}").reveal()
        savePng("after-cartlink-panel-selector")

        // Verify Panel -> Full-Screen toggle state on companion selector
        compose.runOnIdle { fullScreen = true }
        compose.waitForIdle()
        compose.onNodeWithText("CARTLINK companions").assertIsDisplayed()
        for (id in listOf(CartlinkRegistry.POKEDECK_ID, CartlinkRegistry.FIGHTDEX_ID)) {
            compose.onNodeWithTag("cartlink-assign-$id").reveal().assertIsDisplayed()
        }
        compose.onNodeWithTag("cartlink-assign-${CartlinkRegistry.POKEDECK_ID}").reveal()
        savePng("after-cartlink-fullscreen-selector")
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun restoredXboxPlaylistDrawsAndAdvancesManuallyWithoutAnInputAdapter() {
        val context = compose.activity
        val target = game(35, "Soulcalibur II", "Soulcalibur II (USA).xiso", "xbox")
        val spec = CartlinkRegistry.fightdex
        CartlinkPreferencesStore.save(context, target, CartlinkCartridgePrefs().withAssignedCompanion(spec.id))
        val rows = org.json.JSONArray(requireNotNull(javaClass.getResource("/cartlink/fight.json")).readText())
        val raw = rows.getJSONObject(0)
        val nonce = raw.getString("nonce")
        val pin = requireNotNull(CartlinkProtocol.parseMessage(raw.toString(), nonce, spec))
        val key = settings(context, target).name
        val receipt = CartlinkDelivery(context, key, spec.id, nonce)
        val sender = CompanionState()
        sender.bindWorkspace(context, target, key)
        assertTrue(sender.quick)
        assertEquals("→ [A], [B], [A]", soulcaliburCommand("6A, B, A"))
        assertTrue(sender.commitPin(pin))
        assertTrue(receipt.saved(pin))
        val restored = CompanionState()
        var opens = 0
        var width = 0
        var height = 0
        compose.setContent {
            CartridgeLibraryTheme(ShelfAppearance()) {
                ReferenceOverlay(target, restored, true, play = {
                    Box(
                        Modifier.fillMaxSize().onSizeChanged {
                            width = it.width
                            height = it.height
                        },
                    )
                }, open = { opens++ })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Athenian Slash", substring = true).reveal().assertIsDisplayed()
        savePng("xbox-soulcalibur-playlist")
        val floatingWidth = width
        assertTrue(floatingWidth > height && height > 0)
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Right dock").reveal().performClick()
        compose.waitForIdle()
        val dockedWidth = width
        assertTrue("Side dock must reserve a separate area", dockedWidth in 1 until floatingWidth)
        compose.onNodeWithTag("cartlink-docked").assertIsDisplayed()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Float").reveal().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Float").assertDoesNotExist()
        assertEquals(floatingWidth, width)
        compose.onNodeWithTag("cartlink-floating").assertIsDisplayed()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Right dock").reveal().performClick()
        compose.waitForIdle()
        assertEquals(dockedWidth, width)
        compose.waitUntil(5000) { org.json.JSONObject(receipt.previous()!!).getString("stage") == "rendered" }
        compose.onNodeWithText("Train").reveal().performClick()
        compose.onNodeWithText("Next").reveal().performClick()
        compose.onNodeWithText("Entry 1 · Reps 1/3").reveal().assertIsDisplayed()
        compose.onNodeWithText("Mini").assertIsDisplayed().performClick()
        compose.onNodeWithText("Card setup").assertDoesNotExist()
        compose.onNodeWithText("Athenian Slash", substring = true).performClick()
        compose.onNodeWithText("Entry 1/6 · Reps 1/3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Large").reveal().performClick()
        compose.onNodeWithText("Small").reveal().performClick()
        compose.onNodeWithText("Small").reveal().assertIsDisplayed().assertIsSelected()
        val upright = width
        compose.onNodeWithText("Turn 90°").reveal().performClick()
        compose.onNodeWithText("More").assertIsDisplayed()
        assertEquals(upright, width)
        savePng("xbox-mini-turned")
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Reset angle").reveal().performClick()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.waitForIdle()
        assertEquals(upright, width)
        val root =
            org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowViewRootImpl>(
                context.window.decorView.parent,
            )
        compose.onNodeWithText("Advanced").reveal().performClick()
        root.callWindowFocusChanged(false)
        compose.onNodeWithText("Auto-cycle pages").reveal().performClick()
        compose.onNodeWithText("Stop auto-cycle").reveal().assertIsDisplayed()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.mainClock.advanceTimeBy(6200)
        compose.onNodeWithText("Entry 1/6 · Reps 1/3").assertIsDisplayed()
        root.callWindowFocusChanged(true)
        compose.waitForIdle()
        assertTrue(context.window.decorView.hasWindowFocus())
        compose.mainClock.advanceTimeBy(6200)
        compose.onNodeWithText("Matched 0 · Manual 1", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Stop auto-cycle").reveal().performClick()
        compose.onNodeWithText("Auto-cycle pages").reveal().assertIsDisplayed()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.mainClock.advanceTimeBy(6200)
        compose.onNodeWithText("Matched 0 · Manual 1", substring = true).assertIsDisplayed()
        savePng("xbox-mini-repetitions")
        compose.onNodeWithText("More").assertIsDisplayed().performClick()
        compose.onNodeWithText("Card setup").assertDoesNotExist()
        compose.onNodeWithText("Entry 1 · Reps 1/3").reveal().assertIsDisplayed()
        compose.onNodeWithText("Skip").reveal().performClick()
        compose.onNodeWithText("Angel Step Launch", substring = true).reveal().assertIsDisplayed()
        compose.onNodeWithContentDescription("Expand CARTLINK").assertIsDisplayed().performClick()
        assertEquals(1, opens)
    }

    @Test
    fun rotatingInformationShowsOtherPinsWithoutChangingSelection() {
        val main = CartlinkReference(title = "Metang", body = "Manual estimate", attributes = listOf("Type" to "Steel"))
        val other = CartlinkReference(title = "Ralts", body = "Stats")
        val state = CompanionState()
        state.reference = other
        state.reference = main
        val pages = infoPages(main, state.otherPins())
        assertEquals(listOf("Type · Steel", "Manual estimate", "Stats"), pages.map { it.detail })
        assertEquals(other.title, pages.last().title)
        assertEquals(main, state.reference)
        assertEquals(2, state.pinPosition)
    }

    @Test
    fun automaticPortraitCardFitsUnderTheMeasuredAperture() {
        val safe = Rect(6f, 6f, 354f, 534f)
        for (aspect in listOf(4f / 3f, 16f / 9f, 30f / 17f)) {
            val opening =
                com.swordfish.lemuroid.app.mobile.feature.game.CartdeckViewportPolicy.portraitPixels(
                    360,
                    540,
                    1f,
                    aspect,
                    true,
                )
            val frame = CartlinkFrame(Rect(6f, 8f, 354f, opening.bottom.toFloat()))
            val size = IntSize(212, 202)
            val offset = frame.place(safe, size, Offset(1f, 0f), true, 12f)
            assertTrue(offset.y + safe.top >= opening.bottom)
            assertTrue(offset.y + safe.top + size.height <= safe.bottom)
        }
    }

    @Test
    fun measuredControllerCollisionTakesPriorityOverGlassAndSnapping() {
        val screen = Rect(0f, 0f, 840f, 390f)
        val video = Rect(160f, 0f, 680f, 390f)
        val size = IntSize(138, 104)
        val pad = Rect(680f, 0f, 840f, 220f)
        val frame = CartlinkFrame(video, listOf(pad))
        val pos = frame.place(screen, size, Offset(1f, 0f), true, 10f)
        val result = Rect(pos.x.toFloat(), pos.y.toFloat(), pos.x + 138f, pos.y + 104f)
        assertTrue(!result.overlaps(pad) && !result.overlaps(video))
        assertEquals(0, frame.place(screen, size, Offset(0.01f, 0f), false, 10f).x)
        assertEquals("→ [Y]+[B]", fightNotation("6A+K", true, mapOf("X" to "Y", "B" to "B")))
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun landscapePokemonPresentation() = presentations(false, "landscape")

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun portraitPokemonPresentation() = presentations(false, "portrait")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun landscapeFighterPresentation() = presentations(true, "landscape")

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun portraitFighterPresentation() = presentations(true, "portrait")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun manualFightReferenceWithVitaDeck() = presentations(true, "landscape", true)

    private fun presentations(
        fight: Boolean,
        orientation: String,
        vita: Boolean = false,
    ) {
        val context = compose.activity
        val provider = if (fight) "fightdex" else "pokedeck"
        val target =
            if (vita) {
                game(86, "Vita manual reference", "PCSE00005", "vita").copy(fileUri = "cartdeck-vita://title/PCSE00005")
            } else if (fight) {
                game(85, "Soulcalibur II", "SCII.xiso", "xbox")
            } else {
                game(84, "Pokémon Emerald", "Emerald.gba")
            }
        val key = settings(context, target).name
        CartlinkPreferencesStore.save(context, target, CartlinkCartridgePrefs().withAssignedCompanion(provider))
        val state = CompanionState()
        val prefix = if (vita) "vita-manual" else "v2-$provider-$orientation"
        val resources = CompanionResources()

        fun seed(
            path: String,
            value: String,
        ) {
            resources.seedJsonForTesting(Uri.parse("https://pokeapi.co/api/v2/$path"), value)
        }
        seed(
            "pokemon/?limit=20000",
            """{"results":[{"name":"metang","url":"https://pokeapi.co/api/v2/pokemon/375/"}]}""",
        )
        seed(
            "pokemon/metang/",
            """{"id":375,"species":{"name":"metang"},"stats":[],
            "types":[{"type":{"name":"steel"}},{"type":{"name":"psychic"}}]}""",
        )
        seed("pokemon-species/metang/", """{"id":375,"generation":{"name":"generation-iii"}}""")
        seed("type/steel/", """{"damage_relations":{"double_damage_from":[{"name":"fire"},{"name":"ground"}]}}""")
        seed("type/psychic/", """{"damage_relations":{}}""")
        val card =
            if (fight) {
                val data =
                    org.json.JSONArray(requireNotNull(javaClass.getResource("/cartlink/spawn-five.json")).readText())
                        .getJSONObject(0)
                requireNotNull(
                    CartlinkProtocol.parseMessage(data.toString(), data.getString("nonce"), CartlinkRegistry.fightdex),
                )
            } else {
                CartlinkPokemonLookup.Record(
                    "Metang",
                    375,
                    listOf("steel", "psychic"),
                    mapOf("fire" to 2.0, "ground" to 2.0, "ice" to 0.5, "psychic" to 0.25, "poison" to 0.0),
                    emptyList(),
                    3,
                ).reference(true, true, false)
            }
        val measureXbox = fight && !vita && orientation == "landscape"
        kotlinx.coroutines.runBlocking {
            ShelfStore(context).update { layout ->
                layout.copy(appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt"))
            }
        }
        var physical by mutableStateOf(false)
        var legacyWidth by mutableStateOf(measureXbox)
        var guest = android.graphics.Rect()
        var expanded by mutableStateOf(false)
        compose.setContent {
            CartridgeLibraryTheme(CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")) {
                Box(Modifier.fillMaxSize().background(Color(0xff10141d))) {
                    ReferenceOverlay(target, state, true, play = {
                        Box(
                            Modifier.fillMaxSize().padding(
                                end = if (legacyWidth) 292.dp else 0.dp,
                            ).testTag("deck-area"),
                        ) {
                            XboxGameControls(
                                onInput = {},
                                game = target,
                                controllerId =
                                    if (vita) {
                                        TouchControllerID.PSX_DUALSHOCK
                                    } else if (fight) {
                                        TouchControllerID.XBOX
                                    } else {
                                        TouchControllerID.GBA
                                    },
                                pivotSystem = if (vita) SystemID.PLAYSTATION_VITA else null,
                                presentationAspect =
                                    if (vita) {
                                        16f / 9f
                                    } else if (fight) {
                                        4f / 3f
                                    } else {
                                        1.5f
                                    },
                                onViewport = { guest = it },
                                physicalControllerConnected = physical,
                            )
                        }
                    }, open = { expanded = true })
                    if (expanded) {
                        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                            Consult(target, close = { expanded = false }, pin = {
                                state.reference = it
                                expanded = false
                            }, fullScreen = true)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val previous = android.graphics.Rect(guest)
        if (measureXbox) {
            assertTrue(previous.width() > 0)
            compose.runOnIdle { legacyWidth = false }
            compose.waitForIdle()
        }
        val shortcut = compose.onNodeWithContentDescription("Open CARTLINK companion")
        shortcut.assertIsDisplayed()
        savePng("$prefix-icon")
        shortcut.performTouchInput { swipe(center, center + Offset(-90f, 85f), durationMillis = 450) }
        compose.runOnIdle { assertTrue(state.commitPin(card)) }
        compose.onNodeWithText(card.title).assertIsDisplayed()
        val floating = compose.onNodeWithTag("cartlink-floating").fetchSemanticsNode().boundsInRoot
        assertTrue(floating.width <= 220f * context.resources.displayMetrics.density)
        if (fight && orientation == "portrait") {
            println("Floating card $floating, Xbox guest $guest")
            assertTrue(floating.top >= guest.bottom)
        }
        savePng("$prefix-compact")
        if (orientation == "portrait") {
            val handle = compose.onNodeWithTag("cartlink-handle")
            handle.performTouchInput { swipe(center, center + Offset(-72f, -112f), durationMillis = 400) }
            val moved = compose.onNodeWithTag("cartlink-floating").fetchSemanticsNode().boundsInRoot
            assertTrue("Move $floating to $moved", moved.left < floating.left - 40 && moved.top < floating.top - 75)
            compose.onNodeWithContentDescription("Card settings").performClick()
            compose.onNodeWithText("Float").assertIsSelected()
            compose.onNodeWithText("Medium").assertDoesNotExist()
            savePng("$prefix-setup")
            compose.onNodeWithText("Done").performClick()
            assertEquals(moved, compose.onNodeWithTag("cartlink-floating").fetchSemanticsNode().boundsInRoot)
            handle.performTouchInput { swipe(center, center + Offset(50f, -60f), durationMillis = 400) }
            val movedAgain = compose.onNodeWithTag("cartlink-floating").fetchSemanticsNode().boundsInRoot
            assertTrue(movedAgain.left > moved.left + 24 && movedAgain.top < moved.top - 30)
            savePng("$prefix-moved")
            compose.onNodeWithContentDescription("Card settings").performClick()
            compose.onNodeWithText("Lock position").performClick()
            compose.onNodeWithTag("cartlink-handle").assertDoesNotExist()
            compose.onNodeWithContentDescription("Card settings").performClick()
            compose.onNodeWithText("Unlock").performClick()
            assertEquals(movedAgain, compose.onNodeWithTag("cartlink-floating").fetchSemanticsNode().boundsInRoot)
        }
        if (fight) {
            val move = compose.onNodeWithText("Standing guard").fetchSemanticsNode().boundsInRoot
            val nav = compose.onNodeWithText("Next").fetchSemanticsNode().boundsInRoot
            assertTrue(move.height > 0 && nav.top >= move.bottom)
            repeat(4) { compose.onNodeWithText("Next").reveal().performClick() }
            compose.onNodeWithText("Kick").reveal().assertIsDisplayed()
            repeat(4) { compose.onNodeWithText("Previous").reveal().performClick() }
            assertEquals(1, state.pinCount)
        }
        if (orientation == "landscape") {
            for (side in listOf("Left", "Right")) {
                compose.onNodeWithContentDescription("Card settings").performClick()
                compose.onNodeWithText("$side dock").reveal().performClick()
                compose.waitForIdle()
                val deck = compose.onNodeWithTag("deck-area").fetchSemanticsNode().boundsInRoot
                val panel = compose.onNodeWithTag("cartlink-docked").fetchSemanticsNode().boundsInRoot
                assertTrue(panel.width > 0 && deck.width > 0)
                assertTrue(panel.width < deck.width * 0.36f)
                assertTrue(panel.height > deck.height * 0.90f)
                assertTrue(if (side == "Left") panel.right <= deck.left else panel.left >= deck.right)
                if (measureXbox) {
                    println("Xbox viewport $side from $previous to $guest")
                    assertTrue(guest.width() > previous.width() && guest.height() > previous.height())
                    assertTrue(kotlin.math.abs(guest.width() * 3 - guest.height() * 4) <= 8)
                }
                savePng("$prefix-$side")
                if (measureXbox) {
                    val touch = android.graphics.Rect(guest)
                    compose.onNodeWithText("Next").reveal().performClick()
                    compose.runOnIdle { physical = true }
                    compose.waitForIdle()
                    assertTrue(guest.height() > touch.height() && guest.height() > deck.height * 0.93f)
                    assertTrue(kotlin.math.abs(guest.width() * 3 - guest.height() * 4) <= 8)
                    assertTrue(guest.left >= deck.left && guest.right <= deck.right)
                    assertEquals(panel, compose.onNodeWithTag("cartlink-docked").fetchSemanticsNode().boundsInRoot)
                    compose.onNodeWithText("Dark Ripper · Horizontal axe strike").assertIsDisplayed()
                    println("Xbox controller $side $guest")
                    savePng("$prefix-$side-controller")
                    compose.runOnIdle { physical = false }
                    compose.waitForIdle()
                    assertEquals(touch, guest)
                    compose.onNodeWithText("Dark Ripper · Horizontal axe strike").assertIsDisplayed()
                    compose.onNodeWithText("Previous").reveal().performClick()
                }
                if (side == "Right") {
                    compose.onNodeWithContentDescription("Card settings").performClick()
                    compose.onNodeWithText("Position").assertIsDisplayed()
                    compose.onNodeWithText("Right dock").assertIsSelected()
                    val setup = compose.onNodeWithTag("cartlink-setup").fetchSemanticsNode().boundsInRoot
                    assertTrue(setup.right >= panel.right)
                    savePng("$prefix-layout")
                    compose.onNodeWithText("Done").performClick()
                }
            }
            compose.onNodeWithContentDescription("Card settings").performClick()
            compose.onNodeWithText("Float").reveal().performClick()
        }
        compose.onNodeWithText("Mini").assertIsDisplayed().performClick()
        compose.onNodeWithText("Card setup").assertDoesNotExist()
        if (fight) {
            compose.onNodeWithText("Previous").assertDoesNotExist()
            compose.onNodeWithText("Next").assertDoesNotExist()
            compose.onNodeWithText("Standing guard", substring = true).assertIsDisplayed()
            compose.onNodeWithText("More").performClick()
            compose.onNodeWithText("Next").reveal().performClick()
            compose.onNodeWithText("Mini").performClick()
            compose.onNodeWithText("Dark Ripper", substring = true).assertIsDisplayed()
            compose.onNodeWithText("More").performClick()
            compose.onNodeWithText("Dark Ripper", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Previous").reveal().performClick()
            compose.onNodeWithText("Mini").performClick()
        }
        savePng("$prefix-mini")
        compose.onNodeWithContentDescription("Expand CARTLINK").performClick()
        if (fight) {
            compose.onNodeWithText("Training playlists").assertIsDisplayed()
        } else {
            compose.onNodeWithText("Search Pokémon & forms").performTextInput("Metang")
            compose.waitUntil(10000) { compose.onNodeWithText("metang").isDisplayed() }
            savePng("$prefix-search")
            compose.onNodeWithText("metang").performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("Matchups").isDisplayed() }
        }
        savePng("$prefix-expanded")
        if (!fight) {
            compose.onNodeWithText("Save selected information").reveal().performClick()
            compose.onNodeWithText("Remove Metang").reveal().assertIsDisplayed()
            assertEquals("Metang", PokemonSaved(context, key).entries().single().title)
            assertEquals(1, state.pinCount)
            savePng("$prefix-saved")
        }
        compose.onNodeWithText("Resume").performClick()
        compose.onNodeWithText("More").assertIsDisplayed().performClick()
        compose.onNodeWithText("Card setup").assertDoesNotExist()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Advanced").reveal().performClick()
        compose.onNodeWithText("Large").reveal().performClick()
        compose.onNodeWithTag("cartlink-opacity").reveal().performTouchInput { click(center) }
        compose.onNodeWithText("Hide all").reveal().performClick()
        compose.onNodeWithContentDescription("Expand CARTLINK").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open CARTLINK companion").assertDoesNotExist()
        savePng("$prefix-hidden")
        compose.runOnIdle { expanded = true }
        compose.waitForIdle()
        compose.onNodeWithText("Resume").performClick()
        compose.onNodeWithText(card.title).assertIsDisplayed()
        val store =
            context.getSharedPreferences(
                "reference-$key-${context.resources.configuration.orientation}-$provider",
                0,
            )
        assertTrue(store.contains("icon-x"))
        assertEquals(2, store.getInt("size", -1))
        assertEquals(0.775f, store.getFloat("opacity", 0f), 0.02f)
        assertTrue(store.contains("compact"))
        assertEquals(card, state.reference)
    }
}
