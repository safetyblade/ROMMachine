package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** A bundle carries exactly one VPK. Only the transport layer is expanded. */
internal object VitaPortBundle {
    fun split(
        source: File,
        dir: File,
        progress: (Long) -> Unit,
    ): Pair<File, List<File>>? =
        ZipFile(source).use { z ->
            require(z.size() in 1..50000) { "Choose a smaller installation set." }
            val files = z.entries().asSequence().filterNot { it.isDirectory }.toList()
            if (files.any {
                    it.name.endsWith("sce_sys/param.sfo")
                } && files.any { it.name.substringAfterLast('/') == "eboot.bin" }
            ) {
                return null
            }
            val packages = files.filter { it.name.endsWith(".vpk", true) }
            require(packages.size == 1) { "Choose one application. For data only, open Game setup → Add game data." }
            val game = packages.single()
            val paths = hashSetOf<String>()
            var remaining = minOf(8L shl 30, dir.usableSpace - VitaGameData.RESERVE)
            files.forEach { e ->
                require(
                    e.name.length <= 1024 && paths.add(e.name.lowercase()) && e.size in 0..remaining && e.crc >= 0,
                ) {
                    "Conflicting files, oversized bundle or insufficient storage."
                }
                remaining -= e.size
                val parts = e.name.split('/')
                require(parts.size <= 32)
                parts.forEach { VitaGameData.segment(it) }
            }
            var bytes = 0L
            val buf = ByteArray(131072)

            fun copy(
                e: ZipEntry,
                out: java.io.OutputStream,
            ) {
                val crc = CRC32()
                var count = 0L
                z.getInputStream(e).use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        count += n
                        require(count <= e.size)
                        crc.update(buf, 0, n)
                        out.write(buf, 0, n)
                        bytes += n
                        progress(bytes)
                    }
                }
                require(count == e.size && crc.value == e.crc) { "Damaged installation set." }
            }
            val vpk = File(dir, "Application.vpk")
            check(vpk.createNewFile())
            vpk.outputStream().use { copy(game, it) }
            VitaTitleFiles.archiveIssue(vpk)?.let { error(it) }
            require(
                VitaTitleFiles.packageId(vpk, false)?.let {
                    VitaLaunchContract.installedTitleUri(it)
                } != null,
            ) { "Cannot verify VPK title ID." }
            val result = mutableListOf<File>()
            val prefix = game.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val loose = mutableListOf<ZipEntry>()
            for (e in files - game) {
                val relative = e.name.removePrefix(prefix)
                if ('/' !in relative &&
                    relative.substringAfterLast('.').lowercase() in setOf("7z", "zip") &&
                    !relative.equals("data.zip", true)
                ) {
                    require(result.size < 30)
                    val file = File(dir, relative)
                    require(file.createNewFile())
                    file.outputStream().use { copy(e, it) }
                    result.add(file)
                } else if ('/' in relative || !relative.startsWith("readme", true)) {
                    loose.add(e)
                }
            }
            if (loose.isNotEmpty()) {
                val file = File.createTempFile("Resources-", ".zip", dir)
                ZipOutputStream(file.outputStream().buffered()).use { out ->
                    out.setLevel(0)
                    for (e in loose) {
                        out.putNextEntry(ZipEntry(e.name.removePrefix(prefix)))
                        copy(e, out)
                        out.closeEntry()
                    }
                }
                result.add(file)
            }
            vpk to result
        }
}
