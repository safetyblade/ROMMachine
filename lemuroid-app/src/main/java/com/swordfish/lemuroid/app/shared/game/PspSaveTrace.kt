package com.swordfish.lemuroid.app.shared.game

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded diagnostic page shared with the modern core, outside every Memory Stick. */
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

    fun start(context: android.content.Context): File? =
        runCatching {
            val file = File(context.cacheDir, "psp-v3-${android.os.Process.myPid()}")
            // Replace the inode so an old core cannot write into the new session.
            if (file.exists()) check(file.delete())
            check(file.createNewFile())
            file.writeBytes(ByteArray(64))
            android.system.Os.setenv("CARTDECK_TRACE_V3", file.absolutePath, true)
            file
        }.getOrNull()

    fun snapshot(bytes: ByteArray): String {
        if (bytes.size != 64) return "trace page incomplete"
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (data.int != 3) return "no v3 core handshake at retro_load_game"
        val serial =
            String(bytes, 44, 16, Charsets.US_ASCII).substringBefore(0.toChar()).takeIf {
                it.matches(Regex("[A-Za-z0-9_-]{4,16}"))
            } ?: "unknown"
        val result = StringBuilder("v3 disc=$serial")
        for (key in listOf("request", "write", "writeResult", "reply", "freeKiB")) {
            val count = data.int
            val value = data.int
            val last =
                if (count == 0) {
                    "-"
                } else if (key == "reply" || key == "writeResult") {
                    "0x" + value.toUInt().toString(16)
                } else {
                    value.toUInt().toString()
                }
            result.append(" $key=$count@$last")
        }
        return result.toString()
    }

    fun read(file: File?): String {
        if (file == null)return "trace page not allocated or legacy core"
        return runCatching {
            snapshot(
                ByteArray(64).also {
                        buffer ->
                    java.io.DataInputStream(file.inputStream()).use { it.readFully(buffer) }
                },
            )
        }.getOrDefault("trace page unreadable")
    }
}
