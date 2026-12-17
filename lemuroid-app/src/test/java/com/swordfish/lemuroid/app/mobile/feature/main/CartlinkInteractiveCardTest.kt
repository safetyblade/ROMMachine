package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkInteractiveCardTest {
    private val examples =
        listOf(
            """{"id":"combo","kind":"combo","steps":[{"input":"A"}]}""",
            """{"id":"check","kind":"checklist","entries":[{"id":"a","label":"Task"}]}""",
            """{"id":"map","kind":"map","region":"Region","markers":[{"id":"a","label":"Point","x":0.2,"y":0.8}]}""",
            """{"id":"progress","kind":"progress","label":"Count","target":10,"initial":2}""",
            """{"id":"calc","kind":"calculator","operation":"multiply",""" +
                """"left":"A","right":"B","initialLeft":2,"initialRight":3}""",
            """{"id":"compare","kind":"comparison","values":[{"label":"A","value":2}]}""",
        )

    @Test
    fun allKindsRoundTripThroughNativePinProtocolAndSavedReference() {
        for (example in examples) {
            val payload =
                """{"v":2,"type":"reference","nonce":"n","companionId":"pokedeck",""" +
                    """"title":"Example","body":"Fallback","interactive":$example}"""
            val card = CartlinkProtocol.parseMessage(payload, "n", CartlinkRegistry.pokedeck)
            assertNotNull(card)
            val reference = requireNotNull(card)
            assertNotNull(CartlinkCardContract.parse(requireNotNull(reference.interactiveCard)))
            assertEquals(reference, CartlinkReference.fromJson(reference.toJson()))
            assertNull(CartlinkProtocol.parseMessage(payload, "wrong", CartlinkRegistry.pokedeck))
        }
    }

    @Test
    fun invalidInteractivePayloadsFailClosed() {
        assertNull(CartlinkCardContract.parse(examples[2].replace("0.2", "2")))
        assertNull(CartlinkCardContract.parse(examples[3].replace("\"initial\":2", "\"initial\":20")))
        assertNull(CartlinkCardContract.parse(examples[4].replace("multiply", "eval")))
        assertNull(
            CartlinkCardContract.parse(
                examples[0].replace("\"input\":\"A\"", "\"input\":\"A\",\"script\":\"code\""),
            ),
        )
    }

    @Test
    fun arithmeticIsBoundedAndNeverEvaluatesCode() {
        assertEquals(6.0, requireNotNull(CartlinkCardContract.calculate("multiply", 2.0, 3.0)), 0.0)
        assertEquals(10.0, requireNotNull(CartlinkCardContract.calculate("percent", 50.0, 20.0)), 0.0)
        assertNull(CartlinkCardContract.calculate("divide", 1.0, 0.0))
        assertNull(CartlinkCardContract.calculate("eval", 1.0, 2.0))
        assertNull(CartlinkCardContract.calculate("add", Double.NaN, 1.0))
    }

    @Test
    fun stateIsIsolatedByWorkspaceProviderAndRevision() {
        val context = RuntimeEnvironment.getApplication()
        val a = context.getSharedPreferences("cl-c-test-a", 0)
        val b = context.getSharedPreferences("cl-c-test-b", 0)
        a.edit().clear().commit()
        b.edit().clear().commit()
        val raw = examples[0]
        val card = requireNotNull(CartlinkCardContract.parse(raw))
        val key = CartlinkCardState.key("provider-a", card, raw)
        CartlinkCardState.write(a, key, "1")
        assertEquals("1", CartlinkCardState.read(a, key))
        assertNull(CartlinkCardState.read(b, key))
        assertNull(CartlinkCardState.read(a, CartlinkCardState.key("provider-b", card, raw)))
        assertNull(CartlinkCardState.read(a, CartlinkCardState.key("provider-a", card, raw + " ")))
    }

    @Test
    fun sameTitleInteractiveCardsAreDistinguishedByStableId() {
        val state = CompanionState()
        state.reference = CartlinkReference(title = "Example", body = "A", interactiveCard = examples[0])
        state.reference = CartlinkReference(title = "Example", body = "B", interactiveCard = examples[1])
        assertEquals(2, state.pinCount)
        state.reference = CartlinkReference(title = "Updated", body = "A", interactiveCard = examples[0])
        assertEquals(2, state.pinCount)
        assertEquals("Updated", state.reference?.title)
        assertTrue(state.reference?.interactiveCard != null)
    }
}
