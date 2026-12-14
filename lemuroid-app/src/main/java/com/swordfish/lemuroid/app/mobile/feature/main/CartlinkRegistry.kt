package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal enum class CartlinkCapability {
    INTERACTIVE_PANEL,
    FULL_SCREEN_WORKSPACE,
    PINNED_REFERENCE,
    DOCKED_REFERENCE,
    GENERATION_RULESET,
    JUNIOR_EMBEDDED,
}

internal enum class CartlinkPresentationMode {
    PANEL,
    FULL_SCREEN,
    PINNED,
    DOCKED,
    CLOSED,
}

internal enum class CartlinkMatchKind {
    RECOMMENDED,
    AVAILABLE,
}

internal data class CartlinkRecommendation(
    val kind: CartlinkMatchKind,
    val reason: String,
    val suggestedGeneration: Int? = null,
)

/**
 * Companion-independent CARTLINK registry entry.
 * Future approved companions plug into this same contract without emulator-specific hooks.
 */
internal data class CartlinkCompanionSpec(
    val id: String,
    val displayName: String,
    val summary: String,
    val iconRes: Int,
    val trustedOrigin: String,
    val allowedSubresourceHosts: Map<String, List<String>>,
    val capabilities: Set<CartlinkCapability>,
    val supportedModes: Set<CartlinkPresentationMode>,
    val protocolVersion: Int,
    val juniorAllowed: Boolean,
    val requiresConfiguration: Boolean,
    val compatibilityMatcher: (Game) -> CartlinkRecommendation,
) {
    val originUri: Uri get() = Uri.parse(trustedOrigin)
}

internal object CartlinkRegistry {
    const val POKEDECK_ID = "pokedeck"
    const val PROTOCOL_VERSION_V1 = 1
    const val PROTOCOL_VERSION_V2 = 2
    const val MAX_V1_PAYLOAD_BYTES = 2048
    const val MAX_V2_PAYLOAD_BYTES = 4096

    private val pokemonTitleRegex = Regex("pok[eé]mon|pocket monsters", RegexOption.IGNORE_CASE)

    val pokedeck =
        CartlinkCompanionSpec(
            id = POKEDECK_ID,
            displayName = "PokeDeck",
            summary = "Type match-ups, movesets, evolution paths and regional Pokédex reference.",
            iconRes = R.drawable.cartdeck_brand_cartlink,
            trustedOrigin = "https://pokecartdex.vercel.app/",
            allowedSubresourceHosts =
                mapOf(
                    "pokecartdex.vercel.app" to listOf("/"),
                    "pokeapi.co" to listOf("/api/v2/"),
                    "raw.githubusercontent.com" to listOf("/PokeAPI/sprites/"),
                ),
            capabilities =
                setOf(
                    CartlinkCapability.INTERACTIVE_PANEL,
                    CartlinkCapability.FULL_SCREEN_WORKSPACE,
                    CartlinkCapability.PINNED_REFERENCE,
                    CartlinkCapability.DOCKED_REFERENCE,
                    CartlinkCapability.GENERATION_RULESET,
                    CartlinkCapability.JUNIOR_EMBEDDED,
                ),
            supportedModes =
                setOf(
                    CartlinkPresentationMode.PANEL,
                    CartlinkPresentationMode.FULL_SCREEN,
                    CartlinkPresentationMode.PINNED,
                    CartlinkPresentationMode.DOCKED,
                    CartlinkPresentationMode.CLOSED,
                ),
            protocolVersion = PROTOCOL_VERSION_V2,
            juniorAllowed = true,
            requiresConfiguration = false,
            compatibilityMatcher = { game ->
                val inferred = inferredGeneration(game)
                val titleMatch =
                    pokemonTitleRegex.containsMatchIn(game.displayName()) ||
                        pokemonTitleRegex.containsMatchIn(game.title) ||
                        pokemonTitleRegex.containsMatchIn(game.fileName)
                if (titleMatch || inferred != null) {
                    val detail = inferred?.let { "Recommended · Gen $it detected" } ?: "Recommended for this cartridge"
                    CartlinkRecommendation(CartlinkMatchKind.RECOMMENDED, detail, inferred)
                } else {
                    CartlinkRecommendation(
                        CartlinkMatchKind.AVAILABLE,
                        "Available for manual assignment to any cartridge",
                        null,
                    )
                }
            },
        )

