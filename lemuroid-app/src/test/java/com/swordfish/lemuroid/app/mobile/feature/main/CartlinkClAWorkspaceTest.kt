package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkClAWorkspaceTest {
    private fun card(
        name: String,
        body: String = "Reference",
    ) = CartlinkReference(title = name, body = body)

    private fun game(title: String) =
        Game(
            id = 1,
            fileName = "$title.gba",
            fileUri = "file:///roms/gba/$title.gba",
            title = title,
            systemId = "gba",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1L,
            cartridgeId = "cl-a-test",
        )

    @Test
    fun multiplePinsCycleAndRemoveOnlyTheSelectedCard() {
        val state = CompanionState()
        state.reference = card("Mudkip")
        state.reference = card("Eevee")
        assertEquals(2, state.pinCount)
        assertEquals("Eevee", state.reference?.title)
        state.nextPin()
        assertEquals("Mudkip", state.reference?.title)
        state.removeCurrentPin()
        assertEquals(1, state.pinCount)
        assertEquals("Eevee", state.reference?.title)
        state.reference = null
        assertEquals(0, state.pinCount)
        assertNull(state.reference)
    }

    @Test
    fun repinningUpdatesAndWorkspaceStaysBounded() {
        val state = CompanionState()
        state.reference = card("Mudkip")
        state.reference = card("Mudkip", "Updated")
        assertEquals(1, state.pinCount)
        assertEquals("Updated", state.reference?.body)
        (1..10).forEach { state.reference = card("Record $it") }
        assertEquals(8, state.pinCount)
        assertEquals("Record 10", state.reference?.title)
        state.nextPin()
        assertEquals("Record 3", state.reference?.title)
    }

    @Test
    fun knownEditionAndCustomGameAreDistinguished() {
        assertEquals("emerald", inferredPokemonEdition(game("Pokemon Emerald")))
        assertNull(inferredPokemonEdition(game("Pokemon Journey")))
        assertNull(inferredPokemonEdition(game("Pokemon Emerald (Hack)")))
    }

    @Test
    fun assignedWorkspaceRestoresMultiplePinsAndSelection() {
        val context = RuntimeEnvironment.getApplication()
        val target = game("Pokemon Emerald")
        CartlinkPreferencesStore.save(
            context,
            target,
            CartlinkCartridgePrefs().withAssignedCompanion(CartlinkRegistry.POKEDECK_ID),
        )
        val key = settings(context, target).name
        context.getSharedPreferences("cartlink-workspace-$key", 0).edit().clear().commit()
        val first = CompanionState()
        first.bindWorkspace(context, target, key)
        first.reference = card("Mudkip")
        first.reference = card("Eevee")
        first.nextPin()
        val restored = CompanionState()
        restored.bindWorkspace(context, target, key)
        assertEquals(2, restored.pinCount)
        assertEquals("Mudkip", restored.reference?.title)
        restored.nextPin()
        assertEquals("Eevee", restored.reference?.title)
    }

    @Test
    fun searchEventsRequireNonceAndBoundedTypedRecords() {
        val state =
            """{"v":2,"type":"search-state","nonce":"session","query":"mud",""" +
                """"kind":"pokemon","kinds":[{"id":"pokemon","label":"Pokémon"}]}"""
        assertEquals("pokemon", (CartlinkSearchProtocol.parse(state, "session") as CartlinkSearchEvent.State).kind)
        assertNull(CartlinkSearchProtocol.parse(state, "wrong"))
        val results =
            """{"v":2,"type":"search-results","nonce":"session","requestId":1,""" +
                """"query":"mud","kind":"pokemon","offset":0,"total":1,""" +
                """"results":[{"id":"mudkip","title":"Mudkip"}],"error":""}"""
        assertEquals(
            "mudkip",
            (CartlinkSearchProtocol.parse(results, "session") as CartlinkSearchEvent.Results).results.single().id,
        )
        assertNull(CartlinkSearchProtocol.parse(results.replace("mudkip", "../mudkip"), "session"))
        assertNull(CartlinkSearchProtocol.parse(results.replace("\"total\":1", "\"total\":0"), "session"))
    }
}
