package com.swordfish.lemuroid.app.shared.game

import java.util.concurrent.TimeUnit

/** On-demand snapshot of the selected core process. Never retain raw log lines. */
internal object PspSaveTrace {
    private val event = Regex("""(\d{1,16}) (request|reply|write|writeResult|freeKiB)=(\d{1,16})""")

    fun summary(
        lines: Sequence<String>,
        start: Long,
    ): String {
        val events =
            lines.mapNotNull {
                val match = event.matchEntire(it) ?: return@mapNotNull null
                val (whenMs, key, number) = match.destructured
                if (whenMs.toLong() < start) return@mapNotNull null
                val value = if (key == "reply" || key == "writeResult") "0x" + number.toLong().toString(16) else number
                key to value
            }.toList()
        if (events.isEmpty()) return "unavailable"
        val last = events.toMap()
        val attempts = events.count { it.first == "write" }
        val finished = events.count { it.first == "writeResult" }
        val tail = events.takeLast(8).joinToString(" ") { "${it.first}=${it.second}" }
        return "sampledWrites=$attempts results=$finished lastFreeKiB=${last["freeKiB"] ?: "unknown"} tail=$tail"
    }

    fun read(
        pid: Int,
        start: Long,
    ): String {
        if (pid <= 0 || start <= 0) return "unavailable"
        return runCatching {
            val process =
                ProcessBuilder(
                    "/system/bin/logcat", "--pid=$pid", "-d", "-t", "128", "-v", "raw", "-s", "CartdeckPSP:I",
                ).start()
            try {
                if (process.waitFor(1200, TimeUnit.MILLISECONDS) && process.exitValue() == 0) {
                    process.inputStream.bufferedReader().useLines { summary(it.take(128), start) }
                } else {
                    "unavailable"
                }
            } finally {
                process.destroy()
                process.inputStream.close()
                process.errorStream.close()
                process.outputStream.close()
            }
        }.getOrDefault("unavailable")
    }
}
