package com.swordfish.lemuroid.app.shared.game

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.swordfish.lemuroid.app.shared.support.SupportReport

/** Exit data is usable only after both the process and the session time boundary are known. */
internal object SessionExitEvidence {
    @RequiresApi(30)
    fun find(
        context: Context,
        process: String,
        pid: Int,
        started: Long,
        session: String? = null,
    ): ApplicationExitInfo? {
        if (pid <= 0 || started <= 0) return null
        return runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, pid, 16)
                .filter {
                    matches(it.processName, it.pid, it.timestamp, process, pid, started) &&
                        sessionMatches(it.processStateSummary, session)
                }
                .maxByOrNull { it.timestamp }
        }.getOrNull()
    }

    fun matches(
        actualProcess: String,
        actualPid: Int,
        exitTime: Long,
        expectedProcess: String,
        expectedPid: Int,
        started: Long,
    ): Boolean =
        expectedPid > 0 && started > 0 && actualProcess == expectedProcess &&
            actualPid == expectedPid && exitTime >= started

    private const val SUMMARY_PREFIX = "cartdeck-session:"

    fun summary(session: String): ByteArray = "$SUMMARY_PREFIX$session".toByteArray(Charsets.UTF_8)

    fun sessionMatches(
        summary: ByteArray?,
        expectedSession: String?,
    ): Boolean {
        if (expectedSession == null || summary == null) return true
        val observed = summary.decodeToString()
        return !observed.startsWith(SUMMARY_PREFIX) || observed == "$SUMMARY_PREFIX$expectedSession"
    }

    enum class Disposition {
        FAILURE,
        INTERRUPTION,
        UNRESOLVED,
    }

    /**
     * A process exit is not by itself an emulator failure. Explicit failure results and
     * actual crash/ANR reasons win over teardown intent. No reason is inferred from PID alone.
     */
    fun disposition(
        reason: Int?,
        explicitFailure: Boolean,
        shutdownIntent: String?,
        background: Boolean,
    ): Disposition =
        when {
            explicitFailure || shutdownIntent == "FAILURE_EXIT" -> Disposition.FAILURE
            reason in
                setOf(
                    ApplicationExitInfo.REASON_CRASH,
                    ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                ) -> Disposition.FAILURE
            reason in
                setOf(
                    ApplicationExitInfo.REASON_USER_REQUESTED,
                    ApplicationExitInfo.REASON_USER_STOPPED,
                    ApplicationExitInfo.REASON_LOW_MEMORY,
                    ApplicationExitInfo.REASON_DEPENDENCY_DIED,
                    ApplicationExitInfo.REASON_PACKAGE_UPDATED,
                    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
                ) -> Disposition.INTERRUPTION
            shutdownIntent in setOf("USER_EXIT", "TASK_REMOVED", "RELAUNCH") -> Disposition.INTERRUPTION
            reason == null -> Disposition.UNRESOLVED
            reason == ApplicationExitInfo.REASON_EXIT_SELF && !background -> Disposition.FAILURE
            reason == ApplicationExitInfo.REASON_SIGNALED && !background -> Disposition.FAILURE
            else -> Disposition.UNRESOLVED
        }

    /** An unresolved launch return is evidence for diagnosis, not proof of a crash. */
    fun unresolvedPs3Return(
        disposition: Disposition,
        system: String?,
        stage: String?,
        pid: Int,
        shutdownIntent: String?,
        background: Boolean,
        live: Boolean,
    ): Boolean =
        disposition == Disposition.UNRESOLVED &&
            system == "ps3" &&
            stage in setOf("BOOT_ACCEPTED", "GUEST_INITIALIZATION", "GUEST_RUNNING") &&
            pid > 0 && shutdownIntent == null && !background && !live

    /** Only called with an exit matched to the checkpoint PID/process/time. */
    @RequiresApi(30)
    fun snapshot(
        exit: ApplicationExitInfo,
        shutdownIntent: String? = null,
    ): SupportReport.AndroidExitStatus =
        SupportReport.AndroidExitStatus(
            reason = exit.reason.toString(),
            status = exit.status.toString(),
            pid = exit.pid.toString(),
            timestamp = exit.timestamp.toString(),
            // Android's reason code does not establish CARTDECK shutdown intent.
            shutdownIntent = shutdownIntent ?: SupportReport.NOT_CAPTURED,
        )

    @RequiresApi(30)
    fun render(exit: ApplicationExitInfo): String =
        buildString {
            appendLine("androidProcessExit=reason=${exit.reason}; status=${exit.status}; timestamp=${exit.timestamp}")
            appendLine("process=${exit.processName}; pid=${exit.pid}")
            appendLine("exit_pss_kib=${exit.pss}; exit_rss_kib=${exit.rss}; importance=${exit.importance}")
            when {
                exit.reason == ApplicationExitInfo.REASON_ANR -> {
                    appendLine("ANR stack frames")
                    append(anrFrames(exit) ?: "NOT_CAPTURED")
                }
                Build.VERSION.SDK_INT >= 31 && exit.reason == ApplicationExitInfo.REASON_CRASH_NATIVE -> {
                    append(runCatching { NativeCrashTrace.read(exit.traceInputStream) }.getOrNull() ?: "NOT_CAPTURED")
                }
            }
        }

    private val javaFrame = Regex("""\s+at [\w.$<>]+\([\w.$: -]+\)""")
    private val nativeFrame = Regex("""\s*#\d+ pc [0-9a-fA-F]+ [^\s]+.*""")
    private val traceHeader = Regex("""----- pid (\d+) at .* -----""")

    @RequiresApi(30)
    private fun anrFrames(exit: ApplicationExitInfo): String? =
        runCatching {
            exit.traceInputStream?.use { input ->
                val buffer = ByteArray(96 * 1024)
                var bytes = 0
                while (bytes < buffer.size) {
                    val count = input.read(buffer, bytes, buffer.size - bytes)
                    if (count <= 0) break
                    bytes += count
                }
                selectAnrFrames(buffer.decodeToString(endIndex = bytes), exit.pid)
            }
        }.getOrNull()

    internal fun selectAnrFrames(
        trace: String,
        pid: Int,
    ): String? {
        val matching =
            trace.lineSequence()
                .dropWhile { traceHeader.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() != pid }
                .drop(1)
                .takeWhile { !it.startsWith("----- ") }
                .filter { it.length <= 350 && (javaFrame.matches(it) || nativeFrame.matches(it)) }
                .take(72)
                .joinToString("\n")
        return matching.ifBlank { null }
    }
}
