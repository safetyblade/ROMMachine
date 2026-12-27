package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject

internal data class CartlinkSearchKind(val id: String, val label: String)

internal data class CartlinkSearchHit(val id: String, val title: String)

internal sealed interface CartlinkSearchEvent {
    data class State(val query: String, val kind: String, val kinds: List<CartlinkSearchKind>) : CartlinkSearchEvent

    data class Results(
        val requestId: Int,
        val query: String,
        val kind: String,
        val offset: Int,
        val total: Int,
        val results: List<CartlinkSearchHit>,
        val error: String,
    ) : CartlinkSearchEvent
}

/** Bounded v2 search extension. Existing v1/v2 pin messages remain unchanged. */
internal object CartlinkSearchProtocol {
    // FightDEX renders its own move picker but still negotiates v2 search for pin delivery.
    // PokéDeck's page search hides its fields if it receives search-init.
    enum class Mode(val inPage: Boolean, val negotiate: Boolean) {
        ANDROID(false, true),
        BUILDER(true, true),
        PAGE(true, false),
    }

    fun mode(
        companion: String,
        pageSearch: Boolean,
    ): Mode =
        when {
            companion == CartlinkRegistry.FIGHTDEX_ID || CartlinkCatalogue.contains(companion) -> Mode.BUILDER
            companion == CartlinkRegistry.POKEDECK_ID && pageSearch -> Mode.PAGE
            else -> Mode.ANDROID
        }

    fun lookup(
        companion: String,
        kind: String,
        query: String,
    ): String =
        if (companion == CartlinkRegistry.POKEDECK_ID && kind == "pokemon") {
            when (query.trim().lowercase().replace(Regex("[\\s_-]+"), " ")) {
                "metung" -> "Metang"
                "black rayquaza", "shiny rayquaza", "rayquaza black", "rayquaza shiny" -> "Rayquaza"
                else -> query
            }
        } else {
            query
        }

    // A provider can refresh its game, fighter or installed packs without changing the query.
    // Retire the last request before debounce so those results cannot reopen stale records.
    class Request(
        val id: Int,
        val query: String,
        val kind: String,
        val offset: Int,
    ) {
        fun matches(response: CartlinkSearchEvent.Results): Boolean =
            response.requestId == id && response.query == query && response.kind == kind && response.offset == offset

        fun timeout() =
            CartlinkSearchEvent.Results(
                id,
                query,
                kind,
                offset,
                0,
                emptyList(),
                "Search timed out. Retry or reopen the companion.",
            )
    }

    fun showResults(
        companionId: String,
        query: String,
    ): Boolean = companionId == CartlinkRegistry.FIGHTDEX_ID || query.isNotBlank()

    private val idPattern = Regex("[-a-z0-9]{1,100}")
    private val kindPattern = Regex("[-a-z0-9]{1,32}")

    private fun safe(
        value: String,
        max: Int,
        allowBlank: Boolean = false,
    ): Boolean =
        value.length <= max && (allowBlank || value.isNotBlank()) &&
            value.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }

    fun parse(
        raw: String,
        nonce: String,
    ): CartlinkSearchEvent? {
        if (raw.length > 4096 || raw.toByteArray().size > 4096 || nonce.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            require(obj.optInt("v") == 2 && obj.optString("nonce") == nonce)
            val query = obj.getString("query")
            val kind = obj.getString("kind")
            require(safe(query, 100, allowBlank = true) && kindPattern.matches(kind))
            when (obj.getString("type")) {
                "search-state" -> {
                    val arr = obj.getJSONArray("kinds")
                    require(arr.length() in 1..8)
                    val kinds =
                        (0 until arr.length()).map { i ->
                            val k = arr.getJSONObject(i)
                            val id = k.getString("id")
                            val label = k.getString("label")
                            require(kindPattern.matches(id) && safe(label, 32))
                            CartlinkSearchKind(id, label)
                        }
                    require(kinds.map { it.id }.distinct().size == kinds.size && kinds.any { it.id == kind })
                    CartlinkSearchEvent.State(query, kind, kinds)
                }

                "search-results" -> {
                    val requestId = obj.getInt("requestId")
                    val offset = obj.getInt("offset")
                    val total = obj.getInt("total")
                    val error = obj.optString("error")
                    val arr = obj.getJSONArray("results")
                    require(requestId > 0 && offset in 0..10_000 && total in 0..100_000)
                    require(arr.length() <= 12 && safe(error, 160, allowBlank = true))
                    val results =
                        (0 until arr.length()).map { i ->
                            val item = arr.getJSONObject(i)
                            val id = item.getString("id")
                            val title = item.getString("title")
                            require(idPattern.matches(id) && safe(title, 80))
                            CartlinkSearchHit(id, title)
                        }
                    require(results.map { it.id }.distinct().size == results.size)
                    require(results.isEmpty() || offset + results.size <= total)
                    CartlinkSearchEvent.Results(requestId, query, kind, offset, total, results, error)
                }

                else -> error("Unknown search event")
            }
        }.getOrNull()
    }

    private fun base(
        nonce: String,
        type: String,
    ) = JSONObject().put("v", 2).put("nonce", nonce).put("type", type)

    fun initialise(nonce: String): String = base(nonce, "search-init").toString()

    fun search(
        nonce: String,
        requestId: Int,
        query: String,
        kind: String,
        offset: Int,
    ): String =
        base(nonce, "search")
            .put("requestId", requestId)
            .put("query", query.take(100))
            .put("kind", kind)
            .put("offset", offset)
            .toString()

    fun open(
        nonce: String,
        kind: String,
        id: String,
    ): String = base(nonce, "open-record").put("kind", kind).put("id", id).toString()
}
