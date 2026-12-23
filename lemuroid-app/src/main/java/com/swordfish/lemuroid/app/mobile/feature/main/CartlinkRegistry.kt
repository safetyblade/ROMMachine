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
    val entryUrl: String = trustedOrigin,
    val externalWeb: Boolean = false,
    val webCapabilities: Set<String> = emptySet(),
    val publicTools: Set<String> = emptySet(),
    val toolsV1: Set<ToolV1> = emptySet(),
) {
    val originUri: Uri get() = Uri.parse(trustedOrigin)
}

internal object CartlinkRegistry {
    const val POKEDECK_ID = "pokedeck"
    const val FIGHTDEX_ID = "fightdex"
    const val PROTOCOL_VERSION_V1 = 1
    const val PROTOCOL_VERSION_V2 = 2
    const val MAX_V1_PAYLOAD_BYTES = 2048
    const val MAX_V2_PAYLOAD_BYTES = 4096

    private val pokemonTitleRegex = Regex("pok[eé]mon|pocket monsters", RegexOption.IGNORE_CASE)

    val pokedeck =
        CartlinkCompanionSpec(
            id = POKEDECK_ID,
            displayName = "PokeDeck",
            summary = "Type match-ups, base stats, movesets, evolution paths and regional Pokédex reference.",
            iconRes = R.drawable.cartdeck_brand_cartlink,
            trustedOrigin = "https://pokecartdex.vercel.app/",
            allowedSubresourceHosts =
                mapOf(
                    "pokecartdex.vercel.app" to listOf("/"),
                    "pokeapi.co" to listOf("/api/v2/"),
                    "raw.githubusercontent.com" to listOf("/PokeAPI/sprites/"),
                    "fonts.googleapis.com" to listOf("/"),
                    "fonts.gstatic.com" to listOf("/"),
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
                        "Available for manual assignment",
                        null,
                    )
                }
            },
        )

    val fightdex =
        CartlinkCompanionSpec(
            id = FIGHTDEX_ID,
            displayName = "FIGHTDEX",
            summary = "Fighting-game moves, combos and interactive reference training.",
            iconRes = R.drawable.cartdeck_brand_cartlink,
            trustedOrigin = "https://fightdex.vercel.app/",
            entryUrl = "https://fightdex.vercel.app/cartlink-reference.html",
            allowedSubresourceHosts = mapOf("fightdex.vercel.app" to listOf("/")),
            capabilities =
                setOf(
                    CartlinkCapability.INTERACTIVE_PANEL,
                    CartlinkCapability.FULL_SCREEN_WORKSPACE,
                    CartlinkCapability.PINNED_REFERENCE,
                    CartlinkCapability.DOCKED_REFERENCE,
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
            juniorAllowed = false,
            requiresConfiguration = false,
            compatibilityMatcher = { game ->
                if (CartlinkContextProtocol.fightingEdition(game.title) != null ||
                    CartlinkContextProtocol.fightingEdition(game.displayName()) != null ||
                    CartlinkContextProtocol.fightingEdition(game.fileName) != null
                ) {
                    CartlinkRecommendation(CartlinkMatchKind.RECOMMENDED, "FIGHTDEX edition match")
                } else {
                    CartlinkRecommendation(CartlinkMatchKind.AVAILABLE, "Available for manual assignment")
                }
            },
        )

    val companions: List<CartlinkCompanionSpec> = listOf(pokedeck, fightdex) + CartlinkCatalogue.companions

    fun byId(id: String?): CartlinkCompanionSpec? = companions.firstOrNull { it.id == id }

    fun installedById(
        context: Context,
        id: String?,
    ): CartlinkCompanionSpec? =
        byId(id) ?: CartlinkPackStore.find(context, id)?.spec() ?: CartlinkWebStore.find(context, id)?.spec()

    fun installedRecommendations(
        context: Context,
        game: Game,
    ): List<Pair<CartlinkCompanionSpec, CartlinkRecommendation>> =
        (
            companions + CartlinkPackStore.list(context).map { it.spec() } +
                CartlinkWebStore.list(context).map { it.spec() }
        )
            .map { it to it.compatibilityMatcher(game) }
            .sortedBy { if (it.second.kind == CartlinkMatchKind.RECOMMENDED) 0 else 1 }

    fun defaultCompanion(): CartlinkCompanionSpec = pokedeck

    fun recommendationsFor(game: Game): List<Pair<CartlinkCompanionSpec, CartlinkRecommendation>> =
        companions
            .map { spec -> spec to spec.compatibilityMatcher(game) }
            .sortedBy { if (it.second.kind == CartlinkMatchKind.RECOMMENDED) 0 else 1 }

    fun recommendedFor(game: Game): Pair<CartlinkCompanionSpec, CartlinkRecommendation>? =
        recommendationsFor(game).firstOrNull { it.second.kind == CartlinkMatchKind.RECOMMENDED }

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
        if (CartlinkCatalogue.contains(spec.id)) {
            if (!isTrustedOrigin(spec, uri)) return false
            return CartlinkCatalogue.assetPath(spec.id, uri.encodedPath, isMainFrame) != null
        }
        if (spec.externalWeb &&
            (uri.encodedAuthority != spec.originUri.host || uri.userInfo != null || uri.port != -1)
        ) {
            return false
        }
        val authority = uri.encodedAuthority ?: return false
        val path = uri.path.orEmpty()
        if (isMainFrame) {
            return authority == spec.originUri.host && (path.isEmpty() || path.startsWith("/"))
        }
        val prefixes = spec.allowedSubresourceHosts[authority] ?: return false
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
    val imageUrl: String? = null,
    val attributes: List<Pair<String, String>> = emptyList(),
    val items: List<String> = emptyList(),
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList(),
    val sequences: List<Pair<String, String>> = emptyList(),
    val tags: List<String> = emptyList(),
    val protocolVersion: Int = CartlinkRegistry.PROTOCOL_VERSION_V1,
    val interactiveCard: String? = null,
    val packRecordId: String? = null,
    val toolOrigin: String? = null,
) {
    constructor(title: String, body: String) : this(
        companionId = CartlinkRegistry.POKEDECK_ID,
        title = title,
        body = body,
    )

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("companionId", companionId)
        packRecordId?.let { obj.put("packRecordId", it) }
        toolOrigin?.let { obj.put("toolOrigin", it) }
        obj.put("title", title)
        obj.put("body", body)
        subtitle?.let { obj.put("subtitle", it) }
        imageUrl?.let { obj.put("imageUrl", it) }
        obj.put("v", protocolVersion)
        interactiveCard?.let { obj.put("interactive", JSONObject(it)) }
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
                    packRecordId = obj.optString("packRecordId").takeIf { it.isNotBlank() },
                    toolOrigin = obj.optString("toolOrigin").takeIf { it.isNotBlank() },
                    title = title,
                    body = body,
                    subtitle = obj.optString("subtitle").takeIf { it.isNotBlank() },
                    imageUrl = obj.optString("imageUrl").takeIf { it.isNotBlank() },
                    attributes = attrs,
                    items = items,
                    tableHeaders = headers,
                    tableRows = rows,
                    sequences = seqs,
                    tags = tags,
                    protocolVersion = obj.optInt("v", CartlinkRegistry.PROTOCOL_VERSION_V1),
                    interactiveCard =
                        if (obj.has("interactive")) {
                            obj.getJSONObject("interactive").toString().also {
                                require(CartlinkCardContract.parse(it) != null)
                            }
                        } else {
                            null
                        },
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
                    val imageUrl =
                        if (obj.has("imageUrl") && !obj.isNull("imageUrl")) {
                            require(!spec.externalWeb) { "External native cards cannot fetch remote images" }
                            val candidate = (obj.get("imageUrl") as String).trim()
                            require(candidate.length <= 256)
                            val uri = Uri.parse(candidate)
                            require(CartlinkRegistry.isPermittedResource(spec, uri, "GET", isMainFrame = false))
                            candidate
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
                            require(isSafeText(k, 36) && isSafeText(v, 96))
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
                            require(hArr.length() in 1..6)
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
                                require(rowArr.length() in 1..6)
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
                    val interactive =
                        if (obj.has("interactive")) {
                            obj.getJSONObject("interactive").toString().also {
                                val parsed = requireNotNull(CartlinkCardContract.parse(it))
                                if (parsed is CartlinkCard.Panel) {
                                    require(spec.externalWeb && spec.publicTools.containsAll(parsed.types))
                                }
                                require(
                                    spec.id == CartlinkRegistry.FIGHTDEX_ID ||
                                        (
                                            parsed !is CartlinkCard.Playlist &&
                                                (parsed !is CartlinkCard.Combo || parsed.trainer == null)
                                        ),
                                )
                            }
                        } else {
                            null
                        }
                    require(
                        body.isNotBlank() || attrs.isNotEmpty() || items.isNotEmpty() ||
                            tableRows.isNotEmpty() || sequences.isNotEmpty() || tags.isNotEmpty() ||
                            interactive != null,
                    )
                    CartlinkReference(
                        companionId = spec.id,
                        title = title,
                        body = body,
                        subtitle = subtitle,
                        imageUrl = imageUrl,
                        attributes = attrs,
                        items = items,
                        tableHeaders = tableHeaders,
                        tableRows = tableRows,
                        sequences = sequences,
                        tags = tags,
                        protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
                        interactiveCard = interactive,
                        toolOrigin = if (spec.externalWeb)spec.trustedOrigin else null,
                    )
                }

                else -> error("Unsupported CARTLINK protocol version: $version")
            }
        }.getOrNull()
    }

    internal fun adaptV1ToStructured(
        companionId: String,
        title: String,
        body: String,
    ): CartlinkReference {
        // Parse compact PokeDeck v1 summary ("#25 electric · 2× ground · 0.5× flying, steel, electric")
        // into rich native tags and defensive matchup attributes cleanly.
        val dexMatch = Regex("^#(\\d+)\\s+([a-zA-Z /]+)$").matchEntire(body.substringBefore("·").trim())
        if (companionId == CartlinkRegistry.POKEDECK_ID && dexMatch != null) {
            val dexId = dexMatch.groupValues[1]
            val types =
                dexMatch.groupValues[2]
                    .split("/")
                    .map { it.trim().replaceFirstChar { ch -> ch.uppercase() } }
                    .filter { it.isNotEmpty() }
            val segments = body.split("·").drop(1).map { it.trim() }.filter { it.isNotEmpty() }
            val weaknesses = mutableListOf<String>()
            val resistances = mutableListOf<String>()
            val immunities = mutableListOf<String>()
            segments.forEach { seg ->
                when {
                    seg.startsWith("4×") || seg.startsWith("2×") -> weaknesses.add(seg)
                    seg.startsWith("0×") -> immunities.add(seg)
                    seg.startsWith("0.5×") || seg.startsWith("0.25×") -> resistances.add(seg)
                }
            }
            val attrs =
                buildList {
                    if (weaknesses.isNotEmpty()) add("Weak to" to weaknesses.joinToString(" · "))
                    if (resistances.isNotEmpty()) add("Resists" to resistances.joinToString(" · "))
                    if (immunities.isNotEmpty()) add("Immune to" to immunities.joinToString(" · "))
                }
            val cleanTitle = title.substringBefore("·").trim().ifBlank { title }
            val genPart = title.substringAfter("·", "").trim()
            val subtitle = listOfNotNull("#$dexId", genPart.takeIf { it.isNotBlank() }).joinToString(" · ")
            return CartlinkReference(
                companionId = companionId,
                title = cleanTitle,
                subtitle = subtitle,
                body = "",
                imageUrl = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/$dexId.png",
                attributes = attrs,
                tags = types,
                protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V1,
            )
        }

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

/**
 * Companion-specific adapter translating live PokeAPI JSON already fetched during the
 * trusted PokeDeck session into rich structured native CartlinkReference data
 * (description, abilities, base stats table, key moves, evolution path, and sprite).
 */
internal object PokeDeckReferenceEnricher {
    fun enrich(
        reference: CartlinkReference,
        spec: CartlinkCompanionSpec,
        resources: CompanionResources,
    ): CartlinkReference {
        // Versioned cards already carry selected, context-labelled fields. Only enrich legacy pins.
        if (spec.id != CartlinkRegistry.POKEDECK_ID ||
            reference.protocolVersion != CartlinkRegistry.PROTOCOL_VERSION_V1
        ) {
            return reference
        }
        val dexId =
            Regex("#(\\d+)")
                .find(reference.subtitle.orEmpty() + " " + reference.body)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()
                ?: return reference
        val pokemonJson =
            resources.findCachedJson { uri ->
                val p = uri.path.orEmpty().trimEnd('/')
                uri.host == "pokeapi.co" && (
                    p == "/api/v2/pokemon/$dexId" ||
                        p.equals("/api/v2/pokemon/${reference.title.lowercase()}", ignoreCase = true)
                )
            }
        val speciesJson =
            resources.findCachedJson { uri ->
                val p = uri.path.orEmpty().trimEnd('/')
                uri.host == "pokeapi.co" && p == "/api/v2/pokemon-species/$dexId"
            }
        if (pokemonJson == null && speciesJson == null) return reference
        return enrichFromJson(reference, dexId, pokemonJson, speciesJson, resources)
    }

    internal fun enrichFromJson(
        reference: CartlinkReference,
        dexId: Int,
        pokemonJson: String?,
        speciesJson: String?,
        resources: CompanionResources? = null,
    ): CartlinkReference {
        val attrs = reference.attributes.toMutableList()
        var description = reference.body
        var tableHeaders = reference.tableHeaders
        var tableRows = reference.tableRows
        val items = reference.items.toMutableList()
        var tags = reference.tags

        if (pokemonJson != null) {
            runCatching {
                val obj = JSONObject(pokemonJson)
                if (tags.isEmpty()) {
                    val parsedTypes = mutableListOf<String>()
                    obj.optJSONArray("types")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val name = arr.getJSONObject(i).optJSONObject("type")?.optString("name").orEmpty()
                            if (name.isNotBlank()) parsedTypes.add(name.replaceFirstChar { it.uppercase() })
                        }
                    }
                    if (parsedTypes.isNotEmpty()) tags = parsedTypes
                }
                val abilities = mutableListOf<String>()
                obj.optJSONArray("abilities")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val entry = arr.getJSONObject(i)
                        val name =
                            entry.optJSONObject("ability")?.optString("name").orEmpty()
                                .split("-")
                                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                        if (name.isNotBlank()) {
                            abilities.add(if (entry.optBoolean("is_hidden")) "$name (Hidden)" else name)
                        }
                    }
                }
                if (abilities.isNotEmpty() && attrs.none { it.first == "Abilities" }) {
                    attrs.add("Abilities" to abilities.take(3).joinToString(", "))
                }
                val statsMap = mutableMapOf<String, Int>()
                obj.optJSONArray("stats")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val st = arr.getJSONObject(i)
                        val name = st.optJSONObject("stat")?.optString("name").orEmpty()
                        val value = st.optInt("base_stat", -1)
                        if (value >= 0) statsMap[name] = value
                    }
                }
                if (statsMap.size >= 6 && tableRows.isEmpty()) {
                    tableHeaders = listOf("HP", "Atk", "Def", "SpA", "SpD", "Spe")
                    tableRows =
                        listOf(
                            listOf(
                                (statsMap["hp"] ?: 0).toString(),
                                (statsMap["attack"] ?: 0).toString(),
                                (statsMap["defense"] ?: 0).toString(),
                                (statsMap["special-attack"] ?: 0).toString(),
                                (statsMap["special-defense"] ?: 0).toString(),
                                (statsMap["speed"] ?: 0).toString(),
                            ),
                        )
                }
                if (items.isEmpty()) {
                    val levelMoves = mutableListOf<Pair<Int, String>>()
                    obj.optJSONArray("moves")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val m = arr.getJSONObject(i)
                            val moveName =
                                m.optJSONObject("move")?.optString("name").orEmpty()
                                    .split("-")
                                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                            val details = m.optJSONArray("version_group_details") ?: continue
                            var bestLevel = Int.MAX_VALUE
                            for (j in 0 until details.length()) {
                                val d = details.getJSONObject(j)
                                val method = d.optJSONObject("move_learn_method")?.optString("name")
                                val level = d.optInt("level_learned_at", 0)
                                if (method == "level-up" && level > 0 && level < bestLevel) {
                                    bestLevel = level
                                }
                            }
                            if (bestLevel != Int.MAX_VALUE && moveName.isNotBlank()) {
                                levelMoves.add(bestLevel to moveName)
                            }
                        }
                    }
                    levelMoves
                        .sortedBy { it.first }
                        .distinctBy { it.second }
                        .take(5)
                        .forEach { (lvl, move) -> items.add("Lv $lvl · $move") }
                }
            }
        }

        if (speciesJson != null) {
            runCatching {
                val obj = JSONObject(speciesJson)
                if (description.isBlank()) {
                    obj.optJSONArray("flavor_text_entries")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val entry = arr.getJSONObject(i)
                            if (entry.optJSONObject("language")?.optString("name") == "en") {
                                val cleaned =
                                    entry.optString("flavor_text")
                                        .replace(Regex("[\\r\\n\\u000c]+"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                if (cleaned.isNotBlank()) {
                                    description = cleaned.take(220)
                                    break
                                }
                            }
                        }
                    }
                }
                val evoUrl = obj.optJSONObject("evolution_chain")?.optString("url").orEmpty()
                if (evoUrl.isNotBlank() && resources != null) {
                    val evoPath = Uri.parse(evoUrl).path.orEmpty().trimEnd('/')
                    val evoJson =
                        resources.findCachedJson { uri ->
                            uri.host == "pokeapi.co" && uri.path.orEmpty().trimEnd('/') == evoPath
                        }
                    if (evoJson != null) {
                        val chain = parseEvolutionChain(evoJson)
                        if (chain.isNotBlank() && attrs.none { it.first == "Evolution" }) {
                            attrs.add("Evolution" to chain)
                        }
                    }
                }
            }
        }

        val spriteUrl =
            reference.imageUrl
                ?: "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/$dexId.png"
        return reference.copy(
            body = description,
            imageUrl = spriteUrl,
            attributes = attrs.take(8),
            items = items.take(6),
            tableHeaders = tableHeaders,
            tableRows = tableRows,
            tags = tags.take(4),
            protocolVersion = CartlinkRegistry.PROTOCOL_VERSION_V2,
        )
    }

    internal fun parseEvolutionChain(evoJson: String): String =
        runCatching {
            val root = JSONObject(evoJson).optJSONObject("chain") ?: return ""
            val stages = mutableListOf<String>()
            var current: JSONObject? = root
            var depth = 0
            while (current != null && depth < 4) {
                val name =
                    current.optJSONObject("species")?.optString("name").orEmpty()
                        .replaceFirstChar { it.uppercase() }
                if (name.isNotBlank()) stages.add(name)
                val nextArr = current.optJSONArray("evolves_to")
                current = if (nextArr != null && nextArr.length() > 0) nextArr.getJSONObject(0) else null
                depth++
            }
            if (stages.size >= 2) stages.joinToString(" → ") else ""
        }.getOrDefault("")
}

