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
        val mounts = mutableMapOf<String, String>()
        forEachCard(saveRoot, systemRoot) { slot, scope, fd ->
            mounts[slot] = if (slot == "A1") "$scope ${inspect(fd)}" else scope
        }
        return mounts.toSortedMap().entries.joinToString(", ") { "${it.key} ${it.value}" }
            .ifBlank { "No open VMU observed" }
    }

    fun conflict(
        saveRoot: File,
        systemRoot: File,
        state: ByteArray,
    ): String? {
        var first: File? = null
        var count = 0
        forEachCard(saveRoot, systemRoot) { slot, _, fd ->
            if (slot == "A1") {
                first = fd
                count++
            }
        }
        val card = first ?: return null
        if (count != 1) return null
        val image =
            RandomAccessFile(card, "r").use {
                if (it.length() != 131072L) return null
                ByteArray(131072).also(it::readFully)
            }
        return FlycastResume.conflict(state, image)
    }

    private fun forEachCard(
        saveRoot: File,
        systemRoot: File,
        visit: (String, String, File) -> Unit,
    ) {
        val save = saveRoot.canonicalFile
        val shared = File(systemRoot, "dc").canonicalFile
        val descriptors = File("/proc/self/fd").listFiles() ?: return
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
            visit(slot, scope, fd)
        }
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
                "128KiB $free of $capacity free"
            }
        }.getOrDefault("read unavailable")
}