    val companions: List<CartlinkCompanionSpec> = listOf(pokedeck)

    fun byId(id: String?): CartlinkCompanionSpec? = companions.firstOrNull { it.id == id }

    fun defaultCompanion(): CartlinkCompanionSpec = pokedeck

    fun recommendationsFor(game: Game): List<Pair<CartlinkCompanionSpec, CartlinkRecommendation>> =
        companions
            .map { spec -> spec to spec.compatibilityMatcher(game) }
            .sortedBy { if (it.second.kind == CartlinkMatchKind.RECOMMENDED) 0 else 1 }

    fun isTrustedOrigin(
        spec: CartlinkCompanionSpec,
        uri: Uri,
    ): Boolean = uri.scheme == "https" && uri.encodedAuthority == spec.originUri.host

    fun isPermittedResource(
        spec: CartlinkCompanionSpec,
        uri: Uri,
        method: String,
        isMainFrame: Boolean,
    ): Boolean {
        if (uri.scheme != "https" || method != "GET") return false
        val authority = uri.encodedAuthority ?: return false
        if (isMainFrame) {
            return authority == spec.originUri.host && (uri.path.isNullOrEmpty() || uri.path == "/")
        }
        val prefixes = spec.allowedSubresourceHosts[authority] ?: return false
        val path = uri.path.orEmpty()
        return prefixes.any { prefix -> prefix == "/" || path.startsWith(prefix) }
    }
}

/**
 * Companion-independent structured native reference card rendered during active gameplay
 * without keeping an interactive WebView running over emulation.
 */
internal data class CartlinkReference(
    val companionId: String = CartlinkRegistry.POKEDECK_ID,
    val title: String,
    val body: String,
    val subtitle: String? = null,
    val attributes: List<Pair<String, String>> = emptyList(),
    val items: List<String> = emptyList(),
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList(),
    val sequences: List<Pair<String, String>> = emptyList(),
    val tags: List<String> = emptyList(),
    val protocolVersion: Int = CartlinkRegistry.PROTOCOL_VERSION_V1,
) {
    constructor(title: String, body: String) : this(
        companionId = CartlinkRegistry.POKEDECK_ID,
        title = title,
        body = body,
    )

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("companionId", companionId)
        obj.put("title", title)
        obj.put("body", body)
        subtitle?.let { obj.put("subtitle", it) }
        obj.put("v", protocolVersion)
        if (attributes.isNotEmpty()) {
            val arr = JSONArray()
            attributes.forEach { (k, v) -> arr.put(JSONObject().put("k", k).put("v", v)) }
            obj.put("attributes", arr)
        }
        if (items.isNotEmpty()) obj.put("items", JSONArray(items))
        if (tableHeaders.isNotEmpty()) obj.put("tableHeaders", JSONArray(tableHeaders))
        if (tableRows.isNotEmpty()) {
            val rows = JSONArray()
            tableRows.forEach { row -> rows.put(JSONArray(row)) }
            obj.put("tableRows", rows)
        }
        if (sequences.isNotEmpty()) {
            val arr = JSONArray()
            sequences.forEach { (name, input) -> arr.put(JSONObject().put("name", name).put("input", input)) }
            obj.put("sequences", arr)
        }
        if (tags.isNotEmpty()) obj.put("tags", JSONArray(tags))
        return obj.toString()
    }

    companion object {
        fun fromJson(raw: String?): CartlinkReference? {
            if (raw.isNullOrBlank() || raw.toByteArray().size > CartlinkRegistry.MAX_V2_PAYLOAD_BYTES * 2) return null
            return runCatching {
                val obj = JSONObject(raw)
                val title = obj.getString("title")
                val body = obj.optString("body", "")
                val attrs = mutableListOf<Pair<String, String>>()
                obj.optJSONArray("attributes")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val pair = arr.getJSONObject(i)
                        attrs.add(pair.getString("k") to pair.getString("v"))
                    }
                }
                val items = mutableListOf<String>()
                obj.optJSONArray("items")?.let { arr ->
                    for (i in 0 until arr.length()) items.add(arr.getString(i))
                }
                val headers = mutableListOf<String>()
                obj.optJSONArray("tableHeaders")?.let { arr ->
                    for (i in 0 until arr.length()) headers.add(arr.getString(i))
                }
                val rows = mutableListOf<List<String>>()
                obj.optJSONArray("tableRows")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val rowArr = arr.getJSONArray(i)
                        val row = mutableListOf<String>()
                        for (j in 0 until rowArr.length()) row.add(rowArr.getString(j))
                        rows.add(row)
                    }
                }
                val seqs = mutableListOf<Pair<String, String>>()
                obj.optJSONArray("sequences")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val seq = arr.getJSONObject(i)
                        seqs.add(seq.getString("name") to seq.getString("input"))
                    }
                }
                val tags = mutableListOf<String>()
                obj.optJSONArray("tags")?.let { arr ->
                    for (i in 0 until arr.length()) tags.add(arr.getString(i))
                }
                CartlinkReference(
                    companionId = obj.optString("companionId", CartlinkRegistry.POKEDECK_ID),
                    title = title,
                    body = body,
                    subtitle = obj.optString("subtitle").takeIf { it.isNotBlank() },
                    attributes = attrs,
                    items = items,
                    tableHeaders = headers,
                    tableRows = rows,
                    sequences = seqs,
                    tags = tags,
                    protocolVersion = obj.optInt("v", CartlinkRegistry.PROTOCOL_VERSION_V1),
                )
            }.getOrNull()
        }
    }
}

