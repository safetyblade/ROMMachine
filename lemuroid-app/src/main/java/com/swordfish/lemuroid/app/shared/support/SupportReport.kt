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
class SupportReport private constructor(
    private val data: JSONObject,
) {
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

    /** Structured process-exit evidence; every field keeps the NOT_CAPTURED default when unobserved. */
    data class AndroidExitStatus(
        val reason: String = NOT_CAPTURED,
        val status: String = NOT_CAPTURED,
        val pid: String = NOT_CAPTURED,
        val timestamp: String = NOT_CAPTURED,
        val shutdownIntent: String = NOT_CAPTURED,
    )

    /**
     * Typed view of flat exit fields. Historical reports retain their original schema and
     * may have only legacy evidence; absence never proves a successful shutdown.
     */
    val androidExitStatus: AndroidExitStatus
        get() {
            if (data.optInt("diagnosticSchemaVersion", 1) == DIAGNOSTIC_SCHEMA_VERSION) {
                return AndroidExitStatus(
                    reason = this["androidExitReason"],
                    status = this["androidExitCode"],
                    pid = this["androidExitPid"],
                    timestamp = this["androidExitTimestamp"],
                    shutdownIntent = this["androidShutdownIntent"],
                )
            }

            fun captured(name: String): String? = firstCapturedOrNull(data.optString(name, ""))
            val legacyExit = this["androidProcessExit"]
            val legacyReason =
                legacyExit.substringAfter("reason=", "").takeIf { it.isNotBlank() }
                    ?: legacyExit.takeIf { it != NOT_CAPTURED }
            return AndroidExitStatus(
                reason = captured("androidExitReason") ?: legacyReason ?: NOT_CAPTURED,
                status = captured("androidExitCode") ?: diagnosticField(this["diagnostic"], "status") ?: NOT_CAPTURED,
                pid = captured("androidExitPid") ?: this["pid"].takeIf { it != NOT_CAPTURED } ?: NOT_CAPTURED,
                timestamp =
                    captured("androidExitTimestamp") ?: diagnosticField(this["diagnostic"], "timestamp")
                        ?: NOT_CAPTURED,
                shutdownIntent =
                    captured("androidShutdownIntent") ?: diagnosticField(this["diagnostic"], "shutdownIntent")
                        ?: NOT_CAPTURED,
            )
        }

    /** One durable recovery report per game session; manual reports retain random IDs. */
    internal fun withRecoveryIdentity(session: String?): SupportReport {
        if (session.isNullOrBlank() || !UUID_PATTERN.matches(session)) return this
        val stableId = UUID.nameUUIDFromBytes("cartdeck-recovery:$session".toByteArray()).toString()
        return SupportReport(JSONObject(json).put("id", stableId))
    }

    internal fun withReplyAddress(address: String): SupportReport {
        val valid =
            address.length <= 254 &&
                android.util.Patterns.EMAIL_ADDRESS
                    .matcher(address)
                    .matches()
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
                .put("description", sanitise(description).take(2_000).ifBlank { NOT_CAPTURED })
                .put("category", sanitise(category.take(100)).ifBlank { NOT_CAPTURED })
                .put("frequency", sanitise(frequency.take(40)).ifBlank { NOT_CAPTURED }),
        )

    companion object {
        const val NOT_CAPTURED = "NOT_CAPTURED"
        const val NOT_SUPPORTED = "NOT_SUPPORTED"
        const val UNKNOWN = "UNKNOWN"
        const val NOT_APPLICABLE = "NOT_APPLICABLE"

        /** Version of the SUP-DIAG-01 diagnostic payload; the report envelope stays at schemaVersion 1. */
        const val DIAGNOSTIC_SCHEMA_VERSION = 2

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
            processName: String? = null,
            selectedEngineSHA256: String? = null,
            host: String? = null,
            hostBuild: String? = null,
            exitMatchStatus: String? = null,
            saveScope: String? = null,
            saveWriteAt: String? = null,
            captureUnavailableReason: String? = null,
            androidExitStatus: AndroidExitStatus? = null,
        ): SupportReport {
            val cleanDiagnostic = diagnostic?.let(::sanitise).orEmpty()
            val guestDisc =
                if (system == "psp") {
                    Regex(
                        """(?m)^psp_guest_save=v[34] disc=([A-Z]{4}[0-9]{5})(?: |$)""",
                    ).find(cleanDiagnostic)?.groupValues?.get(1)
                } else {
                    null
                }
            val data =
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("schemaVersion", 1)
                    .put("diagnosticSchemaVersion", DIAGNOSTIC_SCHEMA_VERSION)
                    .put("createdAtMillis", System.currentTimeMillis())
                    .put("createdAt", utcTimestamp())
                    .put("source", sanitise(source).take(100))
                    .put("category", sanitise(category).take(100))
                    .put("game", firstCaptured(gameTitle))
                    .put("console", system?.take(100)?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("engine", engine?.take(200)?.let(::sanitise) ?: NOT_CAPTURED)
                    .put("session", firstCaptured(session))
                    .put("discSerial", firstCaptured(serial, guestDisc))
                    .put("cartridgeId", cartridgeId?.takeIf { UUID_PATTERN.matches(it) } ?: NOT_CAPTURED)
                    .put(
                        "mediaFormat",
                        mediaFormat?.let(::sanitise)?.take(512)?.ifBlank { NOT_CAPTURED } ?: NOT_CAPTURED,
                    )
                    .put(
                        "launchStage",
                        launchStage?.let(::sanitise)?.take(512)?.ifBlank { NOT_CAPTURED } ?: NOT_CAPTURED,
                    )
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
                    .put("diagnostic", cleanDiagnostic.takeIf { it.isNotBlank() } ?: NOT_CAPTURED)
                    .apply {
                        evidenceKeys.forEach { key ->
                            diagnosticField(cleanDiagnostic, key)?.let { put(key, it.take(512)) }
                        }
                    }
            // SUP-DIAG-01 P0 fields: explicit parameters win, diagnostic evidence is the
            // fallback, and anything unobserved is emitted as NOT_CAPTURED, never omitted.
            data.put(
                "processName",
                firstCaptured(
                    processName,
                    diagnosticField(cleanDiagnostic, "processName"),
                    diagnosticField(cleanDiagnostic, "process"),
                ),
            )
            data.put(
                "selectedEngineSHA256",
                firstCaptured(selectedEngineSHA256, diagnosticField(cleanDiagnostic, "selectedEngineSHA256"))
                    .takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) } ?: NOT_CAPTURED,
            )
            data.put("host", firstCaptured(host, diagnosticField(cleanDiagnostic, "host")))
            data.put(
                "hostBuild",
                firstCaptured(
                    hostBuild,
                    diagnosticField(cleanDiagnostic, "host_build"),
                    diagnosticField(cleanDiagnostic, "hostBuild"),
                ),
            )
            data.put(
                "exitMatchStatus",
                firstCaptured(exitMatchStatus, diagnosticField(cleanDiagnostic, "exitMatchStatus")),
            )
            data.put("saveScope", firstCaptured(saveScope, diagnosticField(cleanDiagnostic, "saveScope")))
            data.put("saveWriteAt", firstCaptured(saveWriteAt, diagnosticField(cleanDiagnostic, "saveWriteAt")))
            data.put("captureUnavailableReason", captureReason(source, cleanDiagnostic, data, captureUnavailableReason))
            val exit = androidExitEvidence(cleanDiagnostic, androidExitStatus)
            data.put("androidExitReason", exit.reason)
            data.put("androidExitCode", exit.status)
            data.put("androidExitPid", exit.pid)
            data.put("androidExitTimestamp", exit.timestamp)
            data.put("androidShutdownIntent", exit.shutdownIntent)
            return SupportReport(data)
        }

        /**
         * A failure-recovery report that never captured engine, failure signature or last
         * verified stage must say so: the absence gets a reason instead of staying silent
         * (the CD-HQ6K28G3AK gap). An explicitly supplied reason always wins.
         */
        private fun captureReason(
            source: String,
            cleanDiagnostic: String,
            data: JSONObject,
            supplied: String?,
        ): String {
            firstCapturedOrNull(supplied, diagnosticField(cleanDiagnostic, "captureUnavailableReason"))?.let {
                return it
            }
            if (source != "failure recovery") return NOT_CAPTURED
            val missing =
                buildList {
                    val engine = data.optString("engine", NOT_CAPTURED)
                    if (engine.isBlank() || engine == NOT_CAPTURED) add("engine=$NOT_CAPTURED")
                    if (firstCapturedOrNull(diagnosticField(cleanDiagnostic, "failure")) == null) {
                        add("failure=$NOT_CAPTURED")
                    }
                    val stage =
                        firstCapturedOrNull(
                            data.optString("launchStage", ""),
                            diagnosticField(cleanDiagnostic, "lastVerifiedStage"),
                            diagnosticField(cleanDiagnostic, "stage"),
                        )
                    if (stage == null || stage == NOT_CAPTURED) add("lastVerifiedStage=$NOT_CAPTURED")
                    // HS-3: missing graphics/native-error evidence is named too, so a
                    // failure report says when those are the gaps that matter.
                    if (firstCapturedOrNull(diagnosticField(cleanDiagnostic, "graphicsDriver")) == null) {
                        add("graphicsDriver=$NOT_CAPTURED")
                    }
                    if (firstCapturedOrNull(diagnosticField(cleanDiagnostic, "nativeError")) == null) {
                        add("nativeError=$NOT_CAPTURED")
                    }
                }
            return missing.takeIf { it.isNotEmpty() }?.joinToString("; ") ?: NOT_CAPTURED
        }

        /**
         * Correlates the legacy flat androidProcessExit evidence (reason, plus the process
         * line's pid and the exit timestamp) into the structured P0 object. shutdownIntent
         * separates an intentional Process.killProcess shutdown from a crash exit.
         */
        private fun androidExitEvidence(
            cleanDiagnostic: String,
            supplied: AndroidExitStatus?,
        ): AndroidExitStatus {
            if (supplied != null) {
                // A typed snapshot is authoritative, including unavailable fields.
                return AndroidExitStatus(
                    firstCaptured(supplied.reason),
                    firstCaptured(supplied.status),
                    firstCaptured(supplied.pid),
                    firstCaptured(supplied.timestamp),
                    firstCaptured(supplied.shutdownIntent),
                )
            }

            fun suppliedField(value: String?): String? = value?.takeIf { it.isNotBlank() && it != NOT_CAPTURED }
            val legacyReason =
                diagnosticField(cleanDiagnostic, "androidProcessExit")?.let { raw ->
                    raw.substringAfter("reason=", "").takeIf { it.isNotBlank() } ?: raw
                }
            return AndroidExitStatus(
                reason = firstCaptured(suppliedField(supplied?.reason), legacyReason),
                status = firstCaptured(suppliedField(supplied?.status), diagnosticField(cleanDiagnostic, "status")),
                pid = firstCaptured(suppliedField(supplied?.pid), diagnosticField(cleanDiagnostic, "pid")),
                timestamp =
                    firstCaptured(
                        suppliedField(supplied?.timestamp),
                        diagnosticField(cleanDiagnostic, "timestamp"),
                    ),
                shutdownIntent =
                    firstCaptured(
                        suppliedField(supplied?.shutdownIntent),
                        diagnosticField(cleanDiagnostic, "shutdownIntent"),
                    ),
            )
        }

        private fun firstCaptured(vararg values: String?): String = firstCapturedOrNull(*values) ?: NOT_CAPTURED

        private fun firstCapturedOrNull(vararg values: String?): String? =
            values.firstNotNullOfOrNull { value ->
                value?.let(::sanitise)?.take(512)?.takeIf { it.isNotBlank() && it != NOT_CAPTURED }
            }

        // Optional flat fields preserve schema-1 compatibility and server-side string redaction.
        private val evidenceKeys =
            setOf(
                "requestedEngine",
                "actualEngine",
                "selectedEngineVersion",
                "selectedEngineSHA256",
                "host",
                "host_build",
                "processName",
                "exitMatchStatus",
                "captureUnavailableReason",
                "GL_VENDOR",
                "GL_RENDERER",
                "GL_VERSION",
                "renderer",
                "graphics",
                "lastVerifiedStage",
                "stage",
                "stageTime",
                "failure",
                "androidProcessExit",
                "startupRecovery",
                "saveWrite",
                "coreFrameCount",
                "lastCoreFrameAt",
                "mediaRoute",
                "presentedFrameCount",
                "lastNativeSampleAt",
                "nativeError",
                "nativeState",
                "frameProgress",
                "saveWriteAt",
                "saveScope",
                "sessionStarted",
                "pid",
                "nativePresentation",
                "runtimeReceipt",
                "pipeline_ab_active",
                "pipeline_ab_launch_option",
                "vulkan_async_skip_draws",
                "diagnosticTail",
                "graphicsDriver",
            )

        private val numericKeys =
            setOf("schemaVersion", "diagnosticSchemaVersion", "createdAtMillis", "versionCode", "androidApi")

        private val reportTextKeys =
            evidenceKeys +
                setOf(
                    "id",
                    "createdAt",
                    "source",
                    "category",
                    "description",
                    "frequency",
                    "game",
                    "console",
                    "engine",
                    "session",
                    "discSerial",
                    "cartridgeId",
                    "mediaFormat",
                    "launchStage",
                    "version",
                    "buildRevision",
                    "buildChannel",
                    "manufacturer",
                    "deviceModel",
                    "androidVersion",
                    "abis",
                    "diagnostic",
                    "replyAddress",
                    "screenshot",
                    "screenshotSha256",
                    "sourceDiscId",
                    "sourceDiscConfidence",
                    "hostBuild",
                    "androidExitReason",
                    "androidExitCode",
                    "androidExitPid",
                    "androidExitTimestamp",
                    "androidShutdownIntent",
                )

        private val diagnosticV2Required =
            setOf(
                "processName",
                "selectedEngineSHA256",
                "host",
                "hostBuild",
                "exitMatchStatus",
                "saveScope",
                "saveWriteAt",
                "captureUnavailableReason",
                "androidExitReason",
                "androidExitCode",
                "androidExitPid",
                "androidExitTimestamp",
                "androidShutdownIntent",
            )

        private val redactionExempt =
            setOf("id", "createdAt", "replyAddress", "screenshot", "screenshotSha256")

        private fun diagnosticField(
            diagnostic: String,
            key: String,
        ): String? =
            diagnostic
                .lineSequence()
                .flatMap { it.split("; ").asSequence() }
                .firstNotNullOfOrNull { line ->
                    line.substringAfter('=', "").trim().takeIf {
                        line.substringBefore('=').trim() == key && it.isNotBlank()
                    }
                }

        private val UUID_PATTERN = Regex("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")

        private fun utcTimestamp(): String =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
                .apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(Date())

        internal fun parse(json: String): SupportReport {
            val values = JSONObject(json)
            // The SUP-DIAG-01 fields are optional on read: schema-1 reports stored before
            // they existed still parse, and their accessors report NOT_CAPTURED defaults.
            require(values.getInt("schemaVersion") == 1)
            UUID.fromString(values.getString("id"))
            values.getLong("createdAtMillis")
            values.getString("diagnostic")
            val rawVersion = values.opt("diagnosticSchemaVersion") ?: 1
            require(rawVersion is Int || rawVersion is Long)
            val version = (rawVersion as Number).toLong()
            require(version == 1L || version == DIAGNOSTIC_SCHEMA_VERSION.toLong())
            // Migrate the draft-only nested representation without relabelling historical evidence.
            val legacyExit = values.optJSONObject("androidExitStatus")
            if (version == 1L && legacyExit != null) {
                val fields =
                    mapOf(
                        "reason" to "androidExitReason",
                        "status" to "androidExitCode",
                        "pid" to "androidExitPid",
                        "timestamp" to "androidExitTimestamp",
                        "shutdownIntent" to "androidShutdownIntent",
                    )
                fields.forEach { (old, new) ->
                    values.put(
                        new,
                        firstCaptured(values.opt(new) as? String, legacyExit.opt(old) as? String),
                    )
                }
                values.remove("androidExitStatus")
            }
            // Existing queued reports use the same flat contract. Never export objects or arrays.
            val keys = values.keys().asSequence().toList()
            keys.forEach { key ->
                val value = values.opt(key)
                when {
                    key in numericKeys -> require(value is Int || value is Long)
                    key in reportTextKeys -> {
                        require(value is String)
                        if (key !in redactionExempt) values.put(key, sanitise(value))
                    }
                    version == 1L -> values.remove(key)
                    else -> error("Unexpected diagnostic report field")
                }
            }
            if (version == DIAGNOSTIC_SCHEMA_VERSION.toLong()) {
                require(diagnosticV2Required.all { values.opt(it) is String && values.getString(it).isNotBlank() })
            }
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
            value
                .take(96_000)
                .replace(privateData, "[redacted]")
                .filter { !it.isISOControl() || it == '\n' || it == '\t' }
    }
}
