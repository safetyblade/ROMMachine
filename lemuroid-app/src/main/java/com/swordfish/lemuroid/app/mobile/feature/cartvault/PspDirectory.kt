package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** A private content manifest, never a user-supplied launch path. No virtual-disc handler index. */
internal object PspDirectory {
    const val EXT = "pspdir"

    fun root(marker: File) = File(marker.parentFile, "psp-content/disc")

    fun identity(marker: File): PspDisc {
        val meta = File(root(marker), "PSP_GAME/PARAM.SFO")
        require(
            meta.canonicalFile == meta.absoluteFile && meta.length() in 20..MB,
        ) { "Restore the PSP folder metadata." }
        return PspDisc.fromSfo(meta.readBytes())
    }

    private fun manifest(entries: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        entries.sorted().forEach { digest.update("$it\n".toByteArray()) }
        return "CARTPATCH-PSP-DIRECTORY-1\n" + digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun prepare(
        dir: File,
        parts: List<PspPart>,
        folders: Set<String>,
        tick: (String, Long) -> Unit,
    ): PspPart {
        val marker = File(dir, "disc.$EXT")
        val root = root(marker)
        check(root.mkdirs())
        val entries = mutableListOf<String>()
        val directories = mutableSetOf<String>()
        val names = mutableMapOf<String, String>()

        fun folder(path: String) {
            var node = root
            for (segment in path.split('/')) {
                node = File(node, segment)
                val relative = node.relativeTo(root).invariantSeparatorsPath
                require(
                    names.getOrPut(relative.uppercase()) { relative } == relative,
                ) { "Conflicting PSP folder case." }
                if (directories.add(relative)) {
                    require(directories.size <= 8192 && node.mkdir()) { "Conflicting or unsupported PSP folder." }
                    entries += "D $relative"
                }
            }
        }
        for (path in folders) folder(path)
        var bytes = 0L
        for (part in parts) {
            tick("Preparing PSP folder", bytes)
            val name = part.path.removePrefix("DISC/root/")
            require(name.startsWith("PSP_GAME/") || name == "UMD_DATA.BIN")
            if ('/' in name) folder(name.substringBeforeLast('/'))
            val dest = File(root, name)
            require(
                names.put(name.uppercase(), name) == null && dest.canonicalFile == dest.absoluteFile && !dest.exists(),
            ) {
                "Conflicting PSP file or folder."
            }
            check(part.file.renameTo(dest)) { "Cannot stage a PSP folder file. Check storage." }
            bytes += part.bytes
            require(bytes <= PSP_IMAGE_LIMIT) { "PSP folder exceeds the supported 4 GiB limit." }
            entries += "F ${part.hash} ${part.bytes} $name"
        }
        marker.writeText(manifest(entries))
        verify(marker, tick = tick)
        val hash = marker.inputStream().use { it.digestTo(null) {} }
        return PspPart(marker.name, marker, hash, marker.length(), available = dir.usableSpace)
    }

    // Only between private CARTPATCH snapshots. Unlinking a cancelled transaction leaves the source intact.
    fun verify(
        source: File,
        destination: File? = null,
        tick: (String, Long) -> Unit,
    ) {
        require(source.isFile && source.length() in 1..128 && source.canonicalFile == source.absoluteFile)
        val root = root(source)
        val target = destination?.let { PspDirectory.root(it) }
        if (target != null) check(target.mkdirs())
        val entries = mutableListOf<String>()
        var bytes = 0L
        require(root.isDirectory && root.canonicalFile == root.absoluteFile)
        for (file in root.walkTopDown().onFail { _, e -> throw e }) {
            if (file == root)continue
            val path = file.relativeTo(root).invariantSeparatorsPath
            require(
                file.canonicalFile == file.absoluteFile && !Files.isSymbolicLink(file.toPath()) &&
                    (path == "PSP_GAME" || path.startsWith("PSP_GAME/") || path == "UMD_DATA.BIN") &&
                    entries.size < 58192,
            ) { "Unverified PSP directory content." }
            tick("Verifying PSP folder", bytes)
            val dest = target?.let { File(it, path) }
            if (file.isDirectory) {
                entries += "D $path"
                if (dest != null)check(dest.mkdir())
            } else {
                require(file.isFile)
                val size = file.length()
                require(size in 0..(PSP_IMAGE_LIMIT - bytes))
                val hash =
                    if (size == 0L) {
                        EMPTY_SHA
                    } else {
                        file.inputStream().use { input ->
                            input.digestTo(null) { n -> tick("Verifying PSP folder", bytes + n) }
                        }
                    }
                entries += "F $hash $size $path"
                bytes += size
                if (dest != null) {
                    try {
                        Files.createLink(dest.toPath(), file.toPath())
                    } catch (e: java.io.IOException) {
                        require(dest.parentFile!!.usableSpace >= size + 65 * MB) {
                            "Free more space to copy this PSP folder."
                        }
                        if (size == 0L) {
                            check(dest.createNewFile())
                        } else {
                            val copy =
                                file.inputStream().use { input ->
                                    input.digestTo(dest) { n -> tick("Copying PSP folder", bytes - size + n) }
                                }
                            require(copy == hash) { "PSP folder changed while copying." }
                        }
                    }
                }
            }
        }
        require(source.readText() == manifest(entries)) { "PSP folder changed. Select the complete package again." }
        if (destination != null)require(source.readText() == destination.readText())
    }
}
