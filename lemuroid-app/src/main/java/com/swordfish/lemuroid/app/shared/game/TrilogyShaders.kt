package com.swordfish.lemuroid.app.shared.game

import android.system.Os
import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.lemuroid.lib.storage.scanner.NextGenDiscIdentity
import com.swordfish.lemuroid.lib.storage.scanner.WiiDiscIdentity
import java.io.FileDescriptor
import java.io.FileInputStream

/** Trilogy USA only. Keep the recovery mode for unrelated discs and never guess from a filename. */
internal object TrilogyShaders {
    private const val MODE = "dolphin_shader_compilation_mode"
    private const val WAIT = "dolphin_wait_for_shaders"

    fun revision(files: RomFiles): Int? =
        runCatching {
            when (files) {
                is RomFiles.Standard -> FileInputStream(files.files.first()).use { identify(it.fd) }
                is RomFiles.Virtual -> identify(files.files.first().fd.fileDescriptor)
            }
        }.getOrNull()

    private fun identify(fd: FileDescriptor): Int? {
        val length = Os.fstat(fd).st_size
        return identify(length) read@{ offset, count ->
            if (offset < 0 || offset > length - count) return@read null
            val data = ByteArray(count)
            var done = 0
            while (done < count) {
                val got = Os.pread(fd, data, done, count - done, offset + done)
                if (got <= 0) return@read null
                done += got
            }
            data
        }
    }

    fun identify(
        length: Long,
        readAt: (Long, Int) -> ByteArray?,
    ): Int? {
        var header = readAt(0, 32) ?: return null
        if (String(header, 0, 4, Charsets.US_ASCII) == "WBFS") {
            if (WiiDiscIdentity.mappedWbfs(length, readAt) { header = it }.platform !=
                NextGenDiscIdentity.Platform.WII
            ) {
                return null
            }
        }
        if (NextGenDiscIdentity.probe("disc.iso", header).platform != NextGenDiscIdentity.Platform.WII) return null
        if (String(header, 0, 6, Charsets.US_ASCII) != "R3ME01" || header[6].toInt() != 0) return null
        return header[7].toInt() and 255
    }

    // Complete known pipelines before gameplay. Respect an explicit UberShader selection,
    // without forcing async on devices that previously failed to display the title.
    fun options(saved: List<CoreVariable>): List<CoreVariable> {
        val mode = saved.lastOrNull { it.key == MODE }?.value?.takeIf { it in setOf("0", "1", "2") } ?: "0"
        return listOf(CoreVariable(MODE, mode), CoreVariable(WAIT, "enabled"))
    }
}
