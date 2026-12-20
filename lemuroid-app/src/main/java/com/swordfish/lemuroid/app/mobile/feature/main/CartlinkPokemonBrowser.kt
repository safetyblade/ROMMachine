package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object CartlinkPokemonLookup {
    data class Hit(val name: String, val number: String)

    data class Record(
        val title: String,
        val number: Int,
        val types: List<String>,
        val factors: Map<String, Double>,
        val stats: List<Pair<String, String>>,
        val generation: Int?,
        val artwork: Int = number,
        val abilities: List<String> = emptyList(),
        val learnset: List<String> = emptyList(),
        val evolutionId: String? = null,
    ) {
        fun reference(
            weaknesses: Boolean,
            matchups: Boolean,
            baseStats: Boolean,
            resists: Boolean = matchups,
            immune: Boolean = matchups,
        ): CartlinkReference {
            val rows = mutableListOf<Pair<String, String>>()
            if (weaknesses) {
                rows += "Weaknesses" to groups(factors.filterValues { it > 1.0 }).ifEmpty { "None" }
            }
            if (resists) rows += "Resists" to groups(factors.filterValues { it > 0.0 && it < 1.0 }).ifEmpty { "None" }
            if (immune) rows += "Immune" to groups(factors.filterValues { it == 0.0 }).ifEmpty { "None" }
            if (baseStats) rows += stats
            return CartlinkReference(
                title = title,
                subtitle = generation?.let { "Gen $it · Standard chart" } ?: "Current reference",
                body =
                    if (baseStats) {
                        "Base stats: current species data. Not live or hack-specific."
                    } else {
                        "Type chart only."
                    },
                tags = types.map(::pretty),
                imageUrl = sprite(artwork),
                attributes = rows,
                protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
            )
        }
    }

    fun sprite(id: Int) = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/$id.png"

    val kinds = mapOf("pokemon" to "Pokémon & forms", "move" to "Moves", "ability" to "Abilities", "item" to "Items")
    private val safeName = Regex("[-a-z0-9]{1,100}")
    private val generations = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix")

    private fun pretty(value: String) =
        value.split("-").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }

    private fun JSONObject.entries(key: String): List<JSONObject> =
        optJSONArray(key)?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it) } }.orEmpty()

    private fun generation(value: JSONObject): Int? {
        val name = value.optJSONObject("generation")?.optString("name") ?: return null
        return generations.indexOf(name.removePrefix("generation-")).takeIf { it >= 0 }?.plus(1)
    }

    private fun historical(
        data: JSONObject,
        key: String,
        gen: Int?,
    ): JSONObject =
        if (gen == null) {
            data
        } else {
            data.entries(key).filter { (generation(it) ?: 0) >= gen }.minByOrNull { generation(it) ?: 99 } ?: data
        }

    internal fun matches(
        index: JSONObject,
        query: String,
    ): List<Hit> {
        val term = query.trim().lowercase().replace(Regex("[ _]+"), "-").removePrefix("#")
        if (term.isBlank()) return emptyList()
        return index.entries("results").mapNotNull {
            val name = it.optString("name")
            val number = it.optString("url").trimEnd('/').substringAfterLast('/')
            Hit(name, number).takeIf { safeName.matches(name) && number.isNotBlank() && number.all(Char::isDigit) }
        }.filter { if (term.all(Char::isDigit)) it.number == term else it.name.contains(term) }
            .sortedWith(compareBy<Hit> { !it.name.startsWith(term) }.thenBy { it.name }).take(40)
    }

    internal fun groups(values: Map<String, Double>): String =
        values.entries.sortedByDescending { it.value }.groupBy { it.value }.entries.joinToString(
            "; ",
        ) { (factor, entries) ->
            val label = if (factor == factor.toInt().toDouble()) factor.toInt().toString() else factor.toString()
            "$label× " + entries.map { pretty(it.key) }.sorted().joinToString(", ")
        }

    internal fun factors(
        types: List<JSONObject>,
        gen: Int?,
    ): Map<String, Double> {
        val result = mutableMapOf<String, Double>()
        for (data in types) {
            val relations = historical(data, "past_damage_relations", gen).getJSONObject("damage_relations")
            for ((key, multiplier) in listOf(
                "double_damage_from" to 2.0,
                "half_damage_from" to 0.5,
                "no_damage_from" to 0.0,
            )) {
                for (entry in relations.entries(key)) {
                    val type = entry.getString("name")
                    val unavailable =
                        (gen != null && gen < 6 && type == "fairy") || (gen == 1 && type in setOf("dark", "steel"))
                    if (unavailable) continue
                    result[type] = (result[type] ?: 1.0) * multiplier
                }
            }
        }
        return result
    }

    private fun json(
        resources: CompanionResources,
        kind: String,
        name: String? = null,
    ): JSONObject {
        require(kind in kinds || kind in setOf("pokemon-species", "type", "evolution-chain"))
        require(name == null || safeName.matches(name))
        val suffix = if (name == null) "?limit=20000" else "$name/"
        val response = resources.fetch(Uri.parse("https://pokeapi.co/api/v2/$kind/$suffix"))
        check(response.statusCode == 200) { "Reference service unavailable. Retry." }
        return JSONObject(response.data.bufferedReader().use { it.readText() })
    }

    fun search(
        resources: CompanionResources,
        query: String,
        kind: String = "pokemon",
    ): List<Hit> = matches(json(resources, kind), CartlinkSearchProtocol.lookup("pokedeck", kind, query))

    fun details(
        resources: CompanionResources,
        kind: String,
        hit: Hit,
        gen: Int?,
        edition: String?,
    ): CartlinkReference {
        require(kind in kinds && kind != "pokemon")
        val data = json(resources, kind, hit.name)
        val introduced = generation(data)
        check(gen == null || introduced == null || introduced <= gen) { "Not available in this generation." }
        val entries =
            data.entries(
                "flavor_text_entries",
            ).filter { it.optJSONObject("language")?.optString("name") == "en" }
        val exact =
            edition?.let { group ->
                entries.firstOrNull { it.optJSONObject("version_group")?.optString("name") == group }
            }
        val text =
            (exact ?: entries.lastOrNull())?.let { it.optString("flavor_text", it.optString("text")) }
                ?.replace(Regex("\\s+"), " ")?.take(360)
        val facts =
            listOfNotNull(
                introduced?.let { "Introduced" to "Gen $it" },
                data.optJSONObject("category")?.optString("name")?.let { "Category" to pretty(it) },
            )
        return CartlinkReference(
            title = pretty(hit.name),
            subtitle = kinds.getValue(kind) + " · " + (if (exact != null) edition else "Reference only"),
            body = if (exact != null) text.orEmpty() else "Edition unverified. " + text.orEmpty(),
            attributes = facts,
            protocolVersion = 2,
        )
    }

    fun locations(
        resources: CompanionResources,
        number: Int,
        version: String,
    ): List<String> {
        require(version.matches(safeName))
        val url = "https://pokeapi.co/api/v2/pokemon/$number/encounters"
        val response = resources.fetch(Uri.parse(url))
        check(response.statusCode == 200)
        val array = JSONArray(response.data.bufferedReader().use { it.readText() })
        return (0 until array.length()).mapNotNull { i ->
            val area = array.getJSONObject(i)
            if (area.entries("version_details").any { it.getJSONObject("version").getString("name") == version }) {
                pretty(area.getJSONObject("location_area").getString("name"))
            } else {
                null
            }
        }.distinct()
    }

    fun evolution(
        resources: CompanionResources,
        chain: String,
    ): List<String> {
        val result = mutableListOf<String>()

        fun visit(
            node: JSONObject,
            depth: Int,
        ) {
            if (depth > 6 || result.size >= 32)return
            val source = pretty(node.getJSONObject("species").getString("name"))
            node.entries("evolves_to").forEach { target ->
                val rule = target.entries("evolution_details").firstOrNull()
                val hint =
                    rule?.optJSONObject("item")?.optString("name")?.let(::pretty)
                        ?: rule?.optInt("min_level")?.takeIf { it > 0 }?.let { "Lv. $it" }
                        ?: rule?.optJSONObject("trigger")?.optString("name")?.let(::pretty)
                result.add(
                    source + " → " + pretty(target.getJSONObject("species").getString("name")) +
                        (hint?.let { " · $it" }.orEmpty()),
                )
                visit(target, depth + 1)
            }
        }
        visit(json(resources, "evolution-chain", chain).getJSONObject("chain"), 0)
        return result
    }

    internal fun learnset(
        data: JSONObject,
        edition: String?,
    ): List<String> {
        if (edition == null) return emptyList()
        return data.entries("moves").flatMap { row ->
            row.entries("version_group_details").filter {
                it.getJSONObject("version_group").getString("name") == edition
            }.map { method ->
                val level = method.optInt("level_learned_at")
                val how =
                    if (level > 0) {
                        "Lv. $level"
                    } else {
                        pretty(
                            method.getJSONObject("move_learn_method").getString("name"),
                        )
                    }
                pretty(row.getJSONObject("move").getString("name")) + " · " + how
            }
        }.distinct()
    }

    fun record(
        resources: CompanionResources,
        hit: Hit,
        gen: Int?,
        edition: String? = null,
    ): Record {
        val data = json(resources, "pokemon", hit.name)
        val species = json(resources, "pokemon-species", data.getJSONObject("species").getString("name"))
        val introduced = generation(species)
        check(gen == null || introduced == null || introduced <= gen) { "Not available in this generation." }
        val types =
            historical(
                data,
                "past_types",
                gen,
            ).entries("types").map { it.getJSONObject("type").getString("name") }
        check(types.isNotEmpty())
        val stats =
            data.entries("stats").map {
                pretty(it.getJSONObject("stat").getString("name")) to it.getInt("base_stat").toString()
            }
        return Record(
            pretty(hit.name),
            species.getInt("id"),
            types,
            factors(
                types.map {
                    json(resources, "type", it)
                },
                gen,
            ),
            stats,
            gen,
            artwork = data.optInt("id", species.getInt("id")),
            abilities =
                if (gen != null && gen < 3) {
                    emptyList()
                } else {
                    historical(data, "past_abilities", gen).entries("abilities").mapNotNull {
                        val ability = it.optJSONObject("ability") ?: return@mapNotNull null
                        if (it.optBoolean("is_hidden") && gen != null && gen < 5) return@mapNotNull null
                        pretty(ability.getString("name")) + if (it.optBoolean("is_hidden")) " · Hidden" else ""
                    }
                },
            learnset = learnset(data, edition),
            evolutionId =
                species.optJSONObject("evolution_chain")?.optString("url")?.trimEnd('/')?.substringAfterLast('/')
                    ?.takeIf { it.toIntOrNull() != null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CartlinkPokemonBrowser(
    workspace: String,
    generation: Int?,
    modifier: Modifier = Modifier,
    save: (CartlinkReference) -> Boolean,
    edition: String? = null,
    version: String? = null,
    advanced: (String?) -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val preferences = remember(workspace) { context.getSharedPreferences("cartlink-pokemon-$workspace", 0) }
    val resources = remember { CompanionResources() }
    val dex = remember { CartlinkDex(context.applicationContext) }
    val saved = remember(workspace) { PokemonSaved(context, workspace) }
    var library by remember(workspace) { mutableStateOf(false) }
    var local by remember { mutableStateOf(false) }
    var query by remember(workspace) { mutableStateOf(preferences.getString("query", "").orEmpty()) }
    var hits by remember { mutableStateOf<List<CartlinkPokemonLookup.Hit>>(emptyList()) }
    var kind by remember(preferences) {
        mutableStateOf(
            preferences.getString("kind", "pokemon")?.takeIf { it in CartlinkPokemonLookup.kinds } ?: "pokemon",
        )
    }
    var selected by remember(preferences) {
        mutableStateOf(preferences.getString("selected", null)?.let { CartlinkPokemonLookup.Hit(it, "") })
    }
    var detail by remember { mutableStateOf<CartlinkReference?>(null) }
    var section by remember(selected) { mutableStateOf("") }
    var extras by remember(selected, section) { mutableStateOf<List<String>?>(null) }
    var filter by remember(selected, section) { mutableStateOf("") }
    var record by remember { mutableStateOf<CartlinkPokemonLookup.Record?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var weaknesses by remember(preferences) { mutableStateOf(preferences.getBoolean("weak", true)) }
    var resists by remember(preferences) { mutableStateOf(preferences.getBoolean("resists", false)) }
    var immune by remember(preferences) { mutableStateOf(preferences.getBoolean("immune", false)) }
    var stats by remember(preferences) { mutableStateOf(preferences.getBoolean("stats", false)) }
    LaunchedEffect(resists, immune, weaknesses, stats) {
        preferences.edit().putBoolean("resists", resists).putBoolean("immune", immune)
            .putBoolean("stats", stats).putBoolean("weak", weaknesses).apply()
    }

    LaunchedEffect(kind, query, selected) {
        preferences.edit().putString(
            "kind",
            kind,
        ).putString("selected", selected?.name).putString("query", query).apply()
    }
    LaunchedEffect(record, section, version, retry) {
        val target = record ?: return@LaunchedEffect
        if (section.isEmpty())return@LaunchedEffect
        extras = null
        try {
            extras =
                withContext(Dispatchers.IO) {
                    when (section) {
                        "Evolution" -> CartlinkPokemonLookup.evolution(resources, requireNotNull(target.evolutionId))
                        "Locations" ->
                            CartlinkPokemonLookup.locations(resources, target.artwork, requireNotNull(version))
                        "Learnset" -> target.learnset
                        else -> target.abilities
                    }
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = "Section unavailable. Retry."
        }
    }
    LaunchedEffect(query, kind, selected, generation, edition, retry) {
        local = false
        detail = null
        failure = null
        record = null
        hits = emptyList()
        if (query.isBlank() && selected == null) {
            busy = false
            return@LaunchedEffect
        }
        busy = true
        try {
            val hit = selected
            if (hit == null) {
                delay(120)
                hits = withContext(Dispatchers.IO) { dex.search(kind, query, generation) }
            } else {
                if (kind == "pokemon") {
                    record = withContext(Dispatchers.IO) { dex.record(hit.name, generation) }
                } else {
                    detail = withContext(Dispatchers.IO) { dex.detail(kind, hit.name, generation) }
                }
                busy = false
                local = true
                if (kind == "pokemon") {
                    val updated =
                        withContext(Dispatchers.IO) {
                            CartlinkPokemonLookup.record(resources, hit, generation, edition)
                        }
                    record = updated
                } else {
                    detail =
                        withContext(Dispatchers.IO) {
                            CartlinkPokemonLookup.details(resources, kind, hit, generation, edition)
                        }
                }
                local = false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (record == null && detail == null) {
                failure =
                    error.message?.takeIf { it == "Not available in this generation." }
                        ?: "Reference unavailable. Retry."
            }
        } finally {
            busy = false
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (selected == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CartlinkPokemonLookup.kinds.forEach { (id, label) ->
                    FilterChip(selected = kind == id, onClick = {
                        if (kind != id) {
                            kind = id
                            query = ""
                            selected = null
                            section = ""
                        }
                    }, label = { Text(label) })
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = {
                    selected = null
                    record = null
                    library = false
                    query = it.take(100)
                    preferences.edit().putString("query", query).apply()
                },
                label = { Text("Search " + CartlinkPokemonLookup.kinds.getValue(kind)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(generation?.let { "Generation $it · Standard data" } ?: "Unknown generation · current standard data")
        if (edition == null) Text("Edition and ROM hack changes unverified. Game-specific data unavailable.")
        if (local) Text("PokeAPI snapshot · current stats and abilities. Online details not loaded.")
        if (selected == null || library) {
            TextButton(onClick = {
                library = !library
            }) { Text(if (library) "Close saved" else "Saved references") }
        }
        if (library) SavedPokemonList(saved, null) { save(it) }
        if (busy) Text("Loading reference…")
        failure?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { retry++ }) { Text("Retry") }
        }
        if (selected == null && !busy && failure == null) {
            if (query.isNotBlank() && hits.isEmpty()) Text("No matching records")
            hits.forEach { hit ->
                OutlinedButton(
                    onClick = {
                        focus.clearFocus()
                        selected = hit
                        record = null
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(hit.name.replace('-', ' ')) }
            }
        }
        detail?.let { item ->
            TextButton(onClick = { selected = null }) { Text("Back to search results") }
            Text(item.title, style = MaterialTheme.typography.titleLarge)
            Text(item.subtitle.orEmpty())
            PokemonReference(item)
            TextButton(onClick = {
                saved.save(item)
                library = true
            }) { Text("Save reference") }
            Button(onClick = { if (!save(item)) failure = "Could not save pin. Retry." }) { Text("Pin " + item.title) }
        }
        record?.let { value ->
            TextButton(onClick = { selected = null }) { Text("Back to search results") }
            Text(value.title, style = MaterialTheme.typography.titleLarge)
            PokemonReference(value.reference(false, false, false).copy(body = ""))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val tabs =
                    listOfNotNull(
                        "Matchups",
                        "Abilities".takeIf { value.abilities.isNotEmpty() },
                        "Learnset".takeIf { edition != null },
                        "Evolution".takeIf { value.evolutionId != null },
                        "Locations".takeIf { version != null },
                    )
                tabs.forEach { tab ->
                    val key = if (tab == "Matchups") "" else tab
                    FilterChip(selected = section == key, onClick = { section = key }, label = { Text(tab) })
                }
            }
            if (section.isNotEmpty()) {
                val rows = extras
                val contextLabel =
                    when (section) {
                        "Learnset" -> edition.orEmpty()
                        "Locations" -> version.orEmpty()
                        "Evolution" -> "Current chain · conditions vary by edition"
                        else -> "Standard data · forms and hacks may vary"
                    }
                Text(contextLabel)
                if (rows == null && failure == null) Text("Loading…")
                if (rows != null) {
                    if (rows.size > 6) {
                        OutlinedTextField(
                            filter,
                            { filter = it.take(60) },
                            label = { Text("Filter $section") },
                        )
                    }
                    val matching = rows.filter { it.contains(filter, true) }
                    if (matching.isEmpty())Text("No matching records for this edition.")
                    matching.chunked(6).forEachIndexed { page, items ->
                        items.forEach { Text(it) }
                        Button(onClick = {
                            val ref =
                                value.reference(false, false, false).copy(
                                    title = value.title + " · " + section,
                                    body = contextLabel,
                                    items = items,
                                )
                            if (!save(ref))failure = "Could not save pin. Retry."
                        }) { Text(if (matching.size > 6) "Pin group ${page + 1}" else "Pin $section") }
                    }
                }
            } else {
                Text("Select information to pin", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = weaknesses, onCheckedChange = { weaknesses = it })
                    Text("Weaknesses")
                }
                if (weaknesses) {
                    Text(CartlinkPokemonLookup.groups(value.factors.filterValues { it > 1.0 }).ifEmpty { "None" })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = resists, onCheckedChange = { resists = it })
                    Text("Resistances")
                }
                if (resists) Text(value.reference(false, false, false, true, false).attributes.single().second)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = immune, onCheckedChange = { immune = it })
                    Text("Immunities")
                }
                if (immune) Text(value.reference(false, false, false, false, true).attributes.single().second)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = stats, onCheckedChange = { stats = it })
                    Text("Base statistics (current)")
                }
                if (stats) value.stats.forEach { (name, amount) -> Text("$name · $amount") }
                TextButton(enabled = weaknesses || resists || immune || stats, onClick = {
                    saved.save(value.reference(weaknesses, false, stats, resists, immune))
                    library = true
                }) { Text("Save selected information") }
                Button(
                    enabled = weaknesses || resists || immune || stats,
                    onClick = {
                        if (!save(
                                value.reference(weaknesses, false, stats, resists, immune),
                            )
                        ) {
                            failure = "Could not save pin. Retry."
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Pin selected information & return to game") }
            }
        }
        Text(
            "Damage estimates use standard rules, assumed stats and selected levels. " +
                "Check your edition and moves. ROM hack changes may differ.",
        )
        if (generation == null) {
            Text(
                "Unknown edition. Choose a generation in Settings before estimating. Default is Gen 9.",
            )
        }
        TextButton(onClick = {
            advanced(
                selected?.takeIf {
                    kind == "pokemon"
                }?.name,
            )
        }) { Text("Advanced PokéDeck · damage estimates, moves and party") }
    }
}
