package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Only title-scoped assets and registered port directories. Never unpack over the VPK or savedata. */
internal object VitaGameData {
    private const val LIMIT = 8L * 1024 * 1024 * 1024
    const val RESERVE = 256L * 1024 * 1024
    private val reserved = setOf("sce_sys", "sce_module", "sce_pfs", "eboot.bin", "savedata", "license", "ux0")
    private val executable = setOf("self", "suprx", "skprx", "vpk", "elf", "velf", "exe", "so")

    data class Plan(val count: Int, val bytes: Long, val wrapper: String?, val folder: String)

    fun isDoom(name: String) = Regex("potatoom|dhewm3|doom[ _-]*3", RegexOption.IGNORE_CASE).containsMatchIn(name)

    fun dependency(root: File): String {
        val path = File(root, "cartdeck/vita-owner/vita/ux0/data/libshacccg.suprx")
        val readable = path.canonicalFile == path.absoluteFile && path.isFile && path.canRead() && path.length() > 0
        return if (readable) {
            "libshacccg.suprx found. Native compatibility still needs a launch test."
        } else {
            "Missing or unreadable ux0:data/libshacccg.suprx. Supply the required runtime before playing."
        }
    }

    private fun dataRoot(
        app: File,
        id: String,
        name: String,
    ): File {
        require(name == id || name == "dhewm3") { "Choose the title ID or a registered Vita data folder." }
        val root = File(app.parentFile!!.parentFile, "data")
        require(root.canonicalFile == root.absoluteFile && (root.isDirectory || root.mkdir()))
        return root
    }

    fun segment(name: String): String {
        require(
            name.isNotBlank() && name.length <= 220 && name == name.trim() &&
                name != "." && !name.endsWith('.') && name.none { it.isISOControl() || it in "/\\:" },
        ) {
            "Unsafe ZIP path or destination. Choose a single folder name."
        }
        return name
    }

    fun folder(name: String): String {
        require(segment(name).lowercase() !in reserved && !name.startsWith('.')) {
            "Choose a game data folder outside the protected system files."
        }
        return name
    }

    fun inspect(
        source: File,
        name: String,
        id: String,
    ): Plan =
        ZipFile(source).use { zip ->
            require(zip.size() in 1..50000) { "Choose a ZIP containing 1–50,000 entries." }
            var bytes = 0L
            val files = mutableSetOf<String>()
            val titlePattern = Regex("[A-Z]{4}[0-9]{5}")
            val paths = mutableListOf<List<String>>()
            for (entry in zip.entries()) {
                val path = entry.name.removeSuffix("/").split('/')
                require(path.size <= 32 && entry.name.length <= 1024) { "The ZIP folder structure is too deep." }
                path.forEach(::segment)
                require(entry.size in 0..(LIMIT - bytes) && entry.crc >= 0) { "Invalid ZIP or over 8 GiB expanded." }
                if (entry.isDirectory) continue
                if (path.first() == "__MACOSX" || path.last() == ".DS_Store") continue
                require(
                    path.none { it.lowercase() in reserved } &&
                        path.last().substringAfterLast('.').lowercase() !in executable,
                ) {
                    "This ZIP contains application or protected files. Select supplementary data only."
                }
                require(files.add(entry.name.lowercase())) { "ZIP contains duplicate filenames." }
                if (titlePattern.matches(path.first())) {
                    require(path.first() == id) { "The archive names another Vita title. Select its cartridge." }
                }
                bytes += entry.size
                paths.add(path)
            }
            require(bytes > 0) { "No game data found in this ZIP." }
            val titlePrefix = if (paths.all { it.size > 1 && it.first() == id }) "$id/" else ""
            val base = if (titlePrefix.isEmpty()) 0 else 1
            val first = paths.first()[base]
            val common = paths.all { it.size > base + 1 && it[base] == first }
            val stem = name.substringBeforeLast('.')
            val known = first.equals(stem, true) || first.equals("Media", true)
            val wrapper = common && (known || titlePrefix.isNotEmpty())
            var prefix = titlePrefix + if (wrapper) "$first/" else ""
            if (wrapper) {
                while (paths.all { it.joinToString("/").startsWith("$prefix$first/") }) prefix += "$first/"
            }
            val suggested =
                when {
                    wrapper && first.equals("Media", true) && stem == "Media" -> stem
                    wrapper -> first
                    runCatching { folder(stem) }.isSuccess -> stem
                    else -> ""
                }
            Plan(paths.size, bytes, prefix.ifEmpty { null }, suggested)
        }

    private fun app(
        root: File,
        id: String,
    ): File {
        require(VitaLaunchContract.installedTitleUri(id) != null) { "Invalid Vita title ID." }
        val path = File(root, "cartdeck/vita-owner/vita/ux0/app/$id")
        require(path.absoluteFile == path.canonicalFile && path.isDirectory && File(path, "eboot.bin").isFile) {
            "This title is missing or unsafe. Refresh installed Vita games and check the selected cartridge."
        }
        return path
    }

