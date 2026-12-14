package com.swordfish.lemuroid.app.shared.support

import org.json.JSONObject
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class SupportPermanentRejectedException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message)

/** Submit only to the dedicated CARTDECK intake. Credentials and storage remain server-side. */
internal object SupportTicketTransport {
    // Configured SUP-06 intake endpoint. Only a validated receipt confirms delivery.
    private const val INTAKE_HOST = "cartdeck-support-intake.vercel.app"
    private const val INTAKE_PATH = "/api/support/intake"
    private const val INTAKE_ENDPOINT = "https://$INTAKE_HOST$INTAKE_PATH"
    private const val MAX_UPLOAD_BYTES = 4_000_000L
    private const val MAX_RECEIPT_BYTES = 4096
    val enabled: Boolean get() = INTAKE_ENDPOINT.isNotBlank()

    fun send(
        report: SupportReport,
        archive: File,
    ): String {
        check(enabled)
        val endpoint = checkedEndpoint()
        val length = archive.length()
        require(length in 1..MAX_UPLOAD_BYTES && archive.name == report.packageName)
        val connection = endpoint.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 30_000
            connection.doOutput = true
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/zip")
            connection.setRequestProperty("Idempotency-Key", report.id)
            connection.setFixedLengthStreamingMode(length)
            archive.inputStream().use { input ->
                connection.outputStream.use { output -> input.copyTo(output) }
            }
            val status = connection.responseCode
            if (status !in setOf(200, 201, 202)) {
                val detail = readBoundedError(connection)
                val summary = formatErrorDetail(status, detail)
                if (status in 400..499 && status != 429) {
                    throw SupportPermanentRejectedException(status, summary)
                }
                error(summary)
            }
            val receipt =
                connection.inputStream.use { input ->
                    val bytes = ByteArray(MAX_RECEIPT_BYTES + 1)
                    var size = 0
                    while (size < bytes.size) {
                        val read = input.read(bytes, size, bytes.size - size)
                        if (read <= 0) break
                        size += read
                    }
                    require(size in 1..MAX_RECEIPT_BYTES)
                    bytes.decodeToString(endIndex = size)
                }
            return validateReceipt(report.id, receipt)
        } finally {
            connection.disconnect()
        }
    }

    private fun readBoundedError(connection: HttpsURLConnection): String? =
        runCatching {
            connection.errorStream?.use { stream ->
                val bytes = ByteArray(MAX_RECEIPT_BYTES)
                var size = 0
                while (size < bytes.size) {
                    val read = stream.read(bytes, size, bytes.size - size)
                    if (read <= 0) break
                    size += read
                }
                if (size > 0) bytes.decodeToString(endIndex = size) else null
            }
        }.getOrNull()

    internal fun formatErrorDetail(
        status: Int,
        rawBody: String?,
    ): String {
        val code =
            rawBody?.let {
                runCatching {
                    val obj = JSONObject(it)
                    val err = obj.optString("error").trim()
                    val detail = obj.optString("detail").trim()
                    listOf(err, detail).filter { part -> part.isNotEmpty() }.joinToString(": ")
                }.getOrNull()
            }?.take(200)
        return if (!code.isNullOrBlank()) {
            "Support intake returned HTTP $status ($code)."
        } else {
            "Support intake returned HTTP $status."
        }
    }

    /** The production project alias is stable; never send to preview, redirect or studio hosts. */
    internal fun checkedEndpoint(endpoint: URL = URL(INTAKE_ENDPOINT)): URL {
        require(
            endpoint.protocol == "https" && endpoint.host == INTAKE_HOST &&
                endpoint.path == INTAKE_PATH && endpoint.port in setOf(-1, 443) &&
                endpoint.userInfo == null && endpoint.ref == null && endpoint.query == null,
        ) { "Invalid CARTDECK support intake endpoint." }
        return endpoint
    }

    internal fun validateReceipt(
        reportId: String,
        receipt: String,
    ): String {
        val response = JSONObject(receipt)
        check(response.optBoolean("accepted") && response.optString("reportId") == reportId)
        return response.getString("reference").also {
            require(it.matches(Regex("[A-Za-z0-9][A-Za-z0-9-]{2,63}")))
        }
    }
}
