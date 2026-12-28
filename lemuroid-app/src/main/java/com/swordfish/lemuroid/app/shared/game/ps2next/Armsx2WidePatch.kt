package com.swordfish.lemuroid.app.shared.game.ps2next

import java.io.File
import java.util.zip.ZipFile

/** Evidence of a matching bundled group only. Patch.cpp owns activation and disk precedence. */
internal object Armsx2WidePatch {
    fun matches(
        resources: File,
        serial: String,
        crc: String,
    ): Boolean {
        if (!serial.matches(Regex("[A-Za-z0-9_-]{1,40}")) ||
            !crc.matches(Regex("[A-F0-9]{8}")) || crc == "00000000"
        ) {
            return false
        }
        return runCatching {
            ZipFile(File(resources, "patches.zip")).use { zip ->
                val patch = zip.getEntry("${serial}_$crc.pnach") ?: zip.getEntry("$crc.pnach") ?: return false
                if (patch.size !in 1..1048576) return false
                zip.getInputStream(patch).bufferedReader().useLines { lines ->
                    var wide = false
                    lines.any { line ->
                        val command = line.substringBefore("//").trim()
                        if (command.startsWith("[")) wide = command == "[Widescreen 16:9]"
                        wide && command.startsWith("patch=")
                    }
                }
            }
        }.getOrDefault(false)
    }
}
