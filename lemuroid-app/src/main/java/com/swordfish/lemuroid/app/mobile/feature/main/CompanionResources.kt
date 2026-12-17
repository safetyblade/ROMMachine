package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.HttpsURLConnection

/**
 * Trusted-origin resource loader for embedded CARTLINK companions.
 * - Never forwards browser cookies/credentials or follows cross-origin redirects.
 * - Disables embedded Service Worker registration so requests always pass origin checks.
 * - Caches bounded assets and API JSON for fast reopening and structured native pinning.
 */
internal class CompanionResources(
    private val primaryHost: String = CartlinkRegistry.defaultCompanion().originUri.host.orEmpty(),
    private val corsOrigin: String = CartlinkRegistry.defaultCompanion().trustedOrigin.trimEnd('/'),
    private val restrictedExternal: Boolean = false,
) {
    private fun headers(): Map<String, String> {
        val headers = mutableMapOf("Access-Control-Allow-Origin" to corsOrigin)
        if (restrictedExternal) {
            headers["Cache-Control"] = "no-store"
            headers["X-Content-Type-Options"] = "nosniff"
            headers["Referrer-Policy"] = "no-referrer"
            headers["Permissions-Policy"] = "camera=(), microphone=(), geolocation=(), payment=(), usb=()"
            // Apply the policy even to alternate executable document MIME types.
            headers["Content-Security-Policy"] =
                "sandbox allow-scripts allow-same-origin; default-src 'none'; " +
                "script-src $corsOrigin 'unsafe-inline'; style-src $corsOrigin 'unsafe-inline'; " +
                "img-src $corsOrigin data:; font-src $corsOrigin; connect-src $corsOrigin; " +
                "worker-src 'none'; child-src 'none'; frame-src 'none'; object-src 'none'; " +
                "base-uri 'none'; form-action 'none'; media-src 'none'; manifest-src 'none'"
        }
        return headers
    }

    private val budget = AtomicLong(96L * 1024 * 1024)

    fun fetch(uri: Uri): WebResourceResponse {
        val path = uri.path.orEmpty()
        // Prevent embedded Service Workers from bypassing WebViewClient origin enforcement.
        if (uri.host == primaryHost && (path == "/registerSW.js" || path == "/sw.js")) {
            return WebResourceResponse(
                "application/javascript",
                "UTF-8",
                200,
                "OK",
                mapOf("Access-Control-Allow-Origin" to corsOrigin),
                "/* CARTLINK embedded mode: service worker disabled */".byteInputStream(),
            )
        }

        val cacheKey = uri.toString()
        if (!restrictedExternal) {
            cacheGet(cacheKey)?.let { cached ->
                return WebResourceResponse(
                    cached.mime,
                    cached.encoding,
                    200,
                    "OK",
                    mapOf("Access-Control-Allow-Origin" to corsOrigin),
                    cached.bytes.inputStream(),
                )
            }
        }

        val limit = if (uri.host == primaryHost) 12 * 1024 * 1024 else 4 * 1024 * 1024
        return try {
            check(budget.get() > 0)
            val connection = URL(uri.toString()).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("Accept", "*/*")
                val code = connection.responseCode
                val rawMime = connection.contentType?.substringBefore(';')?.trim()?.lowercase()
                val mime = rawMime?.takeIf { it.isNotBlank() } ?: inferMime(path)
                val encoding = if (isBinaryMime(mime)) null else "UTF-8"
                if (code != 200) {
                    val reason = connection.responseMessage?.takeIf { it.isNotBlank() } ?: "Error"
                    return WebResourceResponse(
                        mime,
                        encoding,
                        code.coerceIn(400, 599),
                        reason,
                        mapOf("Access-Control-Allow-Origin" to corsOrigin),
                        "".byteInputStream(),
                    )
                }
                check(connection.contentLength <= limit)
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= limit && budget.addAndGet(-count.toLong()) >= 0)
                        output.write(buffer, 0, count)
                    }
                }
                val bytes = output.toByteArray()
                if (!restrictedExternal && shouldCache(uri, mime, bytes.size)) {
                    cachePut(cacheKey, CachedResource(uri, mime, encoding, bytes))
                }
                WebResourceResponse(
                    mime,
                    encoding,
                    200,
                    "OK",
                    headers(),
                    bytes.inputStream(),
                )
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            WebResourceResponse("text/plain", "UTF-8", 503, "Unavailable", emptyMap(), "".byteInputStream())
        }
    }

    fun findCachedJson(predicate: (Uri) -> Boolean): String? =
        synchronized(sharedCacheLock) {
            sharedCache.values.firstOrNull { entry ->
                entry.mime.contains("json") && predicate(entry.uri)
            }?.bytes?.toString(Charsets.UTF_8)
        }

    internal fun seedJsonForTesting(
        uri: Uri,
        json: String,
    ) {
        cachePut(uri.toString(), CachedResource(uri, "application/json", "UTF-8", json.toByteArray(Charsets.UTF_8)))
    }

    private fun shouldCache(
        uri: Uri,
        mime: String,
        size: Int,
    ): Boolean {
        if (size <= 0 || size > 8 * 1024 * 1024) return false
        val path = uri.path.orEmpty()
        return mime.contains("json") ||
            path.startsWith("/assets/") ||
            path == "/pd05-forms.js" ||
            path == "/cartlink.js" ||
            mime.startsWith("font/") ||
            mime == "text/css"
    }

    private fun isBinaryMime(mime: String): Boolean =
        mime.startsWith("image/") && !mime.contains("svg") ||
            mime.startsWith("font/") ||
            mime == "application/octet-stream"

    private fun inferMime(path: String): String =
        when {
            path.endsWith(".js", true) -> "application/javascript"
            path.endsWith(".css", true) -> "text/css"
            path.endsWith(".json", true) -> "application/json"
            path.endsWith(".svg", true) -> "image/svg+xml"
            path.endsWith(".png", true) -> "image/png"
            path.endsWith(".woff2", true) -> "font/woff2"
            else -> "application/octet-stream"
        }

    private data class CachedResource(
        val uri: Uri,
        val mime: String,
        val encoding: String?,
        val bytes: ByteArray,
    )

    companion object {
        private const val MAX_CACHE_BYTES = 20 * 1024 * 1024
        private val sharedCacheLock = Any()
        private var cachedBytes = 0
        private val sharedCache =
            object : LinkedHashMap<String, CachedResource>(32, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResource>?): Boolean {
                    if (cachedBytes > MAX_CACHE_BYTES && eldest != null) {
                        cachedBytes -= eldest.value.bytes.size
                        return true
                    }
                    return false
                }
            }

        private fun cacheGet(key: String): CachedResource? = synchronized(sharedCacheLock) { sharedCache[key] }

        private fun cachePut(
            key: String,
            resource: CachedResource,
        ) {
            synchronized(sharedCacheLock) {
                sharedCache.remove(key)?.let { cachedBytes -= it.bytes.size }
                cachedBytes += resource.bytes.size
                sharedCache[key] = resource
                val iter = sharedCache.entries.iterator()
                while (cachedBytes > MAX_CACHE_BYTES && iter.hasNext()) {
                    val oldest = iter.next()
                    cachedBytes -= oldest.value.bytes.size
                    iter.remove()
                }
            }
        }
    }
}
