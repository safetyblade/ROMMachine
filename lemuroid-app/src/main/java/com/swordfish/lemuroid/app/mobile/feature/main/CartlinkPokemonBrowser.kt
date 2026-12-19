package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
    ) {
        fun reference(
            weaknesses: Boolean,
            matchups: Boolean,
            baseStats: Boolean,
        ): CartlinkReference {
            val rows = mutableListOf<Pair<String, String>>()
            if (weaknesses) {
                rows += "Weaknesses" to groups(factors.filterValues { it > 1.0 }).ifEmpty { "None" }
            }
            if (matchups) {
                rows += "Resists" to groups(factors.filterValues { it > 0.0 && it < 1.0 }).ifEmpty { "None" }
                rows += "Immune" to groups(factors.filterValues { it == 0.0 }).ifEmpty { "None" }
                if (!weaknesses) rows += "Weaknesses" to groups(factors.filterValues { it > 1.0 }).ifEmpty { "None" }
            }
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
                attributes = rows,
                protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
            )
        }
    }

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
        require(kind in setOf("pokemon", "pokemon-species", "type"))
        require(name == null || safeName.matches(name))
        val suffix = if (name == null) "?limit=20000" else "$name/"
        val response = resources.fetch(Uri.parse("https://pokeapi.co/api/v2/$kind/$suffix"))
        check(response.statusCode == 200) { "Reference service unavailable. Retry." }
        return JSONObject(response.data.bufferedReader().use { it.readText() })
    }

    fun search(
        resources: CompanionResources,
        query: String,
    ): List<Hit> = matches(json(resources, "pokemon"), query)

    fun record(
        resources: CompanionResources,
        hit: Hit,
        gen: Int?,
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
        )
    }
}

@Composable
internal fun CartlinkPokemonBrowser(
    workspace: String,
    generation: Int?,
    modifier: Modifier = Modifier,
    save: (CartlinkReference) -> Boolean,
    advanced: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val preferences = remember(workspace) { context.getSharedPreferences("cartlink-pokemon-$workspace", 0) }
    val resources = remember { CompanionResources() }
    var query by remember(workspace) { mutableStateOf(preferences.getString("query", "").orEmpty()) }
    var hits by remember { mutableStateOf<List<CartlinkPokemonLookup.Hit>>(emptyList()) }
    var selected by remember { mutableStateOf<CartlinkPokemonLookup.Hit?>(null) }
    var record by remember { mutableStateOf<CartlinkPokemonLookup.Record?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var weaknesses by remember { mutableStateOf(true) }
    var matchups by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }

    LaunchedEffect(query, selected, generation, retry) {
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
                delay(250)
                hits = withContext(Dispatchers.IO) { CartlinkPokemonLookup.search(resources, query) }
            } else {
                record = withContext(Dispatchers.IO) { CartlinkPokemonLookup.record(resources, hit, generation) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure =
                error.message?.takeIf { it == "Not available in this generation." }
                    ?: "Reference unavailable. Retry."
        } finally {
            busy = false
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Search Pokémon", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = query,
            onValueChange = {
                selected = null
                record = null
                query = it.take(100)
                preferences.edit().putString("query", query).apply()
            },
            placeholder = { Text("Name or Pokédex number") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(generation?.let { "Generation $it · Standard data" } ?: "Current official reference data")
        if (busy) Text("Loading reference…")
        failure?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { retry++ }) { Text("Retry") }
        }
        if (selected == null && !busy && failure == null) {
            if (query.isNotBlank() && hits.isEmpty()) Text("No matching Pokémon")
            hits.forEach { hit ->
                OutlinedButton(
                    onClick = {
                        focus.clearFocus()
                        selected = hit
                        record = null
                        weaknesses = true
                        matchups = false
                        stats = false
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(hit.name.replace('-', ' ')) }
            }
        }
        record?.let { value ->
            TextButton(onClick = { selected = null }) { Text("Back to search results") }
            Text(value.title, style = MaterialTheme.typography.titleLarge)
            Text(value.types.joinToString(" / "))
            Text("Select information to pin", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = weaknesses, onCheckedChange = { weaknesses = it })
                Text("Weaknesses")
            }
            if (weaknesses) {
                Text(CartlinkPokemonLookup.groups(value.factors.filterValues { it > 1.0 }).ifEmpty { "None" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = matchups, onCheckedChange = { matchups = it })
                Text("Full type matchups")
            }
            if (matchups) {
                Text(
                    CartlinkPokemonLookup.groups(value.factors.filterValues { it != 1.0 }).ifEmpty { "Neutral" },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = stats, onCheckedChange = { stats = it })
                Text("Base statistics (current)")
            }
            if (stats) value.stats.forEach { (name, amount) -> Text("$name · $amount") }
            Button(
                enabled = weaknesses || matchups || stats,
                onClick = {
                    if (!save(value.reference(weaknesses, matchups, stats))) failure = "Could not save pin. Retry."
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Pin selected information & return to game") }
        }
        TextButton(onClick = advanced) { Text("Advanced PokéDeck · damage estimates, moves and party") }
    }
}