/**
 * Bounded, versioned, companion-independent protocol validator (supports PokeDeck v1 and generic v2).
 */
internal object CartlinkProtocol {
    private val allowedTypes = setOf("pin", "reference")

    private fun isSafeText(
        text: String,
        maxLength: Int,
        allowBlank: Boolean = false,
    ): Boolean {
        if (!allowBlank && text.isBlank()) return false
        if (text.length > maxLength) return false
        return text.none { ch ->
            ch.isISOControl() && ch != '\n' ||
                ch in '\u202a'..'\u202e' ||
                ch in '\u2066'..'\u2069'
        }
    }

    fun parseMessage(
        raw: String,
        nonce: String,
        spec: CartlinkCompanionSpec,
        profileAllowed: Boolean = true,
    ): CartlinkReference? {
        if (!profileAllowed) return null
        if (CartlinkCapability.PINNED_REFERENCE !in spec.capabilities) return null
        val byteCount = raw.toByteArray().size
        if (raw.length > CartlinkRegistry.MAX_V2_PAYLOAD_BYTES || byteCount > CartlinkRegistry.MAX_V2_PAYLOAD_BYTES) {
            return null
        }
        return runCatching {
            val obj = JSONObject(raw)
            val version = obj.optInt("v", -1)
            val type = obj.optString("type", "")
            val msgNonce = obj.optString("nonce", "")
            require(type in allowedTypes && msgNonce == nonce && nonce.isNotBlank())
            when (version) {
                CartlinkRegistry.PROTOCOL_VERSION_V1 -> {
                    require(byteCount <= CartlinkRegistry.MAX_V1_PAYLOAD_BYTES)
                    require(obj.length() == 5 && type == "pin")
                    val title = obj.get("title") as String
                    val body = obj.get("body") as String
                    require(isSafeText(title, 64) && isSafeText(body, 320))
                    // Adapt v1 PokeDeck text pins cleanly into structured native reference cards.
                    adaptV1ToStructured(spec.id, title, body)
                }

                CartlinkRegistry.PROTOCOL_VERSION_V2 -> {
                    require(type == "reference")
                    val companionId = obj.optString("companionId", spec.id)
                    require(companionId == spec.id)
                    val title = obj.get("title") as String
                    require(isSafeText(title, 80))
                    val subtitle =
                        if (obj.has("subtitle") && !obj.isNull("subtitle")) {
                            (obj.get("subtitle") as String).also { require(isSafeText(it, 80)) }
                        } else {
                            null
                        }
                    val body =
                        if (obj.has("body") && !obj.isNull("body")) {
                            (obj.get("body") as String).also { require(isSafeText(it, 400, allowBlank = true)) }
                        } else {
                            ""
                        }
                    val attrs = mutableListOf<Pair<String, String>>()
                    obj.optJSONArray("attributes")?.let { arr ->
                        require(arr.length() <= 8)
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val k = item.get("k") as String
                            val v = item.get("v") as String
                            require(isSafeText(k, 36) && isSafeText(v, 72))
                            attrs.add(k to v)
                        }
                    }
                    val items = mutableListOf<String>()
                    obj.optJSONArray("items")?.let { arr ->
                        require(arr.length() <= 8)
                        for (i in 0 until arr.length()) {
                            val line = arr.get(i) as String
                            require(isSafeText(line, 96))
                            items.add(line)
                        }
                    }
                    val tableHeaders = mutableListOf<String>()
                    val tableRows = mutableListOf<List<String>>()
                    obj.optJSONObject("table")?.let { tbl ->
                        tbl.optJSONArray("headers")?.let { hArr ->
                            require(hArr.length() in 1..4)
                            for (i in 0 until hArr.length()) {
                                val h = hArr.get(i) as String
                                require(isSafeText(h, 24))
                                tableHeaders.add(h)
                            }
                        }
                        tbl.optJSONArray("rows")?.let { rArr ->
                            require(rArr.length() <= 6)
                            for (i in 0 until rArr.length()) {
                                val rowArr = rArr.getJSONArray(i)
                                require(rowArr.length() in 1..4)
                                val row = mutableListOf<String>()
                                for (j in 0 until rowArr.length()) {
                                    val cell = rowArr.get(j) as String
                                    require(isSafeText(cell, 32))
                                    row.add(cell)
                                }
                                tableRows.add(row)
                            }
                        }
                    }
                    val sequences = mutableListOf<Pair<String, String>>()
                    obj.optJSONArray("sequences")?.let { arr ->
                        require(arr.length() <= 6)
                        for (i in 0 until arr.length()) {
                            val seq = arr.getJSONObject(i)
                            val name = seq.get("name") as String
                            val input = seq.get("input") as String
                            require(isSafeText(name, 40) && isSafeText(input, 64))
                            sequences.add(name to input)
                        }
                    }
                    val tags = mutableListOf<String>()
                    obj.optJSONArray("tags")?.let { arr ->
                        require(arr.length() <= 6)
                        for (i in 0 until arr.length()) {
                            val tag = arr.get(i) as String
                            require(isSafeText(tag, 28))
                            tags.add(tag)
                        }
                    }
                    require(
                        body.isNotBlank() || attrs.isNotEmpty() || items.isNotEmpty() ||
                            tableRows.isNotEmpty() || sequences.isNotEmpty() || tags.isNotEmpty(),
                    )
                    CartlinkReference(
                        companionId = spec.id,
                        title = title,
                        body = body,
                        subtitle = subtitle,
                        attributes = attrs,
                        items = items,
                        tableHeaders = tableHeaders,
                        tableRows = tableRows,
                        sequences = sequences,
                        tags = tags,
                        protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
                    )
                }

                else -> error("Unsupported CARTLINK protocol version: $version")
            }
        }.getOrNull()
    }

    private fun adaptV1ToStructured(
        companionId: String,
        title: String,
        body: String,
    ): CartlinkReference {
        val attrs = mutableListOf<Pair<String, String>>()
        val remainingLines = mutableListOf<String>()
        body.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val colon = line.indexOf(':')
            if (colon in 2..24 && attrs.size < 6) {
                val key = line.substring(0, colon).trim()
                val value = line.substring(colon + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !key.contains('.')) {
                    attrs.add(key to value)
                } else {
                    remainingLines.add(line)
                }
            } else {
                remainingLines.add(line)
            }
        }
        return CartlinkReference(
            companionId = companionId,
            title = title,
            body = if (attrs.isEmpty()) body else remainingLines.joinToString("\n"),
            attributes = attrs,
            protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V1,
        )
    }
}

