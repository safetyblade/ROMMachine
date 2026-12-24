package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.system.Os
import java.io.File
import java.io.RandomAccessFile

/** Once per Dreamcast launch. Report only slot, root class and filesystem facts, never paths or user data. */
internal object FlycastVmuReceipt {
    private val card = Regex("""(?:.*[.]|vmu_save_)([A-D][12])[.]bin""")

    fun mounted(
        saveRoot: File,
        systemRoot: File,
    ): String {
        val save = saveRoot.canonicalFile
        val shared = File(systemRoot, "dc").canonicalFile
        val descriptors = File("/proc/self/fd").listFiles() ?: return "VMU mount unknown"
        val mounts = mutableMapOf<String, String>()
        for (fd in descriptors) {
            val path = runCatching { Os.readlink(fd.path) }.getOrNull() ?: continue
            val file = File(path)
            val slot = card.matchEntire(file.name)?.groupValues?.get(1) ?: continue
            val scope =
                when (file.parentFile) {
                    save -> "per-content"
                    shared -> "shared"
                    else -> continue
                }
            // Inspect the open handle rather than reopening a possibly replaced path.
            mounts[slot] = if (slot == "A1") "$scope ${inspect(fd)}" else scope
        }
        return mounts.toSortedMap().entries.joinToString(", ") { "${it.key} ${it.value}" }
            .ifBlank { "No open VMU observed" }
    }

    internal fun inspect(card: File): String =
        runCatching {
            RandomAccessFile(card, "r").use { file ->
                if (file.length() != 131072L) return "unexpected length"
                val tail = ByteArray(1024)
                file.seek(254L * 512)
                file.readFully(tail)

                fun word(index: Int) = (tail[index].toInt() and 255) or ((tail[index + 1].toInt() and 255) shl 8)
                if ((512..527).any { tail[it].toInt() != 0x55 }) return "unrecognised header"
                val capacity = word(512 + 80)
                if (word(512 + 70) != 254 || word(512 + 72) != 1 || capacity !in 1..253) return "custom format"
                val free = (0 until capacity).count { word(it * 2) == 0xfffc }
                "128KiB $free/$capacity free"
            }
        }.getOrDefault("read unavailable")
}
