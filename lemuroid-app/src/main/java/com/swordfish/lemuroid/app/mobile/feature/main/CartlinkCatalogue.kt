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
            "splitrecord" to "splitrecord.vercel.app",
        )
    val hosts get() = origins.values

    fun contains(id: String) = id in origins

    private const val SPLIT_ENTRY = "/cartlink-reference.html"
    private val splitAssets =
        setOf(
            "/icon.svg",
            "/summit.svg",
            "/provider.js",
            "/reference.js",
            "/reference.css",
            "/mono.woff2",
            "/sans.woff2",
            "/navigation.js",
        )

    fun assetPath(
        id: String,
        path: String?,
        main: Boolean,
    ): String? {
        if (id == "splitrecord") {
            val permitted = if (main) path == SPLIT_ENTRY else path in splitAssets
            return if (permitted) "splitrecord$path" else null
        }
        if (main) return "index.html".takeIf { path == "/cartlink/index.html" }
        return when (path) {
            "/cartlink/data.json" -> "$id.json"
            "/cartlink/view.js" -> "view.js"
            "/cartlink/view.css" -> "view.css"
            else -> null
        }
    }

    private val suffix = Regex("""\s*[\[(].*$""")
    private val separators = Regex("[^a-z0-9]")

    private fun key(value: String) =
        Normalizer.normalize(value.lowercase().replace(suffix, ""), Normalizer.Form.NFD).replace(separators, "")

    private data class Entry(val id: String, val system: String, val name: String)

    private val index by lazy {
        CARTLINK_CATALOGUE_INDEX.lineSequence().filter(String::isNotBlank).map { it.split('|') }
            .groupBy({ it[0] }, { Entry(it[1], it[2], key(it[3])) }) +
            (
                "splitrecord" to
                    listOf(
                        Entry("smb3", "nes", key("Super Mario Bros. 3")),
                        Entry("sonic-cd", "scd", key("Sonic CD")),
                        Entry("fusion", "gba", key("Metroid Fusion")),
                        Entry("bloodlines", "md", key("Castlevania: Bloodlines")),
                        Entry("mm2", "nes", key("Mega Man 2")),
                        Entry("cvx", "ps2", key("Resident Evil: Code: Veronica X")),
                        Entry("cvx", "gc", key("Resident Evil: Code: Veronica X")),
                        Entry("oot", "n64", key("The Legend of Zelda: Ocarina of Time")),
                        Entry("mm", "n64", key("The Legend of Zelda: Majora's Mask")),
                        Entry("brawl", "wii", key("Super Smash Bros. Brawl")),
                        Entry("cyber", "sms", key("Cyber Shinobi")),
                        Entry("smb2", "nes", key("Super Mario Bros. 2")),
                        Entry("wario", "gb", key("Wario Land: Super Mario Land 3")),
                        Entry("chocobo", "psx", key("Chocobo Racing")),
                        Entry("rhythm", "gba", key("Rhythm Tengoku")),
                        Entry("sm64", "n64", key("Super Mario 64")),
                        Entry("kirby", "gb", key("Kirby’s Dream Land")),
                        Entry("nes-golf", "nes", key("NES Open Tournament Golf")),
                        Entry("alttp", "snes", key("The Legend of Zelda: A Link to the Past")),
                        Entry("alttp", "snes", key("Legend of Zelda, The - A Link to the Past")),
                    )
            )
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
            toolsV1 =
                when (id) {
                    "splitrecord" -> ToolV1.entries.toSet()
                    "arcade-scores" -> arcadeTools.values.toSet()
                    "deckbench" -> deckTools.values.toSet()
                    "trackrecords" -> raceTools.values.toSet()
                    else -> emptySet()
                },
            id = id, displayName = name, summary = summary, iconRes = icon,
            trustedOrigin = "https://$host/",
            entryUrl = "https://$host" + if (id == "splitrecord") SPLIT_ENTRY else "/cartlink/index.html",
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
                "Arcade guides, scorekeeping, challenges and practice tools.",
                R.drawable.cartlink_arcade,
            ),
            spec(
                "trackrecords",
                "TrackRecords",
                "Race Engineer, circuit diagrams, vehicles and lap records.",
                R.drawable.cartlink_tracks,
            ),
            spec(
                "deckbench",
                "DeckBench",
                "Card and RPG workshops, manual tools and guides for 277 games.",
                R.drawable.cartlink_deck,
            ),
            spec(
                "splitrecord",
                "SplitRecord",
                "Offline routes, split timers, practice and personal records.",
                R.drawable.cartlink_splitrecord,
            ),
        )

    // Intercept even the main frame. A missing asset must never fall through to the public website.
    fun resource(
        context: Context,
        spec: CartlinkCompanionSpec,
        uri: Uri,
        main: Boolean,
    ): WebResourceResponse {
        val asset = assetPath(spec.id, uri.encodedPath, main)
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
                "svg" -> "image/svg+xml"
                "woff2" -> "font/woff2"
                else -> "text/html"
            }
        return WebResourceResponse(
            type,
            if (type == "font/woff2") null else "UTF-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
            stream,
        )
    }
}