/** Per-player + per-cartridge CARTLINK association and companion settings with automatic legacy migration. */
internal data class CartlinkCartridgePrefs(
    val assignedCompanionId: String? = null,
    val shortcutVisible: Boolean = true,
    val companionSettings: Map<String, Map<String, String>> = emptyMap(),
) {
    fun setting(
        companionId: String,
        key: String,
    ): String? = companionSettings[companionId]?.get(key)

    fun withSetting(
        companionId: String,
        key: String,
        value: String?,
    ): CartlinkCartridgePrefs {
        val current = companionSettings[companionId].orEmpty().toMutableMap()
        if (value == null) current.remove(key) else current[key] = value
        val next = companionSettings.toMutableMap()
        if (current.isEmpty()) next.remove(companionId) else next[companionId] = current
        return copy(companionSettings = next)
    }
}

internal object CartlinkPreferencesStore {
    private fun prefsFile(
        context: Context,
        game: Game,
    ): File {
        val profileId = ProfileRuntimeResolver.activeIdentity(context).profileId
        val key = UUID.nameUUIDFromBytes(("$profileId:${game.cartridgeId}").toByteArray())
        return File(context.filesDir, "cartdeck/cartlink_prefs/$key.json")
    }

    fun load(
        context: Context,
        game: Game,
    ): CartlinkCartridgePrefs {
        val file = prefsFile(context, game)
        if (file.isFile) {
            val parsed =
                runCatching {
                    val obj = JSONObject(file.readText())
                    val assigned = obj.optString("assignedCompanionId").takeIf { it.isNotBlank() }
                    val shortcutVisible = obj.optBoolean("shortcutVisible", true)
                    val map = mutableMapOf<String, Map<String, String>>()
                    obj.optJSONObject("companionSettings")?.let { cs ->
                        val keys = cs.keys()
                        while (keys.hasNext()) {
                            val cid = keys.next()
                            val inner = cs.optJSONObject(cid) ?: continue
                            val innerMap = mutableMapOf<String, String>()
                            val ik = inner.keys()
                            while (ik.hasNext()) {
                                val k = ik.next()
                                innerMap[k] = inner.optString(k)
                            }
                            map[cid] = innerMap
                        }
                    }
                    CartlinkCartridgePrefs(
                        assignedCompanionId = assigned,
                        shortcutVisible = shortcutVisible,
                        companionSettings = map,
                    )
                }.getOrNull()
            if (parsed != null) return parsed
        }
        // Migrate legacy generation file and quick-toggle preference seamlessly without losing data.
        val legacyGen = legacyGeneration(context, game)
        val legacyPrefs = context.getSharedPreferences("cartlink", 0)
        val legacyKey = settings(context, game).name
        val shortcutVisible =
            if (legacyPrefs.contains(legacyKey)) {
                legacyPrefs.getBoolean(legacyKey, true)
            } else {
                true
            }
        var migrated =
            CartlinkCartridgePrefs(
                assignedCompanionId = if (legacyGen != null) CartlinkRegistry.POKEDECK_ID else null,
                shortcutVisible = shortcutVisible,
            )
        if (legacyGen != null) {
            migrated = migrated.withSetting(CartlinkRegistry.POKEDECK_ID, "generation", legacyGen.toString())
        }
        return migrated
    }

