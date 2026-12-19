package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** Profile and cartridge scoped. Old explicit pins are archived once, never overwritten by a search. */
internal class PokemonSaved(context: Context, key: String) {
    private val store = context.getSharedPreferences("cartlink-pokemon-$key", 0)
    val migrated get() = store.getBoolean("migrated", false)

    fun entries(): List<CartlinkReference> {
        val data = JSONArray(store.getString("references", "[]"))
        return (0 until data.length()).mapNotNull { CartlinkReference.fromJson(data.optString(it)) }
    }

    var revision by mutableStateOf(0)
        private set

    private fun write(
        items: List<CartlinkReference>,
        migration: Boolean = migrated,
    ) {
        store.edit().putBoolean("migrated", migration).putString(
            "references",
            JSONArray(
                items.map {
                    it.toJson()
                },
            ).toString(),
        ).apply()
        revision++
    }

    fun migrate(items: List<CartlinkReference>) {
        if (!migrated) write((entries() + items).distinctBy { it.toJson() }, true)
    }

    fun save(item: CartlinkReference) {
        write((entries() + item).distinctBy { it.toJson() })
    }

    fun remove(item: CartlinkReference) {
        write(entries().filterNot { it.toJson() == item.toJson() })
    }
}

@Composable
internal fun SavedPokemonList(
    saved: PokemonSaved,
    active: CartlinkReference?,
    select: (CartlinkReference) -> Unit,
) {
    val items = remember(saved, saved.revision) { saved.entries() }
    if (active != null && active !in items) {
        TextButton(onClick = { saved.save(active) }) { Text("Save " + active.title) }
    }
    if (items.isEmpty()) Text("No saved references")
    items.forEach { item ->
        TextButton(onClick = { select(item) }) { Text(item.title + " · " + (item.subtitle ?: item.body)) }
        TextButton(onClick = { saved.remove(item) }) { Text("Remove " + item.title) }
    }
}

// PokeAPI data/v2/csv snapshot. Search and core records remain available without a network request.
internal class CartlinkDex(context: Context) {
    private val data by lazy {
        context.assets.open("cartlink-dex.json").bufferedReader().use { JSONObject(it.readText()) }
    }

    private fun normalize(text: String) =
        text.lowercase().replace("é", "e").replace("♀", "f").replace("♂", "m")
            .filter { it.isLetterOrDigit() }

    fun search(
        kind: String,
        query: String,
        gen: Int?,
    ): List<CartlinkPokemonLookup.Hit> {
        val key = normalize(CartlinkSearchProtocol.lookup(CartlinkRegistry.POKEDECK_ID, kind, query))
        if (key.isEmpty()) return emptyList()
        val number = key.toIntOrNull()
        val rows = data.getJSONObject(kind)
        return rows.keys().asSequence().mapNotNull { name ->
            val row = rows.getJSONArray(name)
            if (gen != null && row.getInt(1) > gen) return@mapNotNull null
            if (if (number != null) row.getInt(0) != number else !normalize(name).contains(key)) return@mapNotNull null
            CartlinkPokemonLookup.Hit(name, row.getString(0))
        }.sortedWith(
            compareBy<CartlinkPokemonLookup.Hit> { !normalize(it.name).startsWith(key) }
                .thenBy { it.name.length }.thenBy { it.name },
        ).take(40).toList()
    }

    private fun JSONArray.words() = (0 until length()).map { getString(it) }

    fun record(
        name: String,
        gen: Int?,
    ): CartlinkPokemonLookup.Record {
        val row = data.getJSONObject("pokemon").getJSONArray(name)
        val generation = gen ?: 9
        require(row.getInt(1) <= generation) { "Not available in this generation." }
        val past = row.getJSONObject(4)
        val historical = (generation..9).firstNotNullOfOrNull { past.optJSONArray(it.toString()) }
        val types = (historical ?: row.getJSONArray(3)).words()
        val damage = mutableMapOf<Pair<String, String>, Pair<Int, Double>>()
        val chart = data.getJSONArray("chart")
        for (i in 0 until chart.length()) {
            val relation = chart.getJSONArray(i)
            val attack = relation.getString(0)
            val target = relation.getString(1)
            val until = relation.getInt(3)
            if (target !in types || until < generation || (generation < 6 && attack == "fairy") ||
                (generation == 1 && attack in setOf("steel", "dark"))
            ) {
                continue
            }
            val key = attack to target
            if ((damage[key]?.first ?: 10) > until) damage[key] = until to relation.getDouble(2)
        }
        val factors =
            damage.entries.groupBy { it.key.first }.mapValues { (_, entries) ->
                entries.fold(1.0) { f, e -> f * e.value.second }
            }
        return CartlinkPokemonLookup.Record(
            name.replace('-', ' ').replaceFirstChar { it.uppercase() },
            row.getInt(0),
            types,
            factors,
            listOf("HP", "Attack", "Defense", "Sp. attack", "Sp. defense", "Speed").zip(row.getJSONArray(5).words()),
            gen,
            artwork = row.getInt(2),
            abilities =
                if (generation >= 3) {
                    row.getJSONArray(6).words()
                        .filterNot { generation < 5 && it.endsWith("(hidden)") }
                } else {
                    emptyList()
                },
        )
    }

    fun detail(
        kind: String,
        name: String,
        gen: Int?,
    ): CartlinkReference {
        val row = data.getJSONObject(kind).getJSONArray(name)
        val first = row.getInt(1)
        require(gen == null || first <= gen) { "Not available in this generation." }
        return CartlinkReference(
            title = name.replace('-', ' ').replaceFirstChar { it.uppercase() },
            subtitle = if (first == 0) "Edition unverified" else "Introduced in generation $first",
            body = "Current catalogue · " + row.getString(2) + ". Edition details unavailable.",
        )
    }
}
