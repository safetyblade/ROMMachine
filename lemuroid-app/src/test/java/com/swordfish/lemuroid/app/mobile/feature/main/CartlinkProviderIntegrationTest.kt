package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.libretrodroid.GLRetroView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Messages emitted by the deployed reference bundles using controlled context and a real MessageChannel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkProviderIntegrationTest {
    @Test
    fun repeatedSearchSurvivesLongSessionsWithoutAllowingFloods() {
        val budget = CartlinkBurst(160)
        repeat(500) { assertTrue(budget.accept(it * 500L)) }
        val burst = CartlinkBurst(24)
        repeat(24) { assertTrue(burst.accept(10)) }
        assertFalse(burst.accept(60009))
        assertTrue(burst.accept(60010))
    }

    @Test
    fun fightdexMenuPinWhileGameplayIsDetachedSurvivesQuotedWorkspaceAndRestoresVisibility() {
        val context = RuntimeEnvironment.getApplication()
        for (system in listOf("dc", "vita", "ps2")) {
            val game =
                Game(
                    id = 7, fileName = "Fighter", fileUri = "file:///Fighter", title = "Fighter",
                    systemId = system, developer = null, coverFrontUrl = null, lastIndexedAt = 2L,
                    cartridgeId = "detached-$system",
                )
            CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion("fightdex"))
            val key = settings(context, game).name
            val host = CompanionState().also { it.bindWorkspace(context, game, key) }
            host.hidden = true
            host.fullyHidden = true
            val menu = CompanionState().also { it.bindWorkspace(context, game, key) }
            repeat(8) {
                val card = CartlinkReference("fightdex", "Move $it", "\"".repeat(2400))
                assertTrue(menu.commitPin(card))
            }
            host.reload(context, game)
            assertEquals("Move 7", host.reference?.title)
            assertEquals(8, host.pinCount)
            assertFalse(host.hidden)
            assertFalse(host.fullyHidden)
        }
    }

    @Test
    fun fightdexBuilderNegotiatesSearchBeforePinningWithoutDuplicatingThePicker() {
        for (pageSearch in listOf(false, true)) {
            val mode = CartlinkSearchProtocol.mode(CartlinkRegistry.FIGHTDEX_ID, pageSearch)
            assertTrue(mode.inPage)
            assertTrue(mode.negotiate)
        }
        assertFalse(CartlinkSearchProtocol.mode(CartlinkRegistry.POKEDECK_ID, true).negotiate)
        assertTrue(CartlinkSearchProtocol.mode(CartlinkRegistry.POKEDECK_ID, false).negotiate)
    }

    private val nonce = "c22b4741-ec9d-d736-667f-5e004e3a7d74"

    @Test fun delayedReadySurvivesRetriesAndDisposalRevokesTheWinner() {
        val closed = mutableListOf<Any>()
        val handshake = CartlinkHandshake<Any> { closed.add(it) }
        val first = Any()
        val retry = Any()
        assertTrue(handshake.offer(first))
        assertTrue(handshake.offer(retry))
        assertFalse(handshake.accept(first, false))
        assertTrue(handshake.accept(first, true))
        assertFalse(handshake.accept(retry, true))
        assertEquals(listOf(retry), closed)
        handshake.dispose()
        assertFalse(handshake.accept(first, true))
        assertEquals(listOf(retry, first), closed)
        assertEquals("Metang", CartlinkSearchProtocol.lookup("pokedeck", "pokemon", "Metung"))
        assertEquals("Rayquaza", CartlinkSearchProtocol.lookup("pokedeck", "pokemon", "Black Rayquaza"))
        assertEquals("Rayquaza", CartlinkSearchProtocol.lookup("pokedeck", "pokemon", "Shiny Rayquaza"))
        assertEquals("Black Rayquaza", CartlinkSearchProtocol.lookup("fightdex", "moves", "Black Rayquaza"))
        assertEquals("PokeDesk", CartlinkRegistry.pokedeck.displayName)
        assertEquals("pokedeck", CartlinkRegistry.pokedeck.id)
        assertEquals("Metung", CartlinkSearchProtocol.lookup("fightdex", "moves", "Metung"))
    }

    private fun replay(spec: CartlinkCompanionSpec): List<CartlinkReference> {
        val pokemon = spec.id == CartlinkRegistry.POKEDECK_ID
        val title = if (pokemon) "Pokémon Emerald" else "Street Fighter III 3rd Strike"
        val directory = if (pokemon) "pokecartdex" else "fightdex"
        val rows = JSONArray(requireNotNull(javaClass.getResource("/cartlink/$directory.json")).readText())
        val cards = mutableListOf<CartlinkReference>()
        val topics = mutableSetOf<String>()
        var results = 0
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val raw = row.toString()
            when (row.getString("type")) {
                "context-request" -> {
                    val reply =
                        requireNotNull(
                            CartlinkContextProtocol.reply(
                                raw, nonce, spec.id, if (pokemon) "gba" else "arcade", "custom", title,
                                if (pokemon) "emerald" else null, if (pokemon) 3 else null, false, null,
                            ),
                        )
                    val response = JSONObject(reply)
                    assertEquals(row.getInt("requestId"), response.getInt("requestId"))
                    val topic = response.getString("topic")
                    topics.add(topic)
                    val data = response.getJSONObject("data")
                    if (topic == "game") {
                        assertEquals(if (pokemon) "emerald" else "sf3-3s", data.getString("editionId"))
                        if (!pokemon) assertTrue(data.getBoolean("nativeTrainer") && data.getBoolean("nativePlaylist"))
                    } else {
                        assertFalse(data.getBoolean("available"))
                    }
                }
                "search-state" -> assertTrue(CartlinkSearchProtocol.parse(raw, nonce) is CartlinkSearchEvent.State)
                "search-results" -> {
                    val hit = CartlinkSearchProtocol.parse(raw, nonce) as CartlinkSearchEvent.Results
                    assertEquals(if (pokemon) "mudkip" else "sf3-ryu-st-lp", hit.results.first().id)
                    results++
                }
                "reference" -> {
                    assertNull(CartlinkProtocol.parseMessage(raw, "expired", spec))
                    assertNull(CartlinkProtocol.parseMessage(raw, nonce, spec, profileAllowed = false))
                    val ref = requireNotNull(CartlinkProtocol.parseMessage(raw, nonce, spec))
                    cards += requireNotNull(CartlinkReference.fromJson(ref.toJson()))
                }
                else -> error("Unexpected provider response")
            }
        }
        assertEquals(if (pokemon) setOf("game", "runtime", "battle") else setOf("game"), topics)
        assertEquals(1, results)

        val context = RuntimeEnvironment.getApplication()
        val game =
            Game(
                id = 1, fileName = "local", fileUri = "file:///local", title = title,
                systemId = if (pokemon) "gba" else "arcade", developer = null, coverFrontUrl = null,
                lastIndexedAt = 1L, cartridgeId = "production-$directory",
            )
        CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion(spec.id))
        val key = settings(context, game).name
        val state = CompanionState()
        state.bindWorkspace(context, game, key)
        cards.forEach { state.reference = it }
        val reopened = CompanionState()
        reopened.bindWorkspace(context, game, key)
        assertEquals(if (pokemon) 1 else cards.size, reopened.pinCount)
        assertEquals(cards.last().title, reopened.reference?.title)
        return cards
    }

    @Test
    fun pokecartdexSavedBattleAndManualReferencesStayDistinct() {
        val pins = replay(CartlinkRegistry.pokedeck)
        assertEquals(listOf("Mudkip · Saved party", "Zigzagoon · Battle snapshot", "Mudkip"), pins.map { it.title })
        assertTrue("HP" to "10/14" in pins[1].attributes)
        assertFalse(CartlinkSearchProtocol.showResults("pokedeck", ""))
    }

    @Test
    fun fightdexTrainerAndPlaylistReachTheNativeMatcher() {
        val pins = replay(CartlinkRegistry.fightdex)
        assertTrue(CartlinkSearchProtocol.showResults("fightdex", ""))
        val move = CartlinkCardContract.parse(requireNotNull(pins.first().interactiveCard)) as CartlinkCard.Combo
        val queue = CartlinkCardContract.parse(requireNotNull(pins.last().interactiveCard)) as CartlinkCard.Playlist
        val plan = requireNotNull(move.trainer)
        assertEquals(plan, queue.entries.single().combo.trainer)
        val key = KeyEvent.KEYCODE_BUTTON_A
        val matcher = CartlinkTrainerMatcher(plan, mapOf("LP" to key), false)
        val axis = CartlinkRuntimeInput.Event(1, 1, 100, 0, "axis", GLRetroView.MOTION_SOURCE_DPAD, x = 0f, y = 0f)
        assertNull(matcher.accept(axis, 0))
        assertEquals(1, matcher.accept(CartlinkRuntimeInput.Event(2, 1, 120, 0, "button", key, true), 0))
        var progress = CartlinkPlaylistProgress()
        repeat(3) { progress = progress.complete(queue, true) }
        assertEquals(1, progress.index)
        assertEquals(3, CartlinkPlaylistProgress.decode(progress.encode(), queue).matched)
    }

    @Test
    fun fighterRefreshRejectsOldResultsEvenWhenQueryAndPageAreUnchanged() {
        val previous = CartlinkSearchProtocol.Request(1, "ryu", "moves", 0)
        val next = CartlinkSearchProtocol.Request(2, "ryu", "moves", 0)
        assertFalse(next.matches(previous.timeout()))
        assertTrue(next.matches(next.timeout()))
        assertTrue(next.timeout().error.isNotBlank())
        assertFalse(next.matches(next.timeout().copy(offset = 12)))
        assertEquals("sf3-3s", CartlinkContextProtocol.fightingEdition("custom", "Street Fighter III 3rd Strike"))
        assertNull(CartlinkContextProtocol.fightingEdition("custom", "Street Fighter III 3rd Strike hack"))
    }

    @Test
    fun ownerEditionAndLiveProviderPinsSurviveRecreation() {
        for (title in listOf("Soulcalibur II (USA).xiso", "Soul Calibur 2 (Europe) (Rev 1).xiso.iso")) {
            assertEquals("sc2", CartlinkContextProtocol.fightingEdition(title))
        }
        assertNull(CartlinkContextProtocol.fightingEdition("Soulcalibur III (USA).iso"))
        val context = RuntimeEnvironment.getApplication()
        for ((name, spec) in listOf("fight" to CartlinkRegistry.fightdex, "poke" to CartlinkRegistry.pokedeck)) {
            val game =
                Game(
                    id = 2, fileName = "local", fileUri = "file:///local", title = name,
                    systemId = if (name == "fight") "xbox" else "gba", developer = null, coverFrontUrl = null,
                    lastIndexedAt = 2L, cartridgeId = "recovery-$name",
                )
            CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion(spec.id))
            val key = settings(context, game).name
            val state = CompanionState()
            state.bindWorkspace(context, game, key)
            val rows = JSONArray(requireNotNull(javaClass.getResource("/cartlink/$name.json")).readText())
            val delivery = CartlinkDelivery(context, key, spec.id, nonce)
            for (i in 0 until rows.length()) {
                val pin = requireNotNull(CartlinkProtocol.parseMessage(rows.getJSONObject(i).toString(), nonce, spec))
                assertTrue(state.commitPin(pin))
                assertTrue(delivery.saved(pin))
            }
            val restored = CompanionState()
            restored.reference = CartlinkReference(title = "Pikachu", body = "Stale bundle")
            restored.bindWorkspace(context, game, key)
            val selected = requireNotNull(restored.reference)
            if (name == "fight") {
                val card = CartlinkCardContract.parse(requireNotNull(selected.interactiveCard)) as CartlinkCard.Playlist
                assertEquals(6, card.entries.size)
                assertEquals("sc2", card.edition)
            } else {
                assertEquals("Ralts · Base stats", selected.title)
            }
            assertEquals("persisted", JSONObject(delivery.previous()!!).getString("stage"))
            assertTrue(delivery.drawn(selected))
            assertFalse(delivery.drawn(selected))
            assertEquals("rendered", JSONObject(delivery.previous()!!).getString("stage"))
        }
    }

    @Test
    fun manualRumbleRosesAndSpawnPinsRestoreTheCurrentCardOnSeparateCartridges() {
        val context = RuntimeEnvironment.getApplication()
        val spec = CartlinkRegistry.fightdex
        val rows = JSONArray(requireNotNull(javaClass.getResource("/cartlink/fight.json")).readText())
        val saved = rows.getJSONObject(rows.length() - 1)
        val playlist = saved.getJSONObject("interactive")
        assertEquals("sc2", playlist.getString("edition"))
        val combo = playlist.getJSONArray("entries").getJSONObject(0).getJSONObject("combo")
        for ((platform, name) in listOf("ps2" to "Rumble Roses", "xbox" to "Soulcalibur II")) {
            val game =
                Game(
                    id = 3, fileName = name, fileUri = "file:///$platform", title = name, systemId = platform,
                    developer = null, coverFrontUrl = null, lastIndexedAt = 2L, cartridgeId = "new-pins-$platform",
                )
            CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion(spec.id))
            val key = settings(context, game).name
            val state = CompanionState()
            state.bindWorkspace(context, game, key)
            val delivery = CartlinkDelivery(context, key, spec.id, nonce)
            val basic =
                JSONObject(saved.toString()).apply {
                    remove("interactive")
                    put("title", "$name reference")
                    put("body", "Manual practice")
                }
            val messages =
                if (platform == "ps2") {
                    listOf(basic)
                } else {
                    listOf(
                        saved,
                        basic,
                        JSONObject(basic.toString()).put("interactive", combo),
                    )
                }
            for (message in messages) {
                state.hidden = true
                state.fullyHidden = true
                val pin = requireNotNull(CartlinkProtocol.parseMessage(message.toString(), nonce, spec))
                assertTrue(state.commitPin(pin) && delivery.saved(pin))
                assertFalse(state.hidden || state.fullyHidden)
                val reopened = CompanionState()
                reopened.bindWorkspace(context, game, key)
                assertEquals(pin, reopened.displayReference)
                assertTrue(delivery.drawn(requireNotNull(reopened.displayReference)))
            }
            if (platform == "xbox") assertTrue(state.otherPins().any { it.interactiveCard == playlist.toString() })
        }
    }

    @Test
    fun libraryIsNonceBoundPersistentAndIsolated() {
        val context = RuntimeEnvironment.getApplication()

        fun bridge(key: String) = CartlinkDelivery(context, key, "fightdex", nonce)
        val packet =
            JSONObject().put("v", 2).put("type", "playlist-library").put("nonce", nonce)
                .put("key", "draft").put("requestId", 1).put("op", "write").put("value", "Owner training")
        val events = mutableListOf<JSONObject>()

        fun send(msg: String) {
            events.add(JSONObject(msg))
        }
        assertTrue(bridge("one").library(packet.toString(), ::send))
        assertTrue(events.last().getBoolean("ok"))
        packet.put("op", "read")
        bridge("one").library(packet.toString(), ::send)
        assertEquals("Owner training", events.last().getString("value"))
        bridge("two").library(packet.toString(), ::send)
        assertFalse(events.last().has("value"))
        packet.put("key", "../unsafe")
        bridge("one").library(packet.toString(), ::send)
        assertFalse(events.last().getBoolean("ok"))
        assertFalse(bridge("one").library(packet.put("nonce", "expired").toString(), ::send))
    }

    @Test fun manualProviderDeliveryAcrossCartridges() {
        val context = RuntimeEnvironment.getApplication()
        val spec = requireNotNull(CartlinkRegistry.byId("fightdex"))
        val titles = mapOf("sfxt" to "vita", "sc1hd" to "dc", "t3" to "psx", "sc2" to "ps2")
        for ((edition, system) in titles) {
            val game =
                Game(
                    fileName = "test",
                    fileUri = "file:///test",
                    title = edition,
                    systemId = system,
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 1,
                )
            CartlinkPreferencesStore.save(context, game, CartlinkCartridgePrefs().withAssignedCompanion(spec.id))
            val key = settings(context, game).name
            val state = CompanionState().apply { bindWorkspace(context, game, key) }
            val basic = CartlinkReference(spec.id, "Manual move", "LP")
            assertTrue(state.commitPin(basic))
            val synthetic = """{"id":"manual","kind":"playlist","edition":"manual-$edition","entries":[
              {"combo":{"id":"one","kind":"combo","steps":[{"input":"A","note":"Test"}]},"target":2}]}"""
            assertTrue(state.commitPin(basic.copy(interactiveCard = synthetic), true))
            assertEquals(1, state.pinCount)
            val dir = System.getenv("CARTLINK_EXAMPLES") ?: continue
            val pins = JSONArray(java.io.File(dir, "$edition-pins.json").readText())
            assertEquals(3, pins.length())
            repeat(3) { i ->
                val payload = pins.getJSONObject(i)
                val card =
                    requireNotNull(CartlinkProtocol.parseMessage(payload.toString(), payload.getString("nonce"), spec))
                assertTrue(state.commitPin(card))
                val restored = CompanionState().apply { bindWorkspace(context, game, key) }
                assertEquals(card, restored.reference)
            }
        }
    }
}
