package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkLiveBattleTest {
    @Test
    fun exposesOnlyValidatedBattleFields() {
        val sample = intArrayOf(1, 1, 0, 283, 5, 12, 20, 0, 0, 0, 0)
        val decoded = JSONObject(requireNotNull(CartlinkLiveBattle.decode(sample)))
        assertEquals("battle", decoded.getString("state"))
        assertEquals("mudkip", decoded.getJSONArray("opponents").getJSONObject(0).getString("pokemonLookup"))
        sample[5] = 21
        assertNull(CartlinkLiveBattle.decode(sample))
        assertNull(CartlinkLiveBattle.decode(IntArray(1)))
    }

    @Test
    fun noOpponentPersistsOutsideBattle() {
        val sample = intArrayOf(0, 1, 0, 25, 5, 12, 20, 0, 0, 0, 0)
        val decoded = JSONObject(requireNotNull(CartlinkLiveBattle.decode(sample)))
        assertEquals("overworld", decoded.getString("state"))
        assertEquals(false, decoded.has("opponents"))
    }
}
