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

    private const val PAGE_BYTES = 192

    fun start(
        context: android.content.Context,
        root: File,
    ): File? =
        runCatching {
            val file = File(context.cacheDir, "psp-v4-${android.os.Process.myPid()}")
            // Replace the inode so an old core cannot write into the new session.
            if (file.exists()) check(file.delete())
            check(file.createNewFile())
            file.writeBytes(ByteArray(PAGE_BYTES))
            android.system.Os.setenv("CARTDECK_PSP_SAVE_ROOT", root.absolutePath, true)
            android.system.Os.setenv("CARTDECK_TRACE_V4", file.absolutePath, true)
            file
        }.getOrNull()

    fun snapshot(bytes: ByteArray): String {
        val version = if (bytes.size == 64) 3 else 4
        if (version == 4 && bytes.size != PAGE_BYTES) return "trace page incomplete"
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (data.int != version) return "no v$version core handshake at retro_load_game"
        val serial =
            String(bytes, 44, 16, Charsets.US_ASCII).substringBefore(0.toChar()).takeIf {
                it.matches(Regex("[A-Za-z0-9_-]{4,16}"))
            } ?: "unknown"
        val result = StringBuilder("v$version disc=$serial")
        val keys = listOf("request", "write", "writeResult", "reply", if (version == 3)"usedKiB" else "freeKiB")
        val extra =
            if (version == 3) {
                emptyList()
            } else {
                listOf(
                    "init", "initResult", "stick", "fat", "ioThread", "timing", "rootMatch",
                    "confirm", "openWrite", "mkdirOk", "writeBytes", "shortWrite",
                    "usedKiB", "capacityQuery", "discError",
                )
            }
        for ((index, key) in (keys + extra).withIndex()) {
            if (index == 5) data.position(64)
            val count = data.int
            val value = data.int
            val last =
                if (count == 0) {
                    "-"
                } else if (key in setOf("reply", "writeResult", "initResult", "openWrite", "discError")) {
                    "0x" + value.toUInt().toString(16)
                } else {
                    value.toUInt().toString()
                }
            if (index in listOf(5, 12, 17)) result.append("\n")
            result.append(" $key=$count@$last")
        }
        return result.toString()
    }

    fun read(file: File?): String {
        if (file == null)return "trace page not allocated or legacy core"
        return runCatching {
            snapshot(
                ByteArray(PAGE_BYTES).also {
                        buffer ->
                    java.io.DataInputStream(file.inputStream()).use { it.readFully(buffer) }
                },
            )
        }.getOrDefault("trace page unreadable")
    }
}
