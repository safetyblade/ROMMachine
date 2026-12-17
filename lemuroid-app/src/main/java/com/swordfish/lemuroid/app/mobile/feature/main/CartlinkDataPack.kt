package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.util.AtomicFile
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import org.json.JSONObject
import java.io.File
import java.io.InputStream

internal data class CartlinkPackRecord(
    val id: String,
    val category: String,
    val title: String,
    val body: String,
    val attributes: List<Pair<String, String>>,
    val interactiveCard: String? = null,
)

internal data class CartlinkDataPack(
    val id: String,
    val name: String,
    val version: String,
    val games: List<String>,
    val license: String,
    val records: List<CartlinkPackRecord>,
) {
    fun spec() =
        CartlinkCompanionSpec(
            id = id,
            displayName = name,
            summary = "Installed data pack · $version",
            iconRes = R.drawable.cartdeck_brand_cartlink,
            trustedOrigin = "",
            allowedSubresourceHosts = emptyMap(),
            capabilities =
                setOf(
                    CartlinkCapability.INTERACTIVE_PANEL,
                    CartlinkCapability.FULL_SCREEN_WORKSPACE,
                    CartlinkCapability.PINNED_REFERENCE,
                    CartlinkCapability.DOCKED_REFERENCE,
                ),
            supportedModes = CartlinkPresentationMode.entries.toSet(),
            protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
            juniorAllowed = false,
            requiresConfiguration = false,
            compatibilityMatcher = { game ->
                val matched =
                    games.any {
                        it.equals(game.displayName(), ignoreCase = true) || it.equals(game.title, ignoreCase = true)
                    }
                CartlinkRecommendation(
                    if (matched) CartlinkMatchKind.RECOMMENDED else CartlinkMatchKind.AVAILABLE,
                    if (matched) "Game matched" else "Available for manual assignment",
                )
            },
        )
}

internal object CartlinkPackStore {
    const val MAX_BYTES = 2 * 1024 * 1024
    private val pluginId = Regex("pack-[a-z0-9][a-z0-9-]{1,47}")
    private val recordId = Regex("[-a-z0-9]{1,100}")

