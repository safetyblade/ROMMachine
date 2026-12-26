package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.system.Os
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.lemuroid.lib.storage.scanner.NextGenDiscIdentity
import java.io.FileDescriptor
import java.io.FileInputStream
import java.util.zip.ZipInputStream

/** Only select a single bundled, verified Gecko or Action Replay group. Dolphin matches it again at runtime. */
internal object DolphinWidePatch {
    data class Match(val disc: String, val revision: Int, val code: String?)

    fun lookup(
        context: Context,
        files: RomFiles,
    ): Match? =
        runCatching {
            val header =
                when (files) {
                    is RomFiles.Standard -> FileInputStream(files.files.first()).use { discHeader(it.fd) }
                    is RomFiles.Virtual -> discHeader(files.files.first().fd.fileDescriptor)
                }
            match(header, context.assets.open("cartdeck/dolphin-modern-assets.zip"))
        }.getOrNull()

    internal fun match(
        header: ByteArray,
        bundle: java.io.InputStream,
    ): Match =
        ZipInputStream(bundle.buffered()).use { zip ->
            val platform = NextGenDiscIdentity.probe("disc.iso", header).platform
            require(platform == NextGenDiscIdentity.Platform.GAMECUBE || platform == NextGenDiscIdentity.Platform.WII)
            val id = String(header, 0, 6, Charsets.US_ASCII)
            require(id.matches(Regex("[A-Z0-9]{6}")))
            val revision = header[7].toInt() and 255
            var general: String? = null
            for (entry in generateSequence { zip.nextEntry }) {
                when (entry.name) {
                    "GameSettings/${id}r$revision.ini" ->
                        return@use Match(id, revision, parse(zip.bufferedReader().readText()))
                    "GameSettings/$id.ini" -> general = parse(zip.bufferedReader().readText())
                }
            }
            Match(id, revision, general)
        }

    // Positional reads keep the emulator's file offset intact, including SAF descriptors.
    private fun discHeader(fd: FileDescriptor): ByteArray =
        header { data, offset ->
            Os.pread(fd, data, offset, data.size - offset, offset.toLong())
        }

    internal fun header(read: (ByteArray, Int) -> Int): ByteArray {
        fun fill(
            data: ByteArray,
            start: Int = 0,
        ) {
            var offset = start
            while (offset < data.size) {
                val count = read(data, offset)
                require(count in 1..(data.size - offset))
                offset += count
            }
        }
        val raw = ByteArray(32)
        fill(raw)
        if (raw.decodeToString(0, 4) != "CISO") return raw
        val mapped = raw.copyOf(0x8000 + raw.size)
        fill(mapped, raw.size)
        require(NextGenDiscIdentity.probeNintendoCiso(mapped.inputStream()).platform != null)
        return mapped.copyOfRange(0x8000, mapped.size)
    }

    fun parse(ini: String): String? {
        val groups = mutableMapOf<String, MutableList<String>>()
        val verified = mutableSetOf<String>()
        var section = ""
        var current: MutableList<String>? = null
        val titles =
            setOf(
                "16:9 Widescreen",
                "Widescreen",
                "Widescreen 16:9",
                "16:9 Widescreen v2",
                "Proper 16:9 Widescreen Support",
            )
        for (line in ini.lineSequence().map { it.trim() }) {
            when {
                line.startsWith("[") -> {
                    section = line
                    current = null
                }
                line.startsWith("$") -> {
                    current = null
                    val name = line.drop(1).substringBefore(" [").trim()
                    if (name !in titles) continue
                    when (section) {
                        "[Gecko_RetroAchievements_Verified]" -> verified.add("Gecko:$name")
                        "[AR_RetroAchievements_Verified]" -> verified.add("ActionReplay:$name")
                    }
                    if (section == "[Gecko]" || section == "[ActionReplay]") {
                        val group = section.trim('[', ']') + ":" + name
                        if (group in groups) return null
                        current = mutableListOf()
                        groups[group] = current
                    }
                }
                line.isNotEmpty() && !line.startsWith("*") -> current?.add(line.uppercase())
            }
        }
        val code = groups.filterKeys { it in verified }.values.singleOrNull() ?: return null
        val op = Regex("[0-9A-F]{8} [0-9A-F]{8}")
        return code.takeIf { it.isNotEmpty() && it.all(op::matches) }?.joinToString("+")
    }
}
