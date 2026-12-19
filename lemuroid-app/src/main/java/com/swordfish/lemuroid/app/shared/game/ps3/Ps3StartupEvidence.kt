package com.swordfish.lemuroid.app.shared.game.ps3

import com.swordfish.lemuroid.app.shared.support.SupportReport
import java.io.File
import java.io.RandomAccessFile

internal object Ps3StartupEvidence {
    private val sensitive = Regex("(?i)\\b(?:klic|rap|rif|licen[cs]e|psn|account|password|token|serial|email|key)\\b")
    private val secretHex = Regex("(?i)[0-9a-f]{32,}")
    private val topics = Regex("(?i)ppu|spu|rsx|llvm|jit|module|prx|thread|boot|fatal|warning|exception|error|wait")

    fun logTail(
        root: File,
        retro: Boolean,
        started: Long,
        previousLength: Long = 0,
    ): String {
        val file = File(root, if (retro) "native-core.log" else "guest/cache/ARMSX3.log")
        return runCatching {
            if (!file.isFile || file.lastModified() < started) return ""
            RandomAccessFile(file, "r").use { input ->
                val size = input.length()
                val offset = maxOf(size - 32768L, previousLength.takeIf { retro && it <= size } ?: 0)
                input.seek(offset)
                val bytes = ByteArray((size - offset).toInt())
                input.readFully(bytes)
                String(bytes, Charsets.UTF_8).lineSequence()
                    .drop(if (offset > previousLength) 1 else 0)
                    .filter { it.length <= 1024 && topics.containsMatchIn(it) }
                    .filterNot { sensitive.containsMatchIn(it) || secretHex.containsMatchIn(it) }
                    .map { SupportReport.sanitise(it).trim().take(220) }
                    .filter { it.isNotEmpty() }
                    .toList().takeLast(10).joinToString(" | ").takeLast(2048)
            }
        }.getOrDefault("")
    }

    // Read only this process's task state and CPU ticks. Never suspend a native thread to diagnose a stall.
    fun threadState(tid: Long?): String {
        if (tid == null || tid <= 0) return "UNAVAILABLE"
        return runCatching {
            val dir = File("/proc/self/task/$tid")
            val fields = File(dir, "stat").readText().substringAfterLast(") ").split(' ')
            val wait = runCatching { File(dir, "wchan").readText().trim().take(64) }.getOrDefault("")
            "${fields[0]},utime=${fields[11]},stime=${fields[12]},wait=${wait.ifEmpty { "unknown" }}"
        }.getOrDefault("UNAVAILABLE")
    }
}