    fun readBounded(stream: InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = stream.read(buffer)
            if (size < 0) break
            require(output.size() + size <= MAX_BYTES) { "Pack exceeds 2 MiB" }
            output.write(buffer, 0, size)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    fun parse(raw: String): CartlinkDataPack {
        require(raw.toByteArray().size <= MAX_BYTES)
        val obj = JSONObject(raw)
        require(obj.getInt("schemaVersion") == 1 && obj.getString("type") == "data")

        fun clean(
            value: String,
            max: Int,
        ): String {
            require(
                value.isNotBlank() && value.length <= max &&
                    value.none {
                        it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
                    },
            ) { "Invalid text field" }
            return value
        }
        val id = obj.getString("id")
        require(pluginId.matches(id)) { "Data pack IDs must start with pack-" }
        val games = obj.getJSONArray("games")
        require(games.length() in 1..100)
        val records = obj.getJSONArray("records")
        require(records.length() in 1..5000)
        val parsed =
            (0 until records.length()).map { i ->
                val row = records.getJSONObject(i)
                val rid = row.getString("id")
                require(recordId.matches(rid))
                val attrs = row.optJSONArray("attributes")
                require((attrs?.length() ?: 0) <= 8)
                CartlinkPackRecord(
                    rid,
                    clean(row.getString("category"), 32),
                    clean(row.getString("title"), 80),
                    clean(row.getString("body"), 400),
                    (0 until (attrs?.length() ?: 0)).map { n ->
                        val a = requireNotNull(attrs).getJSONObject(n)
                        clean(a.getString("k"), 36) to clean(a.getString("v"), 96)
                    },
                    if (row.has("interactive")) {
                        row.getJSONObject("interactive").toString().also {
                            require(CartlinkCardContract.parse(it) != null)
                            require(it.toByteArray().size <= 3000)
                        }
                    } else {
                        null
                    },
                )
            }
        require(parsed.map { it.id }.distinct().size == parsed.size) { "Duplicate record IDs" }
        return CartlinkDataPack(
            id,
            clean(obj.getString("name"), 64),
            clean(obj.getString("version"), 32),
            (0 until games.length()).map { clean(games.getString(it), 100) },
            clean(obj.getString("license"), 160),
            parsed,
        )
    }

    private fun directory(context: Context) = File(context.filesDir, "cartdeck/cartlink-packs")

    fun allowed(context: Context): Boolean = ProfileRuntimeResolver.activeIdentity(context).kind != ProfileKind.JUNIOR

    fun list(context: Context): List<CartlinkDataPack> {
        if (!allowed(context)) return emptyList()
        return directory(context).listFiles().orEmpty().filter { it.name.endsWith(".json") && it.length() <= MAX_BYTES }
            .take(32).mapNotNull { file ->
                runCatching { file.inputStream().use { parse(readBounded(it)) } }.getOrNull()
            }.sortedBy { it.name }
    }

    fun isInstalled(
        context: Context,
        id: String,
    ): Boolean = allowed(context) && pluginId.matches(id) && File(directory(context), "$id.json").isFile

    fun find(
        context: Context,
        id: String?,
    ): CartlinkDataPack? {
        if (!allowed(context) || id == null || !pluginId.matches(id)) return null
        val file = File(directory(context), "$id.json")
        return runCatching { file.inputStream().use { parse(readBounded(it)) } }.getOrNull()
    }

    fun install(
        context: Context,
        raw: String,
    ): CartlinkDataPack {
        require(allowed(context))
        val pack = parse(raw)
        val dir = directory(context).apply { mkdirs() }
        val file = File(dir, "${pack.id}.json")
        require(!file.exists()) { "Remove the installed pack before replacing it." }
        require(list(context).size < 32) { "Maximum 32 installed packs" }
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(raw.toByteArray())
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        return pack
    }

    fun remove(
        context: Context,
        id: String,
    ) {
        require(allowed(context) && pluginId.matches(id))
        AtomicFile(File(directory(context), "$id.json")).delete()
    }
}

@Composable
internal fun CartlinkPackPanel(
    pack: CartlinkDataPack,
    gameKey: String,
    pin: (CartlinkReference) -> Unit,
) {
    val context = LocalContext.current
    val prefs =
        remember(gameKey, pack.id) {
            context.getSharedPreferences("cartlink-pack-$gameKey-${pack.id}", 0)
        }
    var query by remember(prefs) { mutableStateOf(prefs.getString("query", "").orEmpty()) }
    var category by remember(prefs) { mutableStateOf(prefs.getString("category", "").orEmpty()) }
    var selected by remember(prefs) { mutableStateOf(prefs.getString("selected", "").orEmpty()) }
    var limit by remember(query, category) { mutableStateOf(30) }
    val categories = remember(pack) { pack.records.map { it.category }.distinct().sorted() }
    val matches =
        remember(pack, query, category) {
            pack.records.filter {
                (category.isBlank() || it.category == category) &&
                    (it.title.contains(query, true) || it.id.contains(query, true) || it.body.contains(query, true))
            }
        }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("${pack.name} · ${pack.version}", style = MaterialTheme.typography.titleMedium)
        Text("Offline data pack · ${pack.license}", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(value = query, onValueChange = {
            query = it.take(100)
            prefs.edit().putString("query", query).apply()
        }, label = { Text("Search companion") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("") + categories).forEach { value ->
                FilterChip(selected = category == value, onClick = {
                    category = value
                    prefs.edit().putString("category", value).apply()
                }, label = { Text(value.ifBlank { "All" }) })
            }
        }
        pack.records.firstOrNull { it.id == selected }?.let { record ->
            Text(record.title, style = MaterialTheme.typography.titleLarge)
            Text(record.body)
            record.attributes.forEach { (k, v) -> Text("$k: $v") }
            OutlinedButton(onClick = {
                if (activeProfileMayUseCompanion(context) && CartlinkPackStore.find(context, pack.id) != null) {
                    pin(
                        CartlinkReference(
                            companionId = pack.id,
                            title = record.title,
                            subtitle = record.category,
                            body = record.body,
                            attributes = record.attributes,
                            protocolVersion = 2,
                            interactiveCard = record.interactiveCard,
                        ),
                    )
                }
            }) { Text("Pin reference") }
        }
        Text("${matches.size} matching records", style = MaterialTheme.typography.bodySmall)
        matches.take(limit).forEach { record ->
            OutlinedButton(onClick = {
                selected = record.id
                prefs.edit().putString("selected", selected).apply()
            }, modifier = Modifier.fillMaxWidth()) { Text(record.title) }
        }
        if (matches.size > limit) OutlinedButton(onClick = { limit += 30 }) { Text("More results") }
    }
}
