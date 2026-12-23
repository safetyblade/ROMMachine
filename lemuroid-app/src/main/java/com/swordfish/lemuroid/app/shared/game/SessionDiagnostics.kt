package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** Shared Java/Kotlin entrypoint. Host milestones are not evidence of guest execution. */
object SessionDiagnostics {
    @JvmStatic
    fun stage(
        context: Context,
        stage: String,
        runtimeReceipt: String?,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val session = checkpoint.current()?.getProperty("session") ?: return
            val fields = mutableMapOf("lastNativeSampleAt" to System.currentTimeMillis().toString())
            runtimeReceipt?.let { fields["runtimeReceipt"] = it }
            checkpoint.observe(stage, fields, session)
        }
    }

    @JvmStatic
    fun hostFailure(
        context: Context,
        code: String,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val session = checkpoint.current()?.getProperty("session") ?: return
            checkpoint.observe(
                fields =
                    NativeRuntimeEvidence.hostFailure(code) +
                        mapOf("lastNativeSampleAt" to System.currentTimeMillis().toString()),
                expectedSession = session,
            )
        }
    }

    @JvmStatic
    fun shutdown(
        context: Context,
        intent: String,
    ) {
        runCatching { GameSessionCheckpoint(context).shutdown(intent) }
    }

    /** Host-side gain request, not proof of the actual acoustic output or route. */
    internal fun audio(
        context: Context,
        percent: Int,
        acknowledged: Boolean?,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val record = checkpoint.current() ?: return
            val session = record.getProperty("session") ?: return
            val receipt = "host_audio_gain=$percent | gain_ack=${acknowledged ?: "NOT_CAPTURED"} | route=NOT_CAPTURED"
            if (record.getProperty("audioReceipt") != receipt) {
                // HS-2: the mediaRoute evidence key itself carries the sentinel until the
                // HS-5 audio-route observation replaces it with an observed route.
                checkpoint.observe(
                    fields =
                        mapOf(
                            "audioReceipt" to receipt,
                            "mediaRoute" to SupportReport.NOT_CAPTURED,
                        ),
                    expectedSession = session,
                )
            }
            // HS-5: every audio apply also refreshes the observed output route.
            audioRoute(context)
        }
    }

    /**
     * HS-5: observe the audio output route Android is actually using and record it in the
     * existing mediaRoute evidence key. The device-type mapping mirrors PREP-02's
     * AudioRouteObservation (same package, prep-02 branch); when the lanes merge, that
     * object becomes the single mapping source and this local copy is retired. Until an
     * observation happens, HS-2's NOT_CAPTURED sentinel stands — never a guessed route.
     */
    internal fun audioRoute(context: Context) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val record = checkpoint.current() ?: return
            val session = record.getProperty("session") ?: return
            val audioManager = context.getSystemService(android.media.AudioManager::class.java) ?: return
            val types =
                audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
            val route = AudioRouteLabels.observe(types)
            if (record.getProperty("mediaRoute") != route) {
                checkpoint.observe(fields = mapOf("mediaRoute" to route), expectedSession = session)
            }
        }
    }

    /** Device-type labels shared in shape with PREP-02 AudioRouteObservation.observe(). */
    private object AudioRouteLabels {
        private val labels =
            mapOf(
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "SPEAKER",
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET to "WIRED_HEADSET",
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "WIRED_HEADPHONES",
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "BLUETOOTH",
                android.media.AudioDeviceInfo.TYPE_HDMI to "HDMI",
                android.media.AudioDeviceInfo.TYPE_USB_DEVICE to "USB",
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET to "USB",
                android.media.AudioDeviceInfo.TYPE_HEARING_AID to "HEARING_AID",
                android.media.AudioDeviceInfo.TYPE_BLE_HEADSET to "BLUETOOTH_LE",
                android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER to "BLUETOOTH_LE",
            )

        fun observe(activeOutputTypes: List<Int>): String {
            if (activeOutputTypes.isEmpty()) return SupportReport.NOT_CAPTURED
            val mapped = activeOutputTypes.mapNotNull { labels[it] }
            if (mapped.isEmpty()) return SupportReport.NOT_CAPTURED
            return mapped.firstOrNull { it != "SPEAKER" } ?: "SPEAKER"
        }
    }

    @JvmStatic
    fun configuredSettings(
        context: Context,
        receipt: String,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val session = checkpoint.current()?.getProperty("session") ?: return
            checkpoint.observe(fields = mapOf("settingsReceipt" to receipt), expectedSession = session)
        }
    }

    /** Persist verified selection, not proof that the guest has executed. No paths or raw manifest. */
    @JvmStatic
    fun selectedEngine(
        context: Context,
        host: String,
        version: String?,
        checksum: String?,
        hostBuild: String?,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val session = checkpoint.current()?.getProperty("session") ?: return
            checkpoint.observe(fields = selectionFields(host, version, checksum, hostBuild), expectedSession = session)
        }
    }

    internal fun selectionFields(
        host: String,
        version: String?,
        checksum: String?,
        hostBuild: String?,
    ): Map<String, String> =
        mapOf(
            "host" to host,
            "selectedEngineVersion" to (version?.takeIf { it.isNotBlank() } ?: SupportReport.NOT_CAPTURED),
            "selectedEngineSHA256" to
                (checksum?.takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) } ?: SupportReport.NOT_CAPTURED),
            "hostBuild" to (hostBuild?.takeIf { it.isNotBlank() } ?: SupportReport.NOT_CAPTURED),
        )

    /** The requested engine is reportable even before native initialization; never invent an observation. */
    private fun capturedEngine(value: String?): String? =
        value?.trim()?.takeIf {
            it.isNotBlank() &&
                it !in setOf(SupportReport.UNKNOWN, SupportReport.NOT_CAPTURED, SupportReport.NOT_APPLICABLE) &&
                !it.equals("Engine unavailable", ignoreCase = true)
        }

    fun report(
        context: Context,
        title: String,
        system: String,
        requestedEngine: String,
        diagnostic: String? = null,
        game: Game? = null,
    ): SupportReport {
        val checkpoint = GameSessionCheckpoint(context)
        val record =
            checkpoint.current()?.takeIf {
                game == null || it.getProperty("cartridgeId") == game.cartridgeId
            }
        val requested = capturedEngine(record?.getProperty("requestedEngine")) ?: capturedEngine(requestedEngine)
        val observed = capturedEngine(record?.getProperty("actualEngine"))
        return SupportReport.create(
            source = "gameplay",
            category = "Game problem",
            diagnostic =
                buildString {
                    appendLine("requestedEngine=${requested ?: SupportReport.NOT_CAPTURED}")
                    if (record != null) CompanionObservation.latest?.let { appendLine("CARTLINK ${it.describe()}") }
                    if (record != null) append(checkpoint.describe(record))
                    diagnostic?.let { appendLine(it) }
                },
            gameTitle = title,
            system = system,
            engine = observed ?: requested ?: SupportReport.UNKNOWN,
            session = record?.getProperty("session"),
            cartridgeId = game?.cartridgeId ?: record?.getProperty("cartridgeId"),
            mediaFormat = record?.getProperty("mediaFormat"),
            launchStage = record?.getProperty("stage"),
            processName = record?.getProperty("process"),
            selectedEngineSHA256 = record?.getProperty("selectedEngineSHA256"),
            host = record?.getProperty("host"),
            hostBuild = record?.getProperty("hostBuild"),
            saveScope = record?.getProperty("saveScope"),
            saveWriteAt = record?.getProperty("saveWriteAt"),
            exitMatchStatus = if (record != null) SupportReport.NOT_APPLICABLE else SupportReport.NOT_CAPTURED,
            captureUnavailableReason = if (game != null && record == null) "SESSION_CHECKPOINT_UNAVAILABLE" else null,
        )
    }

    /**
     * Build a truthful SupportReport for a launch failure, setup failure, or recovery screen,
     * preserving available game, console, engine, stage, and failure evidence while marking
     * uncaptured fields explicitly rather than fabricating telemetry.
     */
    fun failureReport(
        context: Context,
        title: String,
        system: String,
        requestedEngine: String,
        failureReason: String,
        launchStage: String? = null,
        diagnostic: String? = null,
        game: Game? = null,
        mediaFormat: String? = null,
    ): SupportReport {
        val checkpoint = GameSessionCheckpoint(context)
        val record =
            checkpoint.current()?.takeIf {
                game == null || it.getProperty("cartridgeId") == game.cartridgeId
            }
        val cleanEngine =
            capturedEngine(record?.getProperty("requestedEngine"))
                ?: capturedEngine(requestedEngine)
                ?: SupportReport.NOT_CAPTURED
        val observed = capturedEngine(record?.getProperty("actualEngine"))
        val resolvedStage =
            launchStage?.takeIf { it.isNotBlank() }
                ?: record?.getProperty("stage")
                ?: "FAILURE"
        return SupportReport.create(
            source = "recovery",
            category = "Game launch failure",
            diagnostic =
                buildString {
                    appendLine("requestedEngine=$cleanEngine")
                    if (record != null) CompanionObservation.latest?.let { appendLine("CARTLINK ${it.describe()}") }
                    if (record != null) append(checkpoint.describe(record))
                    appendLine("failureReason=$failureReason")
                    appendLine("launchStage=$resolvedStage")
                    if (!diagnostic.isNullOrBlank()) {
                        appendLine(diagnostic)
                    } else {
                        appendLine("nativeDiagnostics=${SupportReport.NOT_CAPTURED}")
                    }
                },
            gameTitle = title.ifBlank { game?.displayName() ?: system },
            system = system,
            engine = observed ?: cleanEngine,
            session = record?.getProperty("session"),
            cartridgeId = game?.cartridgeId ?: record?.getProperty("cartridgeId"),
            mediaFormat = mediaFormat ?: record?.getProperty("mediaFormat"),
            launchStage = resolvedStage,
            processName = record?.getProperty("process"),
            selectedEngineSHA256 = record?.getProperty("selectedEngineSHA256"),
            host = record?.getProperty("host"),
            hostBuild = record?.getProperty("hostBuild"),
            saveScope = record?.getProperty("saveScope"),
            saveWriteAt = record?.getProperty("saveWriteAt"),
            exitMatchStatus = SupportReport.NOT_APPLICABLE,
            captureUnavailableReason = if (game != null && record == null) "SESSION_CHECKPOINT_UNAVAILABLE" else null,
        )
    }

    /**
     * Persists a failure SupportReport into SupportReportStore so the player can still submit
     * it after returning to Shelf or if the isolated engine process terminates.
     */
    fun persistFailureReport(
        context: Context,
        report: SupportReport,
    ): SupportReport {
        runCatching {
            com.swordfish.lemuroid.app.shared.support.SupportReportStore(context.applicationContext).save(report)
        }
        return report
    }
}