/**
 * Per-player + per-cartridge CARTLINK opt-in association and companion settings.
 * Explicit opt-in invariant:
 * - Newly added cartridges have assignedCompanionId = null and shortcutVisible = false.
 * - Recommendations never activate a companion or show the shortcut automatically.
 */
internal data class CartlinkCartridgePrefs(
    val assignedCompanionId: String? = null,
    val shortcutVisible: Boolean = false,
    val companionSettings: Map<String, Map<String, String>> = emptyMap(),
) {
    val isActive: Boolean get() = !assignedCompanionId.isNullOrBlank()
    val effectiveShortcutVisible: Boolean get() = isActive && shortcutVisible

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

    fun withAssignedCompanion(companionId: String): CartlinkCartridgePrefs =
        copy(
            assignedCompanionId = companionId,
            shortcutVisible = true,
        )

    fun withoutAssignment(): CartlinkCartridgePrefs =
        copy(
            assignedCompanionId = null,
            shortcutVisible = false,
        )
}

internal object CartlinkPreferencesStore {
    private const val PREFS_SCHEMA_VERSION = 2

    internal fun prefsFile(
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
                    val schemaVersion = obj.optInt("schemaVersion", 1)
                    val assigned = obj.optString("assignedCompanionId").takeIf { it.isNotBlank() }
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
                    // Safe v1 -> v2 migration: preserve intentional assignments; never treat
                    // historical default-enabled shortcuts without an explicit assignment as opt-in.
                    val shortcutVisible =
                        if (schemaVersion >= PREFS_SCHEMA_VERSION) {
                            assigned != null && obj.optBoolean("shortcutVisible", false)
                        } else {
                            assigned != null && obj.optBoolean("shortcutVisible", true)
                        }
                    CartlinkCartridgePrefs(
                        assignedCompanionId = assigned,
                        shortcutVisible = shortcutVisible,
                        companionSettings = map,
                    )
                }.getOrNull()
            if (parsed != null) return parsed
        }
        // Migrate legacy explicit generation configuration without auto-enabling unrelated cartridges.
        val legacyGen = legacyGeneration(context, game)
        if (legacyGen != null) {
            return CartlinkCartridgePrefs(
                assignedCompanionId = CartlinkRegistry.POKEDECK_ID,
                shortcutVisible = true,
            ).withSetting(CartlinkRegistry.POKEDECK_ID, "generation", legacyGen.toString())
        }
        return CartlinkCartridgePrefs()
    }

    fun save(
        context: Context,
        game: Game,
        prefs: CartlinkCartridgePrefs,
    ) {
        val normalized =
            if (prefs.assignedCompanionId.isNullOrBlank()) {
                prefs.copy(assignedCompanionId = null, shortcutVisible = false)
            } else {
                prefs
            }
        val file = prefsFile(context, game)
        file.parentFile?.mkdirs()
        val obj = JSONObject()
        obj.put("schemaVersion", PREFS_SCHEMA_VERSION)
        normalized.assignedCompanionId?.let { obj.put("assignedCompanionId", it) }
        obj.put("shortcutVisible", normalized.effectiveShortcutVisible)
        val cs = JSONObject()
        normalized.companionSettings.forEach { (cid, map) ->
            val inner = JSONObject()
            map.forEach { (k, v) -> inner.put(k, v) }
            cs.put(cid, inner)
        }
        obj.put("companionSettings", cs)
        file.writeText(obj.toString())

        val legacyFile = settings(context, game)
        val gen = normalized.setting(CartlinkRegistry.POKEDECK_ID, "generation")?.toIntOrNull()?.takeIf { it in 1..9 }
        legacyFile.parentFile?.mkdirs()
        if (gen == null) legacyFile.delete() else legacyFile.writeText(gen.toString())
        context.getSharedPreferences("cartlink", 0)
            .edit()
            .putBoolean(legacyFile.name, normalized.effectiveShortcutVisible)
            .apply()
    }

    /** Returns the explicitly assigned active companion, or null when no companion has been opted into. */
    fun activeCompanion(
        context: Context,
        game: Game,
    ): CartlinkCompanionSpec? {
        val prefs = load(context, game)
        return CartlinkRegistry.installedById(context, prefs.assignedCompanionId)
    }

    /** Explicit opt-in invariant: never falls back to PokeDeck when unassigned. */
    fun resolvedCompanion(
        context: Context,
        game: Game,
    ): CartlinkCompanionSpec? = activeCompanion(context, game)

    fun isShortcutVisible(
        context: Context,
        game: Game,
    ): Boolean = load(context, game).effectiveShortcutVisible
}