    fun save(
        context: Context,
        game: Game,
        prefs: CartlinkCartridgePrefs,
    ) {
        val file = prefsFile(context, game)
        file.parentFile?.mkdirs()
        val obj = JSONObject()
        prefs.assignedCompanionId?.let { obj.put("assignedCompanionId", it) }
        obj.put("shortcutVisible", prefs.shortcutVisible)
        val cs = JSONObject()
        prefs.companionSettings.forEach { (cid, map) ->
            val inner = JSONObject()
            map.forEach { (k, v) -> inner.put(k, v) }
            cs.put(cid, inner)
        }
        obj.put("companionSettings", cs)
        file.writeText(obj.toString())

        // Keep legacy generation file in sync for clean rollback / downgrade safety.
        val legacyFile = settings(context, game)
        val gen = prefs.setting(CartlinkRegistry.POKEDECK_ID, "generation")?.toIntOrNull()?.takeIf { it in 1..9 }
        legacyFile.parentFile?.mkdirs()
        if (gen == null) legacyFile.delete() else legacyFile.writeText(gen.toString())
        context.getSharedPreferences("cartlink", 0)
            .edit()
            .putBoolean(legacyFile.name, prefs.shortcutVisible)
            .apply()
    }

    fun resolvedCompanion(
        context: Context,
        game: Game,
    ): CartlinkCompanionSpec {
        val prefs = load(context, game)
        CartlinkRegistry.byId(prefs.assignedCompanionId)?.let { return it }
        val recommended =
            CartlinkRegistry.recommendationsFor(game)
                .firstOrNull { it.second.kind == CartlinkMatchKind.RECOMMENDED }
                ?.first
        return recommended ?: CartlinkRegistry.defaultCompanion()
    }
}
