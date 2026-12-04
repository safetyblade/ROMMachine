package com.swordfish.lemuroid.app.shared.support

import android.os.Build
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Immutable snapshot shared by preview, clipboard and package rendering. */
class SupportReport private constructor(private val data: JSONObject) {
    val id: String get() = data.getString("id")
    val createdAtMillis: Long get() = data.getLong("createdAtMillis")

    operator fun get(key: String): String = data.optString(key, NOT_CAPTURED)

    internal fun diagnosticValue(vararg keys: String): String {
        for (key in keys) {
            val structured = data.optString(key, "")
            if (structured.isNotBlank() && structured != NOT_CAPTURED) return structured
            val legacy = diagnosticField(this["diagnostic"], key)
            if (legacy != null && legacy != NOT_CAPTURED) return legacy
        }
        return NOT_CAPTURED
    }

    internal fun withReplyAddress(address: String): SupportReport {
        val valid = address.length <= 254 && android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()
        require(address.isBlank() || valid)
        return SupportReport(
            JSONObject(json).apply {
                if (address.isBlank()) remove("replyAddress") else put("replyAddress", address)
            },
        )
    }

    val screenshotDigest: String?
        get() = data.optString("screenshotSha256").takeIf { it.matches(Regex("[a-f0-9]{64}")) }

    internal fun withSourceDisc(match: GemDiscIdentity.Match?): SupportReport =
        SupportReport(
            JSONObject(json).apply {
                remove("sourceDiscId")
                val confidence =
                    when (match) {
                        is GemDiscIdentity.Match.Confirmed -> {
                            put("sourceDiscId", sanitise(match.disc.id).take(128))
                            "Verified source disc"
                        }
                        is GemDiscIdentity.Match.Review -> "Source disc needs review"
                        else -> "No verified source-disc match"
                    }
                put("sourceDiscConfidence", confidence)
            },
        )

    fun withScreenshot(digest: String?): SupportReport =
        SupportReport(
            JSONObject(json).apply {
                if (digest == null) {
                    remove("screenshot")
                    remove("screenshotSha256")
                } else {
                    put("screenshot", "screenshot.png")
                    put("screenshotSha256", digest)
                }
            },
        )

    val packageName: String get() = "CARTDECK-CD-$id.zip"
    val json: String get() = data.toString(2)

    val text: String
        get() =
            buildString {
                appendLine("CARTDECK SUPPORT REPORT")
                for (key in data.keys()) {
                    if (key != "diagnostic") appendLine("$key: ${data.optString(key, NOT_CAPTURED)}")
                }
                appendLine()
                append(data.getString("diagnostic"))
            }

    fun withPlayerDetails(
        description: String,
        category: String,
        frequency: String,
    ): SupportReport =
        SupportReport(
            JSONObject(json)
                .put("description", sanitise(description.take(2_000)))
                .put("category", sanitise(category.take(100)))
                .put("frequency", sanitise(frequency.take(40))),
        )

    companion object {
        const val NOT_CAPTURED = "NOT_CAPTURED"
        const val NOT_SUPPORTED = "NOT_SUPPORTED"
        const val UNKNOWN = "UNKNOWN"
        const val NOT_APPLICABLE = "NOT_APPLICABLE"

        fun create(
            source: String,
            category: String,
            diagnostic: String?,
            gameTitle: String? = null,
            system: String? = null,
            engine: String? = null,
            session: String? = null,
            serial: String? = null,
            mediaFormat: String? = null,
            launchStage: String? = null,
            cartridgeId: String? = null,
        ): SupportReport =
            SupportReport(
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("schemaVersion", 1)
                    .put("createdAtMillis", System.currentTimeMillis())
                    .put("createdAt", utcTimestamp())
                    .put("source", source)
                    .put("category", category)
                    .put("game", gameTitle?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("console", system?.take(100)?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("engine", engine?.take(200)?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("session", session ?: NOT_CAPTURED)
                    .put("discSerial", serial ?: NOT_CAPTURED)
                    .put("cartridgeId", cartridgeId?.takeIf { UUID_PATTERN.matches(it) } ?: NOT_CAPTURED)
                    .put("mediaFormat", mediaFormat?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("launchStage", launchStage?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("version", BuildConfig.VERSION_NAME)
                    .put("versionCode", BuildConfig.VERSION_CODE)
                    .put("buildRevision", BuildConfig.SUPPORT_SOURCE_REVISION)
                    .put("buildChannel", "${BuildConfig.FLAVOR}-${BuildConfig.BUILD_TYPE}")
                    .put("manufacturer", Build.MANUFACTURER ?: UNKNOWN)
                    .put("deviceModel", Build.MODEL ?: UNKNOWN)
                    .put("androidVersion", Build.VERSION.RELEASE ?: UNKNOWN)
                    .put("androidApi", Build.VERSION.SDK_INT)
                    .put("abis", Build.SUPPORTED_ABIS.joinToString())
                    .put("description", NOT_CAPTURED)
                    .put("frequency", NOT_CAPTURED)
                    .put("diagnostic", diagnostic?.let(::sanitise) ?: NOT_CAPTURED)
                    .apply {
                        val clean = diagnostic?.let(::sanitise).orEmpty()
                        evidenceKeys.forEach { key ->
                            diagnosticField(clean, key)?.let { put(key, it.take(512)) }
                        }
                    },
            )

        // Optional flat fields preserve schema-1 compatibility and server-side string redaction.
        private val evidenceKeys =
            setOf(
                "requestedEngine", "actualEngine", "selectedEngineVersion", "host", "host_build",
                "GL_VENDOR", "GL_RENDERER", "GL_VERSION", "renderer", "graphics",
                "lastVerifiedStage", "stage", "stageTime", "failure", "androidProcessExit",
                "startupRecovery", "saveWrite", "coreFrameCount", "lastCoreFrameAt", "mediaRoute",
                "presentedFrameCount", "lastNativeSampleAt", "nativeError", "nativeState", "frameProgress",
                "saveWriteAt", "saveScope", "sessionStarted", "pid", "nativePresentation", "runtimeReceipt",
            )

        private fun diagnosticField(
            diagnostic: String,
            key: String,
        ): String? =
            diagnostic.lineSequence().flatMap { it.split("; ").asSequence() }
                .firstNotNullOfOrNull { line ->
                    line.substringAfter('=', "").trim().takeIf {
                        line.substringBefore('=').trim() == key && it.isNotBlank()
                    }
                }

        private val UUID_PATTERN = Regex("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")

        private fun utcTimestamp(): String =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())

        internal fun parse(json: String): SupportReport {
            val values = JSONObject(json)
            require(values.getInt("schemaVersion") == 1)
            UUID.fromString(values.getString("id"))
            values.getLong("createdAtMillis")
            values.getString("diagnostic")
            return SupportReport(values)
        }

        private val privateData =
            Regex(
                """(?i)(?:https?|content|file|smb)://[^\s]+|(?:[a-z]:\\|(?<![\w/])/(?=[^\s/]+/))[^\s]+|""" +
                    """[\w.+-]+@[\w.-]+\.[a-z]{2,}|""" +
                    """\b(?:authorization|password|api[_ -]?key|access[_ -]?token|refresh[_ -]?token|token|bearer)""" +
                    """\b[\s:=]+[^\r\n;]+|""" +
                    """\b(?:gh[pousr]_|github_pat_|sk-)[A-Za-z0-9_-]+""",
            )

        internal fun sanitise(value: String): String =
            value.take(96_000)
                .replace(privateData, "[redacted]")
                .filter { !it.isISOControl() || it == '\n' || it == '\t' }
    }
}
