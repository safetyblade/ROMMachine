package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkFollowEncounterTest {
    private fun snapshot(
        state: String = "battle",
        species: String = "25",
        hp: Int = 12,
    ): String =
        JSONObject()
            .put("available", true)
            .put("live", true)
            .put("source", "native-battle-snapshot")
            .put("schemaVersion", 1)
            .put("adapterId", "gba-emerald-en-v1")
            .put("state", state)
            .put("kind", "wild")
            .put(
                "opponents",
                JSONArray().put(
                    JSONObject().put("pokemonLookup", species).put("level", 5).put("hp", hp).put("maxHp", 20),
                ),
            ).toString()

    @Test
    fun changesOpponentAndHpWithoutRetainingStaleData() {
        assertEquals("Pikachu", CartlinkFollowEncounter.card(snapshot()).title)
        assertEquals(
            listOf("Pikachu" to "Lv. 5 · HP 8/20"),
            CartlinkFollowEncounter.card(snapshot(hp = 8)).attributes,
        )
        assertEquals("Mudkip", CartlinkFollowEncounter.card(snapshot(species = "mudkip")).title)
        for (raw in listOf(null, snapshot("overworld"), snapshot("transition"), snapshot(hp = 21))) {
            val card = CartlinkFollowEncounter.card(raw)
            assertEquals("Follow Encounter", card.title)
            assertTrue(card.attributes.isEmpty())
        }
    }

    @Test
    fun manualPinsRemainIndependentAndAutomaticCardCanBeDismissed() {
        val state = CompanionState()
        val manual = CartlinkReference(title = "Charizard", body = "Manual reference")
        state.reference = manual
        state.updateFollow(CartlinkFollowEncounter.card(snapshot()))
        assertEquals(1, state.pinCount)
        state.configureFollow(true)
        state.updateFollow(CartlinkFollowEncounter.card(snapshot()))
        assertEquals(manual, state.reference)
        assertEquals(manual, state.displayReference)
        assertEquals(2, state.pinCount)
        state.nextPin()
        assertEquals("Pikachu", state.displayReference?.title)
        state.updateFollow(CartlinkFollowEncounter.card(snapshot(species = "mudkip")))
        assertEquals("Mudkip", state.displayReference?.title)
        assertEquals(manual, state.reference)
        state.removeCurrentPin()
        assertFalse(state.followSampling)
        assertEquals(manual, state.displayReference)
        state.updateFollow(CartlinkFollowEncounter.card(snapshot()))
        assertEquals(1, state.pinCount)
        state.configureFollow(false)
        state.configureFollow(true)
        assertTrue(state.followSampling)
        state.updateFollow(CartlinkFollowEncounter.card(snapshot()))
        state.nextPin()
        state.clearFollow()
        assertEquals(manual, state.displayReference)
        state.configureFollow(false)
        assertEquals(manual, state.reference)
    }

    @Test
    fun automaticCardNeverBecomesPersistentManualReference() {
        val state = CompanionState()
        state.configureFollow(true)
        state.updateFollow(CartlinkFollowEncounter.card(snapshot()))
        assertNull(state.reference)
        assertEquals("Pikachu", state.displayReference?.title)
        state.clearFollow()
        assertNull(state.displayReference)
    }
}
