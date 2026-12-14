package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.HttpsURLConnection

// Called on WebView's request workers. Do not forward browser credentials or follow redirects.
internal class CompanionResources(
    private val primaryHost: String = CartlinkRegistry.defaultCompanion().originUri.host.orEmpty(),
    private val corsOrigin: String = CartlinkRegistry.defaultCompanion().trustedOrigin.trimEnd('/'),
) {
    private val budget = AtomicLong(48L * 1024 * 1024)

    fun fetch(uri: Uri): WebResourceResponse {
        val limit = if (uri.host == primaryHost) 8 * 1024 * 1024 else 2 * 1024 * 1024
        return try {
            check(budget.get() > 0)
            val connection = URL(uri.toString()).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 10000
                check(connection.responseCode == 200 && connection.contentLength <= limit)
                val mime = connection.contentType?.substringBefore(';') ?: "application/octet-stream"
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= limit && budget.addAndGet(-count.toLong()) >= 0)
                        output.write(buffer, 0, count)
                    }
                }
                WebResourceResponse(
                    mime,
                    "UTF-8",
                    200,
                    "OK",
                    mapOf("Access-Control-Allow-Origin" to corsOrigin),
                    output.toByteArray().inputStream(),
                )
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            WebResourceResponse("text/plain", "UTF-8", 503, "Unavailable", emptyMap(), "".byteInputStream())
        }
    }
}
