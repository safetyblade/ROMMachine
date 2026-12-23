package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.util.AtomicFile
import com.swordfish.lemuroid.R
import org.json.JSONObject
import java.io.File
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class CartlinkWebManifest(
    val id: String,
    val name: String,
    val version: String,
    val entryUrl: String,
    val games: List<String>,
    val capabilities: Set<String>,
    val license: String,
    val instruments: Set<String> = emptySet(),
    val approved: Set<String> = emptySet(),
) {
    val host: String get() = URI(entryUrl).host

    fun spec() =
        CartlinkCompanionSpec(
            id = id,
            displayName = name,
            summary = "Community web companion · $version · $host",
            iconRes = R.drawable.cartdeck_brand_cartlink,
            trustedOrigin = "https://$host/",
            allowedSubresourceHosts = mapOf(host to listOf("/")),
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
                        it.equals(game.displayName(), true) || it.equals(game.title, true)
                    }
                CartlinkRecommendation(
                    if (matched) CartlinkMatchKind.RECOMMENDED else CartlinkMatchKind.AVAILABLE,
                    if (matched) "Game matched" else "Available for manual assignment",
                )
            },
            entryUrl = entryUrl,
            publicTools = approved.intersect(instruments),
            externalWeb = true,
            webCapabilities = capabilities,
        )
}

/** Community web installs are deliberately limited to public static hosting tenants for v1. */
internal object CartlinkWebStore {
    const val MAX_BYTES = 64 * 1024
    private val idPattern = Regex("[a-z0-9][a-z0-9-]{1,31}")
    private val hosts = setOf("vercel.app", "netlify.app", "pages.dev", "github.io")
    private val reserved = setOf("pokecartdex.vercel.app", "fightdex.vercel.app") + CartlinkCatalogue.hosts
    private val capabilityNames = setOf("search", "pin", "reference", "commands")

    fun validateUrl(raw: String): URI {
        require(raw.length <= 512) { "URL too long" }
        val uri = URI(raw)
        val host = requireNotNull(uri.host) { "HTTPS hosting address required" }
        require(uri.scheme == "https" && uri.rawAuthority == host && uri.port == -1)
        require(uri.rawQuery == null && uri.rawFragment == null)
        require(host == host.lowercase() && host !in reserved)
        require(hosts.any { host.endsWith(".$it") && host.length > it.length + 1 }) {
            "Use a public Vercel, Netlify, Cloudflare Pages or GitHub Pages tenant."
        }
        require(
            uri.rawPath.orEmpty().matches(Regex("/[a-zA-Z0-9._~/-]*")) &&
                !uri.path.split("/").any { it == "." || it == ".." },
        )
        return uri
    }

    fun parse(raw: String): CartlinkWebManifest {
        require(raw.toByteArray().size <= MAX_BYTES)
        val obj = JSONObject(raw)
        require(
            obj.keys().asSequence().toSet() - "instruments" ==
                setOf(
                    "schemaVersion", "type", "id", "name", "version", "entryUrl", "games", "capabilities", "license",
                ),
        )
        require(obj.getInt("schemaVersion") == 1 && obj.getString("type") == "web")

        fun clean(
            s: String,
            max: Int,
        ): String {
            require(
                s.isNotBlank() && s.length <= max &&
                    s.none {
                        it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
                    },
            )
            return s
        }
        val id = obj.getString("id")
        require(idPattern.matches(id) && !id.startsWith("pack-") && CartlinkRegistry.byId(id) == null)
        val url = validateUrl(obj.getString("entryUrl")).toString()
        val games = obj.getJSONArray("games")
        require(games.length() in 1..100)
        val caps = obj.getJSONArray("capabilities")
        require(caps.length() in 1..capabilityNames.size)
        val capabilities = (0 until caps.length()).map { caps.getString(it) }.toSet()
        require(capabilities.size == caps.length() && capabilityNames.containsAll(capabilities))
        require("search" in capabilities && "pin" in capabilities) { "Search and pin capabilities required" }
        return CartlinkWebManifest(
            id,
            clean(obj.getString("name"), 64),
            clean(obj.getString("version"), 32),
            url,
            (0 until games.length()).map { clean(games.getString(it), 100) },
            capabilities,
            clean(obj.getString("license"), 160),
            PublicTools.declarations(obj),
        )
    }

    fun download(url: String): String {
        val uri = validateUrl(url)
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            require(connection.responseCode == 200) { "Manifest request failed; redirects are not allowed." }
            require(connection.contentLength <= MAX_BYTES)
            val raw =
                connection.inputStream.use { stream ->
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(bytes.size() + n <= MAX_BYTES)
                        bytes.write(buffer, 0, n)
                    }
                    bytes.toString(Charsets.UTF_8.name())
                }
            require(parse(raw).host == uri.host) { "Manifest and entry must use the same origin." }
            return raw
        } finally {
            connection.disconnect()
        }
    }

    private fun directory(context: Context) = File(context.filesDir, "cartdeck/cartlink-web")

    private fun authorised(
        context: Context,
        m: CartlinkWebManifest,
    ) = m.copy(approved = PublicTools.approved(context, m.id, m.instruments))

    fun list(context: Context): List<CartlinkWebManifest> {
        if (!CartlinkPackStore.allowed(context)) return emptyList()
        return directory(context).listFiles().orEmpty().filter { it.name.endsWith(".json") && it.length() <= MAX_BYTES }
            .take(
                32,
            ).mapNotNull { runCatching { authorised(context, parse(it.readText())) }.getOrNull() }.sortedBy { it.name }
    }

    fun find(
        context: Context,
        id: String?,
    ): CartlinkWebManifest? {
        if (!CartlinkPackStore.allowed(context) || id == null || !idPattern.matches(id)) return null
        val file = File(directory(context), "$id.json")
        if (!file.isFile || file.length() > MAX_BYTES) return null
        return runCatching { authorised(context, parse(file.readText())) }.getOrNull()
    }

    fun isInstalled(
        context: Context,
        id: String,
    ): Boolean =
        CartlinkPackStore.allowed(context) && idPattern.matches(id) && File(directory(context), "$id.json").isFile

    @Synchronized
    fun install(
        context: Context,
        raw: String,
        approved: Set<String> = emptySet(),
    ): CartlinkWebManifest {
        require(CartlinkPackStore.allowed(context))
        val manifest = parse(raw)
        val installed = list(context)
        require(installed.size < 32)
        require(installed.none { it.id == manifest.id || it.host == manifest.host }) {
            "Remove the existing plugin before reinstalling. One provider per origin."
        }
        val file = File(directory(context).apply { mkdirs() }, "${manifest.id}.json")
        require(!file.exists())
        require(manifest.instruments.containsAll(approved))
        PublicTools.grant(context, manifest.id, emptySet(), emptySet())
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(raw.toByteArray())
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        PublicTools.grant(context, manifest.id, manifest.instruments, approved)
        return authorised(context, manifest)
    }

    fun remove(
        context: Context,
        id: String,
    ) {
        require(CartlinkPackStore.allowed(context) && idPattern.matches(id))
        PublicTools.grant(context, id, emptySet(), emptySet())
        AtomicFile(File(directory(context), "$id.json")).delete()
    }
}
