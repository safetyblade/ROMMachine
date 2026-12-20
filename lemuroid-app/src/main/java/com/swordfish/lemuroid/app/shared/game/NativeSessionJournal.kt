package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.support.SupportReport
import java.io.File
import java.util.Properties

/** Survives an isolated native process dying before it can deliver an Activity result. */
object NativeSessionJournal {
    private fun journal(context: Context) = AtomicFile(File(context.filesDir, "native-session.properties"))

    fun begin(
        context: Context,
        console: String,
        root: File,
    ) {
        val props =
            Properties().apply {
                setProperty("console", console)
                setProperty("pid", Process.myPid().toString())
                if (Build.VERSION.SDK_INT >= 28) setProperty("process", Application.getProcessName())
                setProperty("started", System.currentTimeMillis().toString())
                setProperty("root", root.canonicalPath)
                val log = File(root, "native-core.log")
                setProperty("nativeLogStart", if (log.isFile) log.length().toString() else "0")
                GameSessionCheckpoint(context).current()?.getProperty("session")?.let { setProperty("session", it) }
            }
        GameSessionCheckpoint(context).observe("NATIVE_HOST_START")
        val file = journal(context)
        val output = file.startWrite()
        try {
            props.store(output, "CARTDECK native launch")
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
    }

    fun finish(context: Context) = journal(context).delete()

    /** Recover legacy PS3 receipts using the still-retained journal for that exact engine root. */
    internal fun exitEvidenceForReceipt(
        context: Context,
        root: File,
        lastSampleAt: Long,
    ): String? {
        if (Build.VERSION.SDK_INT < 30 || lastSampleAt <= 0L) return null
        val props =
            runCatching {
                Properties().apply { journal(context).openRead().use { load(it) } }
            }.getOrNull() ?: return null
        val process = props.getProperty("process") ?: return null
        val pid = props.getProperty("pid")?.toIntOrNull() ?: return null
        val started = props.getProperty("started")?.toLongOrNull() ?: return null
        val recordedRoot = props.getProperty("root") ?: return null
        if (props.getProperty("console") != "PS3" || started > lastSampleAt ||
            !process.startsWith("${context.packageName}:") ||
            runCatching { File(recordedRoot).canonicalFile != root.canonicalFile }.getOrDefault(true)
        ) {
            return null
        }
        return SessionExitEvidence.find(context, process, pid, lastSampleAt, props.getProperty("session"))
            ?.let(SessionExitEvidence::render)
    }

    fun consumeCrash(
        context: Context,
        expectedPid: Int? = null,
        notBefore: Long? = null,
        expectedSession: String? = null,
        consume: Boolean = true,
    ): String? {
        val file = journal(context)
        val props =
            runCatching {
                Properties().apply {
                    file.openRead().use { load(it) }
                }
            }.getOrNull() ?: return null
        val pid = props.getProperty("pid")?.toIntOrNull() ?: return null
        val started = props.getProperty("started")?.toLongOrNull() ?: return null
        if ((expectedPid != null && pid != expectedPid) || (notBefore != null && started < notBefore)) return null
        if (expectedSession != null && props.getProperty("session")?.let { it != expectedSession } == true) return null
        val root = File(props.getProperty("root", "")).canonicalFile
        val report =
            buildString {
                appendLine("${props.getProperty("console")} native process stopped")
                appendLine(
                    "APK ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                )
                appendLine("pid=${props.getProperty("pid")} started=${props.getProperty("started")}")
                if (root.path.startsWith(context.filesDir.canonicalPath + File.separator)) {
                    val stageLogs =
                        listOf(
                            "host-stage.properties",
                            "native-stage.txt",
                            "last-report.txt",
                            "native-core.log",
                        )
                    for (name in stageLogs) {
                        val source = File(root, name)
                        if (source.isFile && source.lastModified() >= started) {
                            appendLine("\n$name:")
                            if (name == "native-core.log") {
                                val previousLength = props.getProperty("nativeLogStart")?.toLongOrNull() ?: 0L
                                // Retain the latest bounded evidence, not the first 32 KiB of a long log.
                                java.io.RandomAccessFile(source, "r").use { log ->
                                    val size = log.length()
                                    val start = if (size > previousLength) previousLength else 0L
                                    val offset = maxOf(start, size - 32768L)
                                    log.seek(offset)
                                    val buffer = ByteArray((size - offset).toInt())
                                    log.readFully(buffer)
                                    appendLine(String(buffer))
                                }
                            } else {
                                source.inputStream().use { appendLine(String(it.readBytesLimited(32768))) }
                            }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= 30 && expectedPid == null) {
                    val process = props.getProperty("process")
                    if (process != null) {
                        SessionExitEvidence.find(context, process, pid, started, props.getProperty("session"))?.let {
                            appendLine(SessionExitEvidence.render(it))
                        }
                    }
                }
            }.let { SupportReport.sanitise(it) }.take(96000)
        if (!consume) return report
        AtomicFile(File(context.filesDir, "last-native-crash.txt")).let { target ->
            val out = target.startWrite()
            try {
                out.write(report.toByteArray())
                target.finishWrite(out)
            } catch (error: Throwable) {
                target.failWrite(out)
            }
        }
        file.delete()
        return report
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (output.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
