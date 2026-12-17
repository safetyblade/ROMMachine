package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONArray
import org.json.JSONObject

/** Fixed-size native result, not an arbitrary memory read. */
internal object CartlinkLiveBattle {
    fun decode(values: IntArray): String? {
        if (values.size != 11 || values[0] !in 0..2) return null
        val data =
            JSONObject()
                .put("available", true)
                .put("source", "native-battle-snapshot")
                .put("editionId", "emerald")
                .put("live", true)
                .put("capture", "consult-open")
        if (values[0] != 1) {
            return data.put("state", if (values[0] == 0) "overworld" else "transition").toString()
        }
        if (values[1] !in 1..2 || values[2] !in 0..1) return null
        val opponents = JSONArray()
        repeat(values[1]) { i ->
            val p = 3 + i * 4
            val lookup = CartlinkEmeraldParty.speciesLookup(values[p]) ?: return null
            val level = values[p + 1]
            val hp = values[p + 2]
            val maxHp = values[p + 3]
            if (level !in 1..100 || maxHp !in 1..714 || hp !in 1..maxHp) return null
            opponents.put(
                JSONObject()
                    .put("pokemonLookup", lookup)
                    .put("level", level)
                    .put("hp", hp)
                    .put("maxHp", maxHp),
            )
        }
        return data.put("state", "battle")
            .put("kind", if (values[2] == 0) "wild" else "trainer")
            .put("opponents", opponents).toString()
    }
}
