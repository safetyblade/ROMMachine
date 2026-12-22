package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.swordfish.lemuroid.R
import java.text.Normalizer

/** Public reference snapshots only. No installed provider can claim these origins. */
internal object CartlinkCatalogue {
    private val origins =
        mapOf(
            "arcade-scores" to "arcade-scores.vercel.app",
            "trackrecords" to "trackrecords-iota.vercel.app",
            "deckbench" to "deckbench-five.vercel.app",
        )
    val hosts get() = origins.values

    fun contains(id: String) = id in origins

    private val suffix = Regex("""\s*[\[(].*$""")
    private val separators = Regex("[^a-z0-9]")

    private fun key(value: String) =
        Normalizer.normalize(value.lowercase().replace(suffix, ""), Normalizer.Form.NFD).replace(separators, "")

    private data class Entry(val id: String, val system: String, val name: String)

    private val index by lazy {
        CARTLINK_CATALOGUE_INDEX.lineSequence().filter(String::isNotBlank).map { it.split('|') }
            .groupBy({ it[0] }, { Entry(it[1], it[2], key(it[3])) })
    }

    fun match(
        id: String,
        system: String,
        vararg names: String,
    ): String? {
        val games = index[id] ?: return null
        for (name in names) {
            val title = key(name)
            val matches = games.filter { it.name == title }
            val exact = matches.singleOrNull { it.system == system }
            if (exact != null) return exact.id
            matches.singleOrNull { it.system.isEmpty() }?.let { return it.id }
        }
        return null
    }

    private fun spec(
        id: String,
        name: String,
        summary: String,
        icon: Int,
    ): CartlinkCompanionSpec {
        val host = origins.getValue(id)
        return CartlinkCompanionSpec(
            id = id, displayName = name, summary = summary, iconRes = icon,
            trustedOrigin = "https://$host/",
            entryUrl = "https://$host/cartlink/index.html",
            allowedSubresourceHosts = emptyMap(),
            capabilities =
                setOf(
                    CartlinkCapability.INTERACTIVE_PANEL,
                    CartlinkCapability.FULL_SCREEN_WORKSPACE,
                    CartlinkCapability.PINNED_REFERENCE,
                    CartlinkCapability.DOCKED_REFERENCE,
                ),
            supportedModes = CartlinkPresentationMode.values().toSet(),
            protocolVersion = 2, juniorAllowed = false, requiresConfiguration = false,
            compatibilityMatcher = { game ->
                val stem = game.fileName.substringBeforeLast('.')
                val matched = match(id, game.systemId, game.title, game.displayName(), stem)
                if (matched != null) {
                    CartlinkRecommendation(CartlinkMatchKind.RECOMMENDED, "Game matched · Offline")
                } else {
                    CartlinkRecommendation(CartlinkMatchKind.AVAILABLE, "Choose a game · Offline")
                }
            },
        )
    }

    val companions =
        listOf(
            spec(
                "arcade-scores",
                "Arcade Scores",
                "50 arcade guides with scoring tables, play tips and practice checklists.",
                R.drawable.cartlink_arcade,
            ),
            spec(
                "trackrecords",
                "TrackRecords",
                "Circuits, layouts, cars and reference times across 9 racing games.",
                R.drawable.cartlink_tracks,
            ),
            spec(
                "deckbench",
                "DeckBench",
                "Deck limits, format rules and RPG systems for 132 games.",
                R.drawable.cartlink_deck,
            ),
        )

    // Intercept even the main frame. A missing asset must never fall through to the public website.
    fun resource(
        context: Context,
        spec: CartlinkCompanionSpec,
        uri: Uri,
        main: Boolean,
    ): WebResourceResponse {
        val asset =
            if (main) {
                "index.html"
            } else {
                when (uri.encodedPath) {
                    "/cartlink/data.json" -> "${spec.id}.json"
                    "/cartlink/view.js" -> "view.js"
                    "/cartlink/view.css" -> "view.css"
                    else -> null
                }
            }
        val stream =
            asset?.let { runCatching { context.assets.open("cartlink/$it") }.getOrNull() }
                ?: return WebResourceResponse(
                    "text/plain", "UTF-8", 404, "Unavailable", emptyMap(), "".byteInputStream(),
                )
        val type =
            when (asset.substringAfterLast('.')) {
                "js" -> "application/javascript"
                "json" -> "application/json"
                "css" -> "text/css"
                else -> "text/html"
            }
        return WebResourceResponse(
            type,
            "UTF-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
            stream,
        )
    }
}
