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
    val gameId: String? = null,
    val editionId: String? = null,
)

internal data class CartlinkDataPack(
    val id: String,
    val name: String,
    val version: String,
    val games: List<String>,
    val license: String,
    val records: List<CartlinkPackRecord>,
    val instruments: Set<String> = emptySet(),
    val approved: Set<String> = emptySet(),
    val provider: String = id,
    val description: String = "",
    val revision: String = "",
    val exported: String = "",
) {
    fun reference(r: CartlinkPackRecord): CartlinkReference? {
        val card = r.interactiveCard?.let { CartlinkCardContract.parse(it) }
        if (card is CartlinkCard.Panel && !approved.containsAll(card.types))return null
        return CartlinkReference(
            companionId = id, title = r.title, subtitle = r.category, body = r.body,
            attributes = r.attributes, protocolVersion = 2, interactiveCard = r.interactiveCard, packRecordId = r.id,
            toolOrigin = provider,
        )
    }

    fun spec() =
        CartlinkCompanionSpec(
            id = id,
            displayName = name,
            publicTools = approved.intersect(instruments),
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
        require(obj.get("schemaVersion") == 1 && obj.get("type") == "data")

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
        val fields =
            setOf(
                "schemaVersion", "type", "id", "name", "version", "games", "license", "records",
                "instruments", "description", "release",
            )
        require(obj.keys().asSequence().all { it in fields })
        val instruments = PublicTools.declarations(obj)
        val cardIds = mutableSetOf<String>()
        val used = mutableSetOf<String>()
        val release = if (obj.has("release"))obj.getJSONObject("release") else null
        if (release != null) {
            require(
                release.keys().asSequence().toSet() ==
                    setOf("provider", "sourceRevision", "exportedAt", "minimumContract"),
            )
            require(release.get("minimumContract") == "CL-OPEN-01")
            require(Regex("[a-z0-9][a-z0-9-]{0,63}").matches(release.get("provider") as String))
            PublicTools.plain(release.get("sourceRevision"), 80)
            java.time.Instant.parse(PublicTools.plain(release.get("exportedAt"), 40))
        }
        val id = obj.get("id") as String
        require(pluginId.matches(id)) { "Data pack IDs must start with pack-" }
        val games = obj.getJSONArray("games")
        require(games.length() in 1..100)
        val records = obj.getJSONArray("records")
        require(records.length() in 1..5000)
        val parsed =
            (0 until records.length()).map { i ->
                val row = records.getJSONObject(i)
                val allowed =
                    setOf("id", "category", "title", "body", "attributes", "interactive", "gameId", "editionId")
                require(row.keys().asSequence().all { it in allowed })
                val rid = row.get("id") as String
                require(recordId.matches(rid))
                val attrs = if (row.has("attributes")) row.getJSONArray("attributes") else null
                require((attrs?.length() ?: 0) <= 8)
                CartlinkPackRecord(
                    rid,
                    clean(row.get("category") as String, 32),
                    clean(row.get("title") as String, 80),
                    clean(row.get("body") as String, 400),
                    (0 until (attrs?.length() ?: 0)).map { n ->
                        val a = requireNotNull(attrs).getJSONObject(n)
                        require(a.keys().asSequence().toSet() == setOf("k", "v"))
                        clean(a.get("k") as String, 36) to clean(a.get("v") as String, 96)
                    },
                    if (row.has("interactive")) {
                        row.getJSONObject("interactive").toString().also {
                            val card = requireNotNull(CartlinkCardContract.parse(it))
                            require(cardIds.add(card.id))
                            require(
                                card !is CartlinkCard.Playlist && (card !is CartlinkCard.Combo || card.trainer == null),
                            )
                            if (card is CartlinkCard.Panel)used.addAll(card.types)
                            require(it.toByteArray().size <= 3000)
                        }
                    } else {
                        null
                    },
                    if (row.has("gameId"))PublicTools.plain(row.get("gameId"), 100) else null,
                    if (row.has("editionId"))PublicTools.plain(row.get("editionId"), 100) else null,
                )
            }
        require(used == instruments) { "Check instrument declarations" }
        require(parsed.map { it.id }.distinct().size == parsed.size) { "Duplicate record IDs" }
        return CartlinkDataPack(
            id,
            clean(obj.get("name") as String, 64),
            clean(obj.get("version") as String, 32),
            (0 until games.length()).map { clean(games.get(it) as String, 100) },
            clean(obj.get("license") as String, 160),
            parsed,
            instruments,
            provider = release?.getString("provider") ?: id,
            description = if (obj.has("description"))PublicTools.plain(obj.get("description"), 240) else "",
            revision = release?.getString("sourceRevision").orEmpty(),
            exported = release?.getString("exportedAt").orEmpty(),
        )
    }

    private fun directory(context: Context) = File(context.filesDir, "cartdeck/cartlink-packs")

    fun allowed(context: Context): Boolean = ProfileRuntimeResolver.activeIdentity(context).kind != ProfileKind.JUNIOR

    // Only reuse validation for byte-equivalent text. Never cache grants.
    private val validated = android.util.LruCache<String, CartlinkDataPack>(2)

    @Synchronized
    private fun read(
        context: Context,
        file: File,
    ): CartlinkDataPack {
        val raw = AtomicFile(file).openRead().use { readBounded(it) }
        val p = validated.get(raw) ?: parse(raw).also { validated.put(raw, it) }
        require(file.name == "${p.id}.json")
        return p.copy(approved = PublicTools.approved(context, p.id, p.instruments))
    }

    @Synchronized
    fun export(
        context: Context,
        id: String,
    ): String {
        require(allowed(context) && pluginId.matches(id))
        val raw = AtomicFile(File(directory(context), "$id.json")).openRead().use { readBounded(it) }
        require(parse(raw).id == id)
        return raw
    }

    fun previous(
        context: Context,
        id: String,
    ): String? {
        require(allowed(context) && pluginId.matches(id))
        return runCatching {
            AtomicFile(File(directory(context), "$id.previous")).openRead().use { readBounded(it) }
        }.getOrNull()
    }

    fun list(context: Context): List<CartlinkDataPack> {
        if (!allowed(context)) return emptyList()
        return directory(context).listFiles().orEmpty().filter { it.name.endsWith(".json") && it.length() <= MAX_BYTES }
            .take(32).mapNotNull { file ->
                runCatching { read(context, file) }.getOrNull()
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
        return runCatching { read(context, file) }.getOrNull()
    }

    @Synchronized
    fun install(
        context: Context,
        raw: String,
        approved: Set<String> = emptySet(),
        replaceVersion: String? = null,
    ): CartlinkDataPack {
        require(allowed(context))
        val pack = parse(raw)
        require(pack.instruments.containsAll(approved))
        val dir = directory(context).apply { mkdirs() }
        val file = File(dir, "${pack.id}.json")
        val old = find(context, pack.id)
        if (old == null) {
            require(!file.exists() && replaceVersion == null)
            require(list(context).size < 32) { "Maximum 32 installed packs" }
        } else {
            require(old.version == replaceVersion && old.version != pack.version) { "Duplicate or stale version" }
            require(old.provider == pack.provider && old.revision.isNotEmpty() && pack.revision.isNotEmpty()) {
                "Provider conflict or legacy identity. Use a different pack ID."
            }
            val rows = old.records.associateBy { it.id }
            pack.records.forEach { r ->
                rows[r.id]?.let { prior ->
                    require(
                        prior.gameId == r.gameId && prior.editionId == r.editionId,
                    ) { "Conflicting edition identity" }
                }
            }
            write(File(dir, "${pack.id}.previous"), AtomicFile(file).openRead().use { readBounded(it) })
        }
        PublicTools.grant(context, pack.id, emptySet(), emptySet())
        try {
            write(file, raw)
        } catch (e: Exception) {
            if (old != null)PublicTools.grant(context, old.id, old.instruments, old.approved)
            throw e
        }
        PublicTools.grant(context, pack.id, pack.instruments, approved)
        return pack.copy(approved = approved)
    }

    private fun write(
        file: File,
        raw: String,
    ) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(raw.toByteArray())
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }

    @Synchronized
    fun remove(
        context: Context,
        id: String,
    ) {
        require(allowed(context) && pluginId.matches(id))
        PublicTools.grant(context, id, emptySet(), emptySet())
        AtomicFile(File(directory(context), "$id.previous")).delete()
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
        if (pack.description.isNotEmpty())Text(pack.description)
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
            if (pack.reference(record) == null)Text("Approve the panel instruments in CARTLINK management.")
            record.attributes.forEach { (k, v) -> Text("$k: $v") }
            OutlinedButton(onClick = {
                if (activeProfileMayUseCompanion(context)) {
                    val current = CartlinkPackStore.find(context, pack.id)
                    current?.records?.find { it.id == record.id }?.let { current.reference(it)?.let(pin) }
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
