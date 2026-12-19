package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject

/** No network, web provider, or persistent storage on the gameplay sampling path. */
internal object CartlinkFollowEncounter {
    const val INTERVAL_MS = 750L

    // National species 1–251 from pret/pokeemerald's published species constants.
    private val names =
        (
            "bulbasaur ivysaur venusaur charmander charmeleon charizard squirtle wartortle blastoise " +
                "caterpie metapod butterfree weedle kakuna beedrill pidgey pidgeotto pidgeot " +
                "rattata raticate spearow fearow ekans arbok pikachu raichu sandshrew " +
                "sandslash nidoran-f nidorina nidoqueen nidoran-m nidorino nidoking clefairy clefable " +
                "vulpix ninetales jigglypuff wigglytuff zubat golbat oddish gloom vileplume " +
                "paras parasect venonat venomoth diglett dugtrio meowth persian psyduck " +
                "golduck mankey primeape growlithe arcanine poliwag poliwhirl poliwrath abra " +
                "kadabra alakazam machop machoke machamp bellsprout weepinbell victreebel tentacool " +
                "tentacruel geodude graveler golem ponyta rapidash slowpoke slowbro magnemite " +
                "magneton farfetchd doduo dodrio seel dewgong grimer muk shellder " +
                "cloyster gastly haunter gengar onix drowzee hypno krabby kingler " +
                "voltorb electrode exeggcute exeggutor cubone marowak hitmonlee hitmonchan lickitung " +
                "koffing weezing rhyhorn rhydon chansey tangela kangaskhan horsea seadra " +
                "goldeen seaking staryu starmie mr-mime scyther jynx electabuzz magmar " +
                "pinsir tauros magikarp gyarados lapras ditto eevee vaporeon jolteon " +
                "flareon porygon omanyte omastar kabuto kabutops aerodactyl snorlax articuno " +
                "zapdos moltres dratini dragonair dragonite mewtwo mew chikorita bayleef " +
                "meganium cyndaquil quilava typhlosion totodile croconaw feraligatr sentret furret " +
                "hoothoot noctowl ledyba ledian spinarak ariados crobat chinchou lanturn " +
                "pichu cleffa igglybuff togepi togetic natu xatu mareep flaaffy " +
                "ampharos bellossom marill azumarill sudowoodo politoed hoppip skiploom jumpluff " +
                "aipom sunkern sunflora yanma wooper quagsire espeon umbreon murkrow " +
                "slowking misdreavus unown wobbuffet girafarig pineco forretress dunsparce gligar " +
                "steelix snubbull granbull qwilfish scizor shuckle heracross sneasel teddiursa " +
                "ursaring slugma magcargo swinub piloswine corsola remoraid octillery delibird " +
                "mantine skarmory houndour houndoom kingdra phanpy donphan porygon2 stantler " +
                "smeargle tyrogue hitmontop smoochum elekid magby miltank blissey raikou " +
                "entei suicune larvitar pupitar tyranitar lugia ho-oh celebi"
        ).split(" ")

    private fun displayName(lookup: String): String {
        val id = lookup.toIntOrNull()
        val name =
            if (id != null) {
                names.getOrNull(id - 1) ?: "Pokémon #$id"
            } else {
                lookup
            }
        return when (name) {
            "nidoran-f" -> "Nidoran ♀"
            "nidoran-m" -> "Nidoran ♂"
            "farfetchd" -> "Farfetch'd"
            "mr-mime" -> "Mr. Mime"
            "ho-oh" -> "Ho-Oh"
            else -> name.replaceFirstChar { it.uppercase() }
        }
    }

    fun card(snapshot: String?): CartlinkReference {
        fun status(body: String) =
            CartlinkReference(
                title = "Follow Encounter",
                subtitle = "PokeDeck · Automatic",
                body = body,
            )

        if (snapshot == null || snapshot.length > 2048) {
            return status("Live detection unavailable. Open CARTLINK for manual search.")
        }
        return runCatching {
            val data = JSONObject(snapshot)
            require(data.optBoolean("available") && data.optBoolean("live"))
            require(data.optString("source") == "native-battle-snapshot")
            require(data.optInt("schemaVersion") == 1)
            require(data.optString("adapterId").matches(Regex("[a-z0-9-]{1,64}")))
            when (data.getString("state")) {
                "overworld" -> status("No active battle. Waiting for an encounter.")
                "transition" -> status("Battle changing or unsupported. Waiting for a valid opponent.")
                "battle" -> {
                    val opponents = data.getJSONArray("opponents")
                    require(opponents.length() in 1..2)
                    val kind = data.getString("kind")
                    require(kind in setOf("wild", "trainer"))
                    val rows =
                        (0 until opponents.length()).map { i ->
                            val mon = opponents.getJSONObject(i)
                            val lookup = mon.getString("pokemonLookup")
                            require(lookup.matches(Regex("([1-9][0-9]{0,2}|[a-z-]{1,24})")))
                            val level = mon.getInt("level")
                            val hp = mon.getInt("hp")
                            val maxHp = mon.getInt("maxHp")
                            require(level in 1..100 && maxHp in 1..714 && hp in 1..maxHp)
                            displayName(lookup) to "Lv. $level · HP $hp/$maxHp"
                        }
                    CartlinkReference(
                        title = rows.joinToString(" / ") { it.first },
                        subtitle = "PokeDeck · Follow Encounter",
                        body =
                            if (kind == "wild") {
                                "Wild battle · Live observation"
                            } else {
                                "Trainer battle · Live observation"
                            },
                        imageUrl =
                            opponents.getJSONObject(0).getString("pokemonLookup").let { lookup ->
                                (lookup.toIntOrNull() ?: (names.indexOf(lookup) + 1)).takeIf { it in 1..386 }
                                    ?.let(CartlinkPokemonLookup::sprite)
                            },
                        attributes = rows,
                    )
                }
                else -> status("Live detection unavailable. Open CARTLINK for manual search.")
            }
        }.getOrElse { status("Live detection unavailable. Open CARTLINK for manual search.") }
    }
}
