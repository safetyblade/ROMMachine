package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CartlinkCatalogueTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val game =
        Game(
            id = 1, fileName = "private.zip", fileUri = "file:///private.zip", title = "Deluxe", systemId = "wii",
            developer = null, coverFrontUrl = null, lastIndexedAt = 1L, cartridgeId = "cartlink-qa",
        )

    @Test
    fun onlyPackagedAssetsFromTheAssignedOriginArePermitted() {
        assertEquals(4, CartlinkCatalogue.companions.size)
        CartlinkCatalogue.companions.forEach { spec ->
            assertEquals(spec, CartlinkRegistry.byId(spec.id))
            val entry = Uri.parse(spec.entryUrl + "?cartlink=1&embed=1#qa")
            assertTrue(CartlinkRegistry.isPermittedResource(spec, entry, "GET", true))
            assertFalse(CartlinkRegistry.isPermittedResource(spec, entry, "GET", false))
            val paths =
                if (spec.id == "splitrecord") {
                    assertEquals("https://splitrecord.vercel.app/cartlink-reference.html", spec.entryUrl)
                    val blocked = Uri.parse(spec.trustedOrigin + "cartlink/view.js")
                    assertFalse(CartlinkRegistry.isPermittedResource(spec, blocked, "GET", false))
                    val document = CartlinkCatalogue.resource(compose.activity, spec, entry, true)
                    assertTrue(document.data.bufferedReader().use { it.readText() }.contains("/provider.js"))
                    listOf(
                        "provider.js",
                        "reference.js",
                        "reference.css",
                        "navigation.js",
                        "summit.svg",
                        "icon.svg",
                        "sans.woff2",
                        "mono.woff2",
                    )
                } else {
                    listOf("cartlink/data.json", "cartlink/view.js", "cartlink/view.css")
                }
            for (path in paths) {
                val uri = Uri.parse(spec.trustedOrigin + path)
                assertTrue(CartlinkRegistry.isPermittedResource(spec, uri, "GET", false))
                assertFalse(CartlinkRegistry.isPermittedResource(spec, uri, "POST", false))
                assertFalse(CartlinkRegistry.isPermittedResource(spec, uri, "GET", true))
                val response = CartlinkCatalogue.resource(compose.activity, spec, uri, false)
                assertEquals(200, response.statusCode)
                val bytes = response.data.use { it.readBytes() }
                assertTrue(bytes.isNotEmpty())
                if (path == "cartlink/data.json") assertEquals(spec.id, JSONObject(String(bytes)).getString("site"))
            }
            val foreign = Uri.parse("https://example.com/cartlink/view.js")
            assertFalse(CartlinkRegistry.isPermittedResource(spec, foreign, "GET", false))
            assertEquals(CartlinkSearchProtocol.Mode.BUILDER, CartlinkSearchProtocol.mode(spec.id, false))
        }
    }

    @Test
    fun matchedContextExcludesLibraryPathsAndManualChoiceIsAvailableForUnknownGames() {
        val request = """{"type":"context-request","nonce":"qa","requestId":1,"topic":"game","v":2}"""

        fun context(
            id: String,
            title: String,
        ): JSONObject {
            val reply =
                CartlinkContextProtocol.reply(
                    request, "qa", id, "gbc", title, "private", null, null, false, null,
                )
            assertFalse(requireNotNull(reply).contains("private"))
            return JSONObject(reply).getJSONObject("data")
        }
        assertEquals("game-seed-1", context("arcade-scores", "Pac-Man (USA)").getString("editionId"))
        assertEquals("gran-turismo-7", context("trackrecords", "Gran Turismo 7").getString("editionId"))
        val title = "Pokemon Trading Card Game"
        assertEquals("pokemon-tcg-gbc", context("deckbench", title).getString("editionId"))
        assertTrue(context("deckbench", "Unknown").isNull("editionId"))
        assertNull(CartlinkCatalogue.match("deckbench", "snes", title))
        assertEquals("lost-kingdoms", CartlinkCatalogue.match("deckbench", "gc", "Lost Kingdoms"))
        assertEquals("kirby", CartlinkCatalogue.match("splitrecord", "gb", "Kirby's Dream Land (USA)"))
        assertEquals("sm64", CartlinkCatalogue.match("splitrecord", "n64", "Super Mario 64"))
        assertEquals("nes-golf", CartlinkCatalogue.match("splitrecord", "nes", "NES Open Tournament Golf"))
        assertEquals(
            "alttp",
            CartlinkCatalogue.match("splitrecord", "snes", "Legend of Zelda, The - A Link to the Past"),
        )
        assertNull(CartlinkCatalogue.match("splitrecord", "nds", "Super Mario 64"))
        assertTrue(context("splitrecord", "Unknown").isNull("editionId"))
    }

    @Test
    fun realBrowserMessagesNegotiateAndPersistInTheCartridgeWorkspace() {
        val context = compose.activity
        val input = requireNotNull(javaClass.getResourceAsStream("/cartlink/catalogues.json"))
        val messages = JSONArray(input.bufferedReader().use { it.readText() })
        val split = requireNotNull(javaClass.getResourceAsStream("/cartlink/splitrecord.json"))
        val routes = JSONArray(split.bufferedReader().use { it.readText() })
        for (i in 0 until routes.length()) {
            val payload = routes.getJSONObject(i)
            assertEquals("11111111-1111-4111-8111-111111111111", payload.getString("nonce"))
            messages.put(payload.put("nonce", "qa"))
        }
        val pinned = mutableSetOf<String>()
        for (i in 0 until messages.length()) {
            val msg = messages.getJSONObject(i)
            val raw = msg.toString()
            when (msg.getString("type")) {
                "search-state", "search-results" -> requireNotNull(CartlinkSearchProtocol.parse(raw, "qa"))
                "reference" -> {
                    val spec = requireNotNull(CartlinkRegistry.byId(msg.getString("companionId")))
                    assertNull(CartlinkProtocol.parseMessage(raw, "old", spec))
                    assertNull(CartlinkProtocol.parseMessage(raw, "qa", spec, false))
                    val ref = requireNotNull(CartlinkProtocol.parseMessage(raw, "qa", spec))
                    requireNotNull(ref.interactiveCard)

                    CartlinkPreferencesStore.save(
                        context,
                        game,
                        CartlinkCartridgePrefs().withAssignedCompanion(spec.id),
                    )
                    val key = settings(context, game).name

                    fun state() = CompanionState().apply { bindWorkspace(context, game, key) }
                    assertTrue(state().commitPin(ref))
                    assertEquals(ref.title, state().reference?.title)
                    pinned += spec.id
                }
            }
        }
        assertEquals(CartlinkCatalogue.companions.map { it.id }.toSet(), pinned)
    }

    @Test
    fun generatedPayloads() {
        val input = requireNotNull(javaClass.getResourceAsStream("/cartlink/all.json"))
        val messages = JSONArray(input.bufferedReader().use { it.readText() })
        assertEquals(7240, messages.length())
        for (i in 0 until messages.length()) {
            val msg = messages.getJSONObject(i)
            val spec = requireNotNull(CartlinkRegistry.byId(msg.getString("companionId")))
            check(CartlinkProtocol.parseMessage(msg.toString(), "qa", spec) != null) { msg.toString().take(250) }
        }
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land")
    fun managementFiltersCartridgesAndCancelLeavesTheAssignmentUntouched() {
        setCompanionEnabled(compose.activity, true)
        compose.setContent {
            MaterialTheme { CartlinkManagement(authorise = { true }, games = listOf(game)) }
        }
        compose.onNodeWithText("Open Arcade Scores").performScrollTo().performClick()
        compose.onNodeWithText("Deluxe · WII").assertExists()
        compose.onNodeWithText("Find a cartridge").performTextInput("Unknown")
        compose.onNodeWithText("No matching cartridges.").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertNull(CartlinkPreferencesStore.activeCompanion(compose.activity, game))
    }

    @Test
    fun emptyShelfOffersAnExplanationInsteadOfAnExternalBrowser() {
        setCompanionEnabled(compose.activity, true)
        compose.setContent {
            MaterialTheme { CartlinkManagement(authorise = { true }) }
        }
        compose.onNodeWithText("Open DeckBench").performScrollTo().performClick()
        compose.onNodeWithText("Add a cartridge to your shelf first.").assertExists()
    }

    @Test
    fun completionShowsGuidanceAndKeepsExactDiagnosticsBehindDisclosure() {
        val path = "riivolution/Deluxe.xml"
        val result = WiiInstallation(game, "Mario Kart Wii", path, listOf("Empty folder /Ghosts adds no replacements"))
        var action = ""
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WiiCompletion(result, { action = "play" }, { action = "mods" }, { action = "storage" })
                }
            }
        }
        compose.onNodeWithText("Installation successful").assertExists()
        compose.onNodeWithText("Mario Kart Wii", substring = true).assertExists()
        compose.onNodeWithText("optional folders", substring = true).assertExists()
        compose.onNodeWithText(path, substring = true).assertDoesNotExist()

        fun click(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()
        click("Play modified cartridge")
        assertEquals("play", action)
        click("Installed modifications")
        assertEquals("mods", action)
        click("Storage Management")
        assertEquals("storage", action)
        click("View installation report")
        compose.onNodeWithText(path, substring = true).assertExists()
        compose.onNodeWithText("/Ghosts", substring = true).assertExists()
    }
}
