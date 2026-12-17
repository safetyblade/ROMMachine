package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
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
class CartlinkContextProtocolTest {
    private fun request(
        topic: String,
        nonce: String = "test-session",
    ): String =
        JSONObject().put("v", 2).put("type", "context-request").put("nonce", nonce)
            .put("requestId", 1).put("topic", topic).toString()

    private fun reply(
        raw: String,
        id: String = CartlinkRegistry.FIGHTDEX_ID,
    ): String? =
        CartlinkContextProtocol.reply(
            raw, "test-session", id, "gc", "Super Smash Bros. Melee",
            "Super Smash Bros. Melee", null, null, false, null,
        )

    @Test
    fun metadataIsBoundedAndCorrelated() {
        val response = JSONObject(requireNotNull(reply(request("game"))))
        assertEquals("context-response", response.getString("type"))
        assertEquals("test-session", response.getString("nonce"))
        assertEquals(1, response.getInt("requestId"))
        val data = response.getJSONObject("data")
        assertEquals("ssbm", data.getString("editionId"))
        assertEquals("title-match", data.getString("editionSource"))
        assertFalse(data.has("romPath"))
        assertFalse(data.has("save"))
    }

    @Test
    fun unsupportedRuntimeTopicsNeverInventData() {
        val capabilities = JSONObject(requireNotNull(reply(request("capabilities")))).getJSONObject("data")
        assertTrue(capabilities.getBoolean("game"))
        assertFalse(capabilities.getBoolean("runtime"))
        assertFalse(capabilities.getBoolean("input"))
        for (topic in listOf("selection", "runtime", "input")) {
            val data = JSONObject(requireNotNull(reply(request(topic)))).getJSONObject("data")
            assertFalse(data.getBoolean("available"))
            assertEquals("no-runtime-provider", data.getString("reason"))
        }
    }

    @Test
    fun rejectsUnapprovedTopicProviderNonceAndExtraFields() {
        assertNull(reply(request("memory")))
        assertNull(reply(request("game", "other-session")))
        assertNull(reply(request("game"), "other-provider"))
        assertNull(reply(JSONObject(request("game")).put("address", 123).toString()))
        assertNull(CartlinkContextProtocol.fightingEdition("Tekken 5 Dark Resurrection (Hack)"))
    }
}
