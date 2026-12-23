package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class CartlinkToolsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun rotationPauseAndReboot() {
        val first = ToolClock().toggle(100, 1000).mark(260)
        val restored = ToolClock.read(first.encode())
        assertEquals(listOf(160L), restored.marks)
        assertEquals(60000L, restored.time(60100))
        assertEquals(900L, restored.toggle(1000, 1000).time(8000))
        assertFalse(restored.valid(10, 200000))
    }

    @Test
    fun routeAndPracticeRoundTrip() {
        val route = ToolRoute("test", "Demo", "Practice", "NES", "1", listOf("A", "B"))
        val raw = route.session()
        val clock = ToolClock().toggle(100, 10).mark(210).mark(440)
        route.submit(raw, clock)
        route.submit(raw, clock, 1)
        val data = raw.getJSONObject("data")
        assertEquals(1, data.getJSONArray("runs").length())
        assertEquals(1, data.getJSONArray("attempts").length())
        assertEquals(340L, route.best(data)?.getLong("timeMs"))
        assertEquals(route.points, ToolRoute.imported(JSONObject(raw.toString())).points)
        assertEquals("fusion", CartlinkCatalogue.match("splitrecord", "gba", "Metroid Fusion (Japan)"))
    }

    @Test
    fun syntheticMapPersistsCustomPoints() {
        val prefs = compose.activity.getSharedPreferences("map-test", 0)
        prefs.edit().clear().commit()
        val store = ToolStore(prefs, "map.v1.tide.")
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState())) { ToolMap(store, false) }
                }
            }
        }
        compose.onNodeWithText("+").performScrollTo().performClick()
        compose.onNodeWithText("→").performScrollTo().performClick()
        compose.onNodeWithText("Place at centre").performScrollTo().performClick()
        compose.onNodeWithText("Visited").performScrollTo().performClick()
        compose.onNodeWithText("Pin location").performScrollTo().performClick()
        compose.runOnIdle {
            val restored = ToolStore(prefs, "map.v1.tide.")
            assertEquals("1.5", restored["zDelta.Quay.Surface"])
            assertTrue(restored["xDelta.Quay.Surface"].toFloat() > 0.5f)
            assertTrue(restored["location"].contains("Point 1"))
            assertTrue(restored["Delta.Quay.Surface"].contains("Visited"))
        }
    }

    @Test
    fun forwardedButtonAndTouchShareTheClock() {
        val prefs = compose.activity.getSharedPreferences("timer-test", 0)
        prefs.edit().clear().commit()
        val route = ToolRoute("qa", "Tide Isles", "Any path", "Test", "1", listOf("Quay", "Beacon"))
        val store = ToolStore(prefs, route.key)
        val input = CartlinkRuntimeInput()
        input.configure(true)
        store["binding"] = "96"
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkTrainerHost provides CartlinkTrainerHost(input, null)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            ToolPanel(route, store, store, ToolV1.entries)
                        }
                    }
                }
            }
        }
        compose.runOnIdle { input.button(0, 96, 0) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Split").performScrollTo().performClick()
        compose.onNodeWithText("− Live timer").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("+ Live timer").performScrollTo().performClick()
        compose.onNodeWithText("Finish").performScrollTo().performClick()
        compose.runOnIdle {
            val data = JSONObject(store["session"]).getJSONObject("data")
            assertEquals(2, route.best(data)?.getJSONArray("splits")?.length())
        }
    }

    @Test
    fun arcadeOfflinePinAndSession() {
        assertEquals("tetris-gb", CartlinkCatalogue.match("arcade-scores", "gb", "Tetris"))
        assertEquals("tetris-nes", CartlinkCatalogue.match("arcade-scores", "nes", "Tetris"))
        val prefs = compose.activity.getSharedPreferences("as-test", 0)
        prefs.edit().clear().commit()
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkCardPreferences provides prefs) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ArcadeTools(CartlinkCard.Checklist("as-game-seed-1", emptyList()), arcadeTools.values.toSet())
                    }
                }
            }
        }

        fun tap(label: String) {
            compose.onNodeWithText(label).performScrollTo().performClick()
        }
        tap("+1")
        tap("Save score 1")
        tap("Choose pins")
        tap("Pin Lives")
        tap("Pin Stopwatch")
        tap("Pin Challenge")
        tap("Done")
        tap("Confirm criteria met")
        compose.onNodeWithText("Stopwatch").performScrollTo()
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val format = android.graphics.Bitmap.Config.ARGB_8888
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, format)
            view.draw(android.graphics.Canvas(bitmap))
            val file = java.io.File("build/reports/arcade-pin.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val reopened = ToolStore(prefs, "arcade.v1.game-seed-1.")
            val input = requireNotNull(javaClass.getResourceAsStream("/cartlink/arcade-session.json"))
            val imported = input.bufferedReader().use { arcadeImport(it.readText(), "ikaruga") }
            assertEquals(2, imported.getJSONArray("matches").length())
            assertEquals(300, imported.getJSONArray("scores").getJSONObject(1).getInt("score"))
            val data = arcadeImport(reopened["data"], "game-seed-1")
            data.put("config", JSONObject().put("Score", reopened["Score"]))
            data.put("personalBests", data.getJSONArray("scores"))
            java.io.File("build/reports/arcade-session.json").writeText(data.toString())
            assertEquals(1, data.getJSONArray("scores").getJSONObject(0).getInt("score"))
            assertEquals(1, data.getJSONArray("achievements").length())
            assertEquals("yes", reopened["pinLives"])
            assertTrue(runCatching { arcadeImport(reopened["data"], "other") }.isFailure)
        }
    }

    @Test
    fun raceTimingAndIdentity() {
        val elapsed = ToolClock().toggle(100, 9000).mark(300).mark(700).mark(1150).mark(1600)
        val laps = raceLaps(ToolClock.read(elapsed.encode()), "SLSL")
        assertEquals(listOf(600L, 900L), laps.map { it.ms })
        assertEquals(listOf(450L, 450L), laps.last().sectors)
        assertEquals(null, raceFuel(2.0, 0.0, 1.0, 2))
        assertEquals("gtpsp", CartlinkCatalogue.match("trackrecords", "psp", "Gran Turismo"))
        assertEquals("gt3", CartlinkCatalogue.match("trackrecords", "ps2", "GT3"))
    }

    @Test
    fun browserDeckExchange() {
        val file = requireNotNull(javaClass.getResourceAsStream("/cartlink/browser-deck.json"))
        val doc = file.bufferedReader().use { JSONObject(it.readText()) }
        val imported = JSONObject(deckImport("pokemon-tcg-gbc", doc))
        assertEquals(2, imported.getJSONArray("decks").length())
        val cards = imported.getJSONArray("decks").getJSONObject(0).getJSONArray("cards")
        assertEquals(56, cards.getJSONObject(1).getInt("count"))
        assertEquals(1, imported.getJSONObject("owned").getInt("Bulbasaur"))
        assertEquals("Bulbasaur", imported.getJSONArray("wishlist").getString(0))
        assertTrue(runCatching { deckImport("pokemon-tcg-gbc", doc.put("version", 2)) }.isFailure)
    }

    @Test
    fun deckOfflinePinAndSession() {
        val prefs = compose.activity.getSharedPreferences("deck-test", 0)
        prefs.edit().clear().commit()
        val card =
            CartlinkCard.Checklist(
                "db-pokemon-tcg-gbc",
                listOf(CartlinkCard.Entry("mode", "card"), CartlinkCard.Entry("ref", "Bulbasaur")),
            )
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkCardPreferences provides prefs) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        DeckTools(card, deckTools.values.toSet())
                    }
                }
            }
        }

        fun tap(label: String) {
            compose.onNodeWithText(label).performScrollTo().performClick()
        }

        fun captureDeck(name: String) {
            val view = compose.activity.window.decorView
            val format = android.graphics.Bitmap.Config.ARGB_8888
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, format)
            view.draw(android.graphics.Canvas(bitmap))
            val file = java.io.File("build/reports/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }

        compose.waitUntil(15000) { compose.onAllNodesWithText("New deck").fetchSemanticsNodes().isNotEmpty() }
        tap("New deck")
        tap("Add Bulbasaur")
        tap("Keep Bulbasaur")
        tap("Choose instruments")
        tap("Pin Status")
        tap("Pin Checklist")
        tap("Done")
        tap("Add status")
        tap("Track Bulbasaur")
        tap("○ Bulbasaur")
        tap("Next turn")
        compose.onNodeWithText("Expired").assertExists()
        val start = System.nanoTime()
        repeat(4) { tap("− Life") }
        compose.waitForIdle()
        val elapsed = (System.nanoTime() - start) / 1000000
        compose.runOnIdle {
            captureDeck("deck")
            val saved = ToolStore(prefs, "deck.v1.pokemon-tcg-gbc.")["data"]
            val doc = JSONObject(saved)
            assertEquals(16, doc.getJSONObject("tools").getJSONObject("life").getInt("value"))
            assertTrue(doc.getJSONArray("checks").getJSONObject(0).getBoolean("done"))
            assertTrue(runCatching { deckImport("wrong-game", doc) }.isFailure)
            java.io.File("build/reports/deck.json").writeText(deckImport("pokemon-tcg-gbc", doc))
            java.io.File(
                "build/reports/deck-time.txt",
            ).writeText("4 scroll and click actions with idle wait: $elapsed ms")
        }
    }

    @Test
    fun deckRpgOfflineParty() {
        val prefs = compose.activity.getSharedPreferences("rpg-test", 0)
        prefs.edit().clear().commit()
        val card =
            CartlinkCard.Checklist(
                "db-golden-sun",
                listOf(CartlinkCard.Entry("mode", "rpg"), CartlinkCard.Entry("ref", "member-0")),
            )
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkCardPreferences provides prefs) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        DeckTools(card, deckTools.values.toSet())
                    }
                }
            }
        }

        fun tap(label: String) {
            compose.onNodeWithText(label).performScrollTo().performClick()
        }

        fun captureDeck(name: String) {
            val view = compose.activity.window.decorView
            val format = android.graphics.Bitmap.Config.ARGB_8888
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, format)
            view.draw(android.graphics.Canvas(bitmap))
            val file = java.io.File("build/reports/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }

        compose.waitUntil(15000) { compose.onAllNodesWithText("New party").fetchSemanticsNodes().isNotEmpty() }

        tap("New party")
        tap("Set Party")
        tap("Keep Isaac")
        compose.onNodeWithText("1 / 4 active").performScrollTo()
        compose.runOnIdle {
            captureDeck("db-party")
            val doc = JSONObject(ToolStore(prefs, "deck.v1.golden-sun.")["data"])
            assertEquals("member-0", doc.getJSONArray("references").getString(0))
            val party = doc.getJSONArray("decks").getJSONObject(0)
            assertEquals("Isaac", party.getJSONObject("fields").getString("Active"))
        }
    }

    @Test
    fun raceOfflinePinAndSession() {
        assertEquals(4 to 4.0, raceFuel(9.0, 2.0, 1.0, 6))
        val prefs = compose.activity.getSharedPreferences("race-test", 0)
        prefs.edit().clear().commit()
        val card =
            CartlinkCard.Checklist(
                "tr-gran-turismo-7",
                listOf(
                    CartlinkCard.Entry("track", "monza"),
                    CartlinkCard.Entry("car", "gt7-mazda-787b"),
                    CartlinkCard.Entry("platform", "PlayStation 4"),
                    CartlinkCard.Entry("layout", "custom"),
                ),
            )
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkCardPreferences provides prefs) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        RaceTools(card, raceTools.values.toSet())
                    }
                }
            }
        }

        fun tap(label: String) {
            compose.onNodeWithText(label).performScrollTo().performClick()
        }

        fun captureRace(name: String) {
            val view = compose.activity.window.decorView
            val format = android.graphics.Bitmap.Config.ARGB_8888
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, format)
            view.draw(android.graphics.Canvas(bitmap))
            val file = java.io.File("build/reports/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        tap("Start")
        compose.mainClock.advanceTimeBy(1000)
        tap("Sector")
        compose.mainClock.advanceTimeBy(1000)
        tap("Lap")
        tap("Pause")
        compose.onNodeWithText("Lap timer").performScrollTo()
        compose.runOnIdle { captureRace("tr-timer") }
        tap("Finish")
        tap("Choose instruments")
        tap("Pin Diagram")
        tap("Done")
        tap("Place at centre")
        compose.runOnIdle {
            captureRace("tr")
            val store = ToolStore(prefs, "race.v1.gran-turismo-7.PlayStation 4.monza..gt7-mazda-787b.")
            val lap = org.json.JSONArray(store["times"]).getJSONObject(0)
            assertEquals(2, lap.getJSONArray("sectors").length())
            assertEquals(2, org.json.JSONArray(store["markers"]).length())
            val input = requireNotNull(javaClass.getResourceAsStream("/cartlink/race-session.json"))
            val data = JSONObject(input.bufferedReader().use { it.readText() })
            val r =
                RaceSelection(
                    data.getJSONObject("game"),
                    data.getJSONObject("track"),
                    data.getJSONObject("car"),
                    "PlayStation 4",
                    "",
                )
            raceImport(r, store, data)
            raceImport(r, store, data)
            val exported = raceExport(r, store)
            assertEquals(2, exported.getJSONArray("times").length())
            assertEquals(2, exported.getJSONArray("setups").length())
            assertEquals(3, exported.getJSONArray("markers").length())
            java.io.File("build/reports/race-export.json").writeText(exported.toString())
            assertTrue(runCatching { raceImport(r.copy(platform = "PlayStation 5"), store, data) }.isFailure)
        }
    }
}
