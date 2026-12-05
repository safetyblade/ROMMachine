package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.db.entity.Game
import java.io.File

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
                checkpoint.observe(fields = mapOf("audioReceipt" to receipt), expectedSession = session)
            }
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

    @JvmStatic
    fun selectedPackagedDosbox(context: Context) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context.applicationContext)
            val session = checkpoint.current()?.getProperty("session") ?: return
            checkpoint.observe(fields = mapOf("host" to "CARTDECK PC Libretro"), expectedSession = session)
            val file = File(context.applicationInfo.nativeLibraryDir, "libcartdeckpc_dosbox.so")
            Thread {
                val digest = LibretroEngineReport.sha256(file)
                checkpoint.observe(
                    fields = selectionFields("CARTDECK PC Libretro", null, digest, null),
                    expectedSession = session,
                )
            }.start()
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
        return SupportReport.create(
            source = "gameplay",
            category = "Game problem",
            diagnostic =
                buildString {
                    if (record != null) append(checkpoint.describe(record))
                    appendLine("requestedEngine=${record?.getProperty("requestedEngine") ?: requestedEngine}")
                    diagnostic?.let { appendLine(it) }
                },
            gameTitle = title,
            system = system,
            engine = record?.getProperty("actualEngine") ?: SupportReport.UNKNOWN,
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
        )
    }
}