    private fun work(
        root: File,
        id: String,
    ): File {
        require(VitaLaunchContract.installedTitleUri(id) != null)
        val dir = File(root, "cartdeck/vita-data-install/$id")
        require(dir.canonicalFile == dir.absoluteFile) { "Unsafe staging folder." }
        return dir
    }

    // Under the Vita process lease. If Android killed the app between renames restore the complete previous tree.
    fun recover(
        root: File,
        id: String,
    ) {
        val dir = work(root, id)
        if (!dir.exists()) return
        val backup = File(dir, "previous")
        if (backup.exists()) {
            val name = folder(File(dir, "destination").readText())
            val game = app(root, id)
            val parent = if (File(dir, "shared").exists()) dataRoot(game, id, name) else game
            val target = File(parent, name)
            require(target.canonicalFile == target && backup.canonicalFile == backup)
            check(!target.exists() || !File(dir, "incoming").exists()) {
                "Data changed while recovery was pending. Keep both copies and contact support."
            }
            check(target.isDirectory || backup.renameTo(target)) { "Recovery pending. Free storage and retry." }
        }
        check(dir.deleteRecursively()) { "Cannot clear the previous staging area. Free storage and retry." }
    }

    fun install(
        root: File,
        id: String,
        source: File,
        name: String,
        destination: String,
        shared: Boolean = false,
        nativeName: String = "",
        progress: (Long, Long) -> Unit,
    ): Plan {
        recover(root, id)
        val application = app(root, id)
        val title =
            if (shared) {
                require(destination == id || (destination == "dhewm3" && isDoom(nativeName))) {
                    "This data folder is not registered to the selected title."
                }
                dataRoot(application, id, destination)
            } else {
                application
            }
        val plan = inspect(source, name, id)
        val target = File(title, folder(destination))
        val skipRoot =
            ZipFile(source).use { zip ->
                zip.entries().asSequence().filterNot { it.isDirectory }.all {
                    it.name.removePrefix(plan.wrapper.orEmpty()).startsWith("$destination/", true)
                }
            }
        require(target.canonicalFile == target && !Files.isSymbolicLink(target.toPath())) {
            "This destination redirects outside the data folder. Choose a different folder."
        }
        require(title.list()?.none { it.equals(destination, true) && it != destination } == true) {
            "Use the existing data folder’s exact spelling."
        }
        require(root.usableSpace >= plan.bytes + RESERVE) { "Free space for the expanded ZIP plus 256 MiB." }
        val dir = work(root, id)
        val stage = File(dir, "incoming")
        check(stage.mkdirs()) { "Cannot create private staging storage." }
        try {
            val buffer = ByteArray(128 * 1024)
            var done = 0L
            var count = 0
            val installed = mutableMapOf<String, Long>()
            val introduced = mutableMapOf<String, Long>()
            ZipFile(source).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory || entry.name.startsWith("__MACOSX/") ||
                        entry.name.substringAfterLast('/') == ".DS_Store"
                    ) {
                        continue
                    }
                    val contents = entry.name.removePrefix(plan.wrapper.orEmpty())
                    val relative = if (skipRoot) contents.substringAfter('/') else contents
                    val file = File(stage, relative)
                    require(file.canonicalFile.toPath().startsWith(stage.toPath()))
                    file.parentFile?.mkdirs()
                    require(file.createNewFile()) { "Conflicting paths in ZIP." }
                    val crc = CRC32()
                    var written = 0L
                    zip.getInputStream(entry).use { input ->
                        file.outputStream().use { output ->
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                written += size
                                require(written <= entry.size) { "Invalid expanded size. Choose a clean ZIP." }
                                output.write(buffer, 0, size)
                                crc.update(buffer, 0, size)
                                done += size
                                progress(done, plan.bytes)
                            }
                        }
                    }
                    require(written == entry.size && crc.value == entry.crc) { "Damaged ZIP. Download it again." }
                    installed[relative] = written
                    if (file.extension.lowercase() in setOf("pk4", "pak", "ogg", "wav", "mp3", "png", "jpg", "mp4")) {
                        introduced[relative] = crc.value
                    }
                    count++
                }
            }
            require(count == plan.count && done == plan.bytes)
            val index = inventory(root, id, destination, shared)
            if (target.exists()) {
                require(target.isDirectory) { "A file already occupies this destination." }
                preserve(target, stage)
                introduced.keys.removeAll { File(target, it).exists() }
                if (index.isFile) {
                    index.forEachLine { row ->
                        introduced.putIfAbsent(row.substringAfter('\t'), row.substringBefore('\t').toLong())
                    }
                }
                if (shared) check(File(dir, "shared").createNewFile())
                File(dir, "destination").outputStream().use {
                    it.write(destination.toByteArray())
                    it.fd.sync()
                }
                check(target.renameTo(File(dir, "previous"))) { "Could not stage the existing data. Retry." }
            }
            val pendingIndex = File(dir, "assets")
            check(index.parentFile!!.isDirectory || index.parentFile!!.mkdirs())
            pendingIndex.bufferedWriter().use { out ->
                introduced.forEach { (key, crc) -> out.appendLine("$crc\t$key") }
            }
            check(stage.renameTo(target)) { "Could not publish game data. Check storage and retry." }
            try {
                check(target.isDirectory && File(application, "eboot.bin").isFile) {
                    "Game data published but the installation needs a Vita catalogue refresh."
                }
                // Open the published files through the same private ux0 tree used at launch.
                // An intact archive alone does not establish readable installed media.
                for ((relative, bytes) in installed) {
                    val asset = File(target, relative)
                    check(
                        asset.canonicalFile == asset && asset.isFile && asset.length() == bytes &&
                            asset.inputStream().use { bytes == 0L || it.read() >= 0 },
                    ) {
                        "Cannot read installed Vita data. Check storage and repair the installation."
                    }
                }
                check(pendingIndex.renameTo(index)) { "Cannot update the Vita data inventory." }
            } catch (error: Exception) {
                // Move only the just-published tree back to staging. recover restores any previous folder.
                check(target.renameTo(stage)) { "Cannot roll back the published Vita folder. Check storage." }
                throw error
            }
            return plan
        } finally {
            recover(root, id)
        }
    }

    // Only assets introduced by this installation are removable. Keep existing, changed and user files.
    private fun inventory(
        root: File,
        id: String,
        name: String,
        shared: Boolean,
    ): File {
        requireNotNull(VitaLaunchContract.installedTitleUri(id))
        val base = File(root, "cartdeck/vita-assets/$id/" + if (shared) "data" else "app")
        return File(base, folder(name)).also { require(it.absoluteFile == it.canonicalFile) }
    }

    private fun checksum(file: File): Long {
        val crc = CRC32()
        val buffer = ByteArray(128 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                crc.update(buffer, 0, count)
            }
        }
        return crc.value
    }

    fun removeAssets(
        root: File,
        id: String,
        name: String,
        shared: Boolean,
        nativeName: String,
    ): Int {
        recover(root, id)
        val game = app(root, id)
        val parent =
            if (shared) {
                require(name == id || (name == "dhewm3" && isDoom(nativeName)))
                dataRoot(game, id, name)
            } else {
                game
            }
        val target = File(parent, folder(name))
        val index = inventory(root, id, name, shared)
        require(index.isFile && target.isDirectory && target.absoluteFile == target.canonicalFile) {
            "No installed assets recorded for this destination."
        }
        val dir = work(root, id)
        val stage = File(dir, "incoming")
        check(stage.mkdirs())
        try {
            preserve(target, stage)
            var removed = 0
            index.forEachLine { row ->
                val relative = row.substringAfter('\t')
                relative.split('/').forEach(::segment)
                val asset = File(stage, relative)
                require(asset.canonicalFile == asset.absoluteFile)
                if (asset.isFile && checksum(asset) == row.substringBefore('\t').toLong()) {
                    check(asset.delete())
                    removed++
                }
            }
            if (removed > 0) {
                if (shared) check(File(dir, "shared").createNewFile())
                File(dir, "destination").outputStream().use {
                    it.write(name.toByteArray())
                    it.fd.sync()
                }
                check(target.renameTo(File(dir, "previous")))
                check(stage.renameTo(target))
            }
            index.delete()
            return removed
        } finally {
            recover(root, id)
        }
    }

    private fun preserve(
        old: File,
        staged: File,
    ) {
        for (item in requireNotNull(old.listFiles()) { "Existing data cannot be read safely." }) {
            require(!Files.isSymbolicLink(item.toPath())) { "Cannot merge symbolic links." }
            val next = File(staged, item.name)
            if (item.isDirectory) {
                require(next.isDirectory || next.mkdir()) { "Data file conflicts with an existing folder." }
                preserve(item, next)
            } else {
                require(item.isFile)
                if (next.exists()) {
                    require(next.isFile && identical(item, next)) {
                        "Different file already installed: ${item.name}. Choose matching data. No files replaced."
                    }
                } else {
                    Files.createLink(next.toPath(), item.toPath())
                }
            }
        }
    }

    private fun identical(
        a: File,
        b: File,
    ): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { left ->
            b.inputStream().buffered().use { right ->
                val x = ByteArray(65536)
                val y = ByteArray(65536)
                while (true) {
                    val size = left.read(x)
                    if (size != right.read(y)) return false
                    if (size < 0) return true
                    if (!x.contentEquals(y)) return false
                }
            }
        }
    }
}
