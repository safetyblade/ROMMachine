package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.net.Uri
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkPokemonLookupTest {
    @Test
    fun searchUsesEditionAndRejectsLaterAbilities() {
        val source = CompanionResources()
        source.seedJsonForTesting(
            Uri.parse("https://pokeapi.co/api/v2/ability/clear-body/"),
            """{"generation":{"name":"generation-iii"},"flavor_text_entries":[
              {"language":{"name":"en"},"version_group":{"name":"ruby-sapphire"},"flavor_text":"Earlier text"},
              {"language":{"name":"en"},"version_group":{"name":"x-y"},"flavor_text":"Later text"}]}""",
        )
        val hit = CartlinkPokemonLookup.Hit("clear-body", "29")

        fun lookup(gen: Int) = CartlinkPokemonLookup.details(source, "ability", hit, gen, "ruby-sapphire")
        assertEquals("Earlier text", lookup(3).body)
        assertTrue(runCatching { lookup(2) }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun offlineSearchIncludesAllCategoriesAndHistoricalCharts() {
        val dex = CartlinkDex(org.robolectric.RuntimeEnvironment.getApplication())
        assertEquals("metang", dex.search("pokemon", "Metung", 3).first().name)
        assertEquals("pikachu", dex.search("pokemon", "#0025", 1).first().name)
        assertEquals("charizard-mega-x", dex.search("pokemon", "Charizard Mega X", 6).first().name)
        assertTrue(dex.search("pokemon", "Charizard Mega X", 3).isEmpty())
        for ((category, name) in listOf("ability" to "levitate", "item" to "potion", "move" to "thunderbolt")) {
            val hit = dex.search(category, name, 3).first()
            assertEquals(name, hit.name)
            assertTrue(dex.detail(category, hit.name, 3).body.isNotBlank())
        }
        assertEquals(1.0, dex.record("metang", 3).factors["ghost"])
        assertEquals(2.0, dex.record("metang", 6).factors["ghost"])
    }

    @Test
    fun searchableBySpeciesNameAndNumber() {
        val index =
            JSONObject(
                """{"results":[{"name":"metagross","url":"https://pokeapi.co/api/v2/pokemon/376/"},
                {"name":"metang","url":"https://pokeapi.co/api/v2/pokemon/375/"}]}""",
            )
        assertEquals(listOf("metang"), CartlinkPokemonLookup.matches(index, "Metang").map { it.name })
        assertEquals(listOf("metang"), CartlinkPokemonLookup.matches(index, "#375").map { it.name })
        assertTrue(CartlinkPokemonLookup.matches(index, "").isEmpty())
    }

    @Test
    fun historicalTypeChartAndSelectedFieldsArePreserved() {
        val steel =
            JSONObject(
                """{"damage_relations":{"double_damage_from":[{"name":"fire"},{"name":"ground"},{"name":"fighting"}]},
                "past_damage_relations":[{"generation":{"name":"generation-v"},
                "damage_relations":{"double_damage_from":[{"name":"fire"},{"name":"ground"},{"name":"fighting"}],
                "half_damage_from":[{"name":"ghost"}]}}]}""",
            )
        val psychic =
            JSONObject(
                """{"damage_relations":{"double_damage_from":[{"name":"ghost"}],
                "half_damage_from":[{"name":"fighting"}]}}""",
            )
        val old = CartlinkPokemonLookup.factors(listOf(steel, psychic), 3)
        val current = CartlinkPokemonLookup.factors(listOf(steel, psychic), 9)
        assertEquals(1.0, old.getValue("ghost"), 0.0)
        assertEquals(2.0, current.getValue("ghost"), 0.0)
        val record =
            CartlinkPokemonLookup.Record(
                "Metang",
                375,
                listOf("steel", "psychic"),
                old,
                listOf("HP" to "60"),
                3,
            )
        val selected = record.reference(weaknesses = true, matchups = false, baseStats = false)
        assertEquals(listOf("Weaknesses"), selected.attributes.map { it.first })
        assertTrue(selected.attributes.single().second.contains("Fire"))
        assertFalse(selected.attributes.single().second.contains("Ghost"))
        assertEquals(selected, CartlinkReference.fromJson(selected.toJson()))
    }
}
