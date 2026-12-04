package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import java.io.File
import java.util.Properties
import java.util.UUID

/** Extends the native journal to every private game process, including the shared Libretro and PC hosts. */
internal class GameSessionCheckpoint(private val context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "game-session.properties"))
    private val pendingDirectory = File(context.noBackupFilesDir, "game-session-pending")

    fun begin(
        game: Game,
        target: Intent,
        requestedEngine: String?,
    ) {
        val component = target.component ?: return
        val process = context.packageManager.getActivityInfo(component, 0).processName
        if (process == context.packageName || !process.startsWith("${context.packageName}:")) return
        read()?.let { previous ->
            val session = previous.getProperty("session")
            pendingFile(session)?.let { pending ->
                check(pendingDirectory.isDirectory || pendingDirectory.mkdirs())
                write(previous, pending)
            }
        }
        write(
            Properties().apply {
                setProperty("session", UUID.randomUUID().toString())
                setProperty("component", component.className)
                setProperty("process", process)
                setProperty("visibility", "FOREGROUND")
                setProperty("started", System.currentTimeMillis().toString())
                setProperty("title", SupportReport.sanitise(game.displayName().take(160)))
                setProperty("system", game.systemId)
                setProperty("stage", "REQUESTED")
                setProperty("stageTime", System.currentTimeMillis().toString())
                setProperty(
                    "mediaFormat",
                    game.fileName.substringAfterLast('.', "").takeIf {
                        it.matches(Regex("[A-Za-z0-9]{1,12}"))
                    } ?: SupportReport.UNKNOWN,
                )
                setProperty("cartridgeId", game.cartridgeId)
                target.getStringExtra("cartdeck.gemOrigin")?.takeIf { it in setOf("pick", "wildcard") }?.let {
                    setProperty("gemOrigin", it)
                }
                if (!PlayerProfile.MULTI_PLAYER_ENABLED) {
                    runCatching { GemRatingLocalStore.open(context).session.profileId }.getOrNull()?.let {
                        setProperty("statsPlayer", it)
                    }
                }
                requestedEngine?.let { setProperty("requestedEngine", it.take(100)) }
            },
        )
    }

    fun bindProcess() {
        val record = read() ?: return
        val pid = Process.myPid()
        val process =
            if (Build.VERSION.SDK_INT >= 28) {
                Application.getProcessName()
            } else {
                context.getSystemService(ActivityManager::class.java).runningAppProcesses
                    ?.firstOrNull { it.pid == pid }?.processName
            }
        if (process == record.getProperty("process") && record.getProperty("pid") == null) {
            write(
                record.apply {
                    setProperty("pid", pid.toString())
                    setProperty("stage", "PROCESS_BOUND")
                    setProperty("stageTime", System.currentTimeMillis().toString())
                },
            )
            if (Build.VERSION.SDK_INT >= 30) {
                record.getProperty("session")?.let { session ->
                    runCatching {
                        context.getSystemService(ActivityManager::class.java)
                            .setProcessStateSummary(SessionExitEvidence.summary(session))
                    }
                }
            }
        }
    }

    /** Only the bound private process may advance its own record. Never persist raw paths. */
    fun observe(
        stage: String? = null,
        fields: Map<String, String> = emptyMap(),
        expectedSession: String? = null,
    ) = synchronized(writerLock) {
        val record = read() ?: return@synchronized
        if (record.getProperty("pid") != Process.myPid().toString()) return@synchronized
        if (expectedSession != null && record.getProperty("session") != expectedSession) return@synchronized
        if (stage != null && stage != record.getProperty("stage")) {
            record.setProperty("stage", stage)
            record.setProperty("stageTime", System.currentTimeMillis().toString())
        }
        fields.filterKeys { it in evidenceKeys || it in receiptKeys }.forEach { (key, value) ->
            val safe =
                SupportReport.sanitise(value).take(512)
                    .replace('\n', ' ').replace('\r', ' ').replace(';', '|')
            record.setProperty(key, safe)
        }
        runCatching { write(record) }
        Unit
    }

    fun lifecycle(
        component: String,
        foreground: Boolean,
    ) = synchronized(writerLock) {
        val record = current() ?: return@synchronized
        if (record.getProperty("component") != component) return@synchronized
        record.setProperty("visibility", if (foreground) "FOREGROUND" else "BACKGROUND")
        runCatching { write(record) }
        Unit
    }

    fun shutdown(intent: String) =
        synchronized(writerLock) {
            val record = current() ?: return@synchronized
            if (record.getProperty("shutdownIntent") == null) {
                record.setProperty("shutdownIntent", intent)
                runCatching { write(record) }
            }
            Unit
        }

    fun isLive(record: Properties): Boolean {
        val pid = record.getProperty("pid")?.toIntOrNull() ?: return false
        val process = record.getProperty("process") ?: return false
        return runCatching {
            context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().any {
                it.pid == pid && it.uid == Process.myUid() && it.processName == process
            }
        }.getOrDefault(false)
    }

    fun disposition(
        record: Properties,
        confirmedFailure: Boolean,
    ): SessionExitEvidence.Disposition {
        val pid = record.getProperty("pid")?.toIntOrNull() ?: 0
        val started = record.getProperty("started")?.toLongOrNull() ?: 0
        val process = record.getProperty("process").orEmpty()
        val reason =
            if (Build.VERSION.SDK_INT >= 30) {
                SessionExitEvidence.find(context, process, pid, started, record.getProperty("session"))?.reason
            } else {
                null
            }
        return SessionExitEvidence.disposition(
            reason,
            confirmedFailure,
            record.getProperty("shutdownIntent"),
            record.getProperty("visibility") == "BACKGROUND",
        )
    }

    fun read(): Properties? = read(file)

    fun pending(): List<Properties> =
        (
            listOfNotNull(read()) +
                pendingDirectory.listFiles().orEmpty().mapNotNull { path ->
                    val id = path.name.removeSuffix(".properties")
                    pendingFile(id)?.takeIf { it.baseFile == path }?.let(::read)
                        ?.takeIf { it.getProperty("session") == id }
                }
        ).distinctBy { it.getProperty("session") }

    private fun pendingFile(session: String?): AtomicFile? {
        val valid = session?.takeIf { runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false) }
        return valid?.let { AtomicFile(File(pendingDirectory, "$it.properties")) }
    }

    private fun read(source: AtomicFile): Properties? =
        runCatching { source.openRead().use { Properties().apply { load(it) } } }.getOrNull()

    /** Only the bound private game process can supply a live session snapshot. */
    fun current(): Properties? = read()?.takeIf { it.getProperty("pid") == Process.myPid().toString() }

    fun describe(record: Properties): String =
        buildString {
            appendLine("requestedEngine=${record.getProperty("requestedEngine", SupportReport.NOT_CAPTURED)}")
            appendLine("lastVerifiedStage=${record.getProperty("stage", SupportReport.NOT_CAPTURED)}")
            appendLine("stageTime=${record.getProperty("stageTime", SupportReport.NOT_CAPTURED)}")
            appendLine("sessionStarted=${record.getProperty("started", SupportReport.NOT_CAPTURED)}")
            appendLine("processName=${record.getProperty("process", SupportReport.NOT_CAPTURED)}")
            appendLine("pid=${record.getProperty("pid", SupportReport.NOT_CAPTURED)}")
            appendEvidence(record)
            if (record.getProperty("saveWrite") == null) appendLine("saveWrite=${SupportReport.UNKNOWN}")
        }

    private fun StringBuilder.appendEvidence(record: Properties) {
        evidenceKeys.filterNot { it == "diagnosticTail" }.forEach { key ->
            val value = record.getProperty(key) ?: SupportReport.NOT_CAPTURED.takeIf { key in runtimeKeys }
            value?.let { appendLine("$key=$it") }
        }
        val tail =
            listOfNotNull(
                record.getProperty("audioReceipt")?.take(120),
                record.getProperty("settingsReceipt")?.take(120),
                record.getProperty("diagnosticTail")?.take(250),
            ).joinToString(" | ")
        appendLine("diagnosticTail=${tail.ifBlank { SupportReport.NOT_CAPTURED }}")
    }

    fun clear(session: String? = null) {
        if (session == null || read()?.getProperty("session") == session) file.delete()
        pendingFile(session)?.delete()
    }

    fun failure(
        record: Properties,
        details: String?,
        restart: Boolean,
        confirmedFailure: Boolean,
    ): SupportReport? {
        val process = record.getProperty("process") ?: return null
        val pid = record.getProperty("pid")?.toIntOrNull() ?: 0
        val started = record.getProperty("started")?.toLongOrNull() ?: return null
        val exit =
            if (Build.VERSION.SDK_INT >= 30) {
                SessionExitEvidence.find(context, process, pid, started, record.getProperty("session"))
            } else {
                null
            }
        val exitReason = if (Build.VERSION.SDK_INT >= 30) exit?.reason else null
        val disposition =
            SessionExitEvidence.disposition(
                exitReason,
                confirmedFailure,
                record.getProperty("shutdownIntent"),
                record.getProperty("visibility") == "BACKGROUND",
            )
        if (disposition != SessionExitEvidence.Disposition.FAILURE) return null
        val stoppedResponding = exitReason == ApplicationExitInfo.REASON_ANR
        val exitDetails = if (Build.VERSION.SDK_INT >= 30) exit?.let(SessionExitEvidence::render) else null
        return SupportReport.create(
            source = "failure recovery",
            category = if (stoppedResponding) "Game stopped responding" else "Game stopped unexpectedly",
            diagnostic =
                buildString {
                    appendLine("requestedEngine=${record.getProperty("requestedEngine", SupportReport.NOT_CAPTURED)}")
                    appendLine("lastVerifiedStage=${record.getProperty("stage", SupportReport.NOT_CAPTURED)}")
                    appendLine("stageTime=${record.getProperty("stageTime", SupportReport.NOT_CAPTURED)}")
                    val signature =
                        when {
                            stoppedResponding -> "ANDROID_ANR"
                            exitReason != null -> "PROCESS_EXIT"
                            else -> "REPORTED_FAILURE"
                        }
                    appendLine("failure=$signature")
                    appendLine("startupRecovery=$restart")
                    appendLine("sessionStarted=$started")
                    appendLine("pid=$pid")
                    appendLine("processName=$process")
                    appendLine("shutdownIntent=${record.getProperty("shutdownIntent", SupportReport.NOT_CAPTURED)}")
                    appendEvidence(record)
                    if (record.getProperty("saveWrite") == null) appendLine("saveWrite=${SupportReport.UNKNOWN}")
                    val exitStatus =
                        if (Build.VERSION.SDK_INT < 30) SupportReport.NOT_SUPPORTED else SupportReport.UNKNOWN
                    appendLine(exitDetails ?: "androidProcessExit=$exitStatus")
                    details?.let { append(it) }
                },
            gameTitle = record.getProperty("title"),
            engine = record.getProperty("actualEngine") ?: SupportReport.UNKNOWN,
            mediaFormat = record.getProperty("mediaFormat"),
            launchStage = record.getProperty("stage"),
            system = record.getProperty("system"),
            session = record.getProperty("session"),
            cartridgeId = record.getProperty("cartridgeId"),
            processName = process,
            selectedEngineSHA256 = record.getProperty("selectedEngineSHA256"),
            host = record.getProperty("host"),
            hostBuild = record.getProperty("hostBuild"),
            exitMatchStatus =
                when {
                    Build.VERSION.SDK_INT < 30 -> SupportReport.NOT_SUPPORTED
                    exit != null -> "MATCHED"
                    else -> SupportReport.NOT_CAPTURED
                },
            saveScope = record.getProperty("saveScope"),
            saveWriteAt = record.getProperty("saveWriteAt"),
            androidExitStatus =
                if (Build.VERSION.SDK_INT >= 30 && exit != null) {
                    SessionExitEvidence.snapshot(exit, record.getProperty("shutdownIntent"))
                } else {
                    SupportReport.AndroidExitStatus(
                        shutdownIntent = record.getProperty("shutdownIntent", SupportReport.NOT_CAPTURED),
                    )
                },
        ).withRecoveryIdentity(record.getProperty("session"))
    }

    private fun write(
        record: Properties,
        destination: AtomicFile = file,
    ) {
        val stream = destination.startWrite()
        try {
            record.store(stream, "CARTDECK game launch checkpoint")
            destination.finishWrite(stream)
        } catch (error: Exception) {
            destination.failWrite(stream)
            throw error
        }
    }

    companion object {
        private val writerLock = Any()

        // Journal-only components combined into the existing flat v2 diagnosticTail.
        private val receiptKeys = setOf("audioReceipt", "settingsReceipt")

        private val runtimeKeys =
            setOf(
                "nativeError", "nativeState", "graphics", "graphicsDriver", "renderer",
                "coreFrameCount", "presentedFrameCount", "nativePresentation", "lastNativeSampleAt",
                "pipeline_ab_active", "pipeline_ab_launch_option", "vulkan_async_skip_draws",
            )
        private val evidenceKeys =
            setOf(
                "actualEngine", "selectedEngineVersion", "host", "GL_VENDOR", "GL_RENDERER", "GL_VERSION",
                "mediaRoute", "saveWrite", "coreFrameCount", "lastCoreFrameAt", "frameProgress", "renderer",
                "presentedFrameCount", "lastNativeSampleAt", "nativeError", "nativeState", "saveWriteAt", "saveScope",
                "nativePresentation", "runtimeReceipt",
                "selectedEngineSHA256", "hostBuild", "graphicsDriver", "graphics",
                "pipeline_ab_active", "pipeline_ab_launch_option", "vulkan_async_skip_draws", "diagnosticTail",
            )

        fun launch(
            activity: Activity,
            target: Intent,
            game: Game,
            requestedEngine: String?,
        ) {
            val checkpoint = GameSessionCheckpoint(activity)
            runCatching { checkpoint.begin(game, target, requestedEngine) }
            try {
                activity.startActivityForResult(target, BaseGameActivity.REQUEST_PLAY_GAME)
            } catch (error: Exception) {
                runCatching { checkpoint.clear() }
                throw error
            }
        }
    }
}
