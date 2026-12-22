package com.swordfish.lemuroid.lib.game.rii

import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.scanner.NextGenDiscIdentity
import com.swordfish.lemuroid.lib.storage.scanner.WiiDiscIdentity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.InputStream
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream

object Riivolution {
    private const val PREFIX = "cartdeck-rii://installed/"

    fun installed(game: Game) = game.systemId == "wii" && game.fileUri.startsWith(PREFIX)

    fun directory(
        files: File,
        game: Game,
    ): File {
        require(
            installed(game) && game.fileUri == PREFIX + game.cartridgeId &&
                UUID.fromString(game.cartridgeId).toString() == game.cartridgeId,
        )
        return File(files, "riivolution/${game.cartridgeId}")
    }

    // Called under the idle lease with the committed Room row for this exact ID.
    fun recoverRegistration(
        files: File,
        id: String,
        row: Game?,
    ): Boolean {
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return false
        val dir = File(files.canonicalFile, "riivolution/$id")
        val marker = File(dir, ".registering")
        if (dir.canonicalFile != dir || marker.canonicalFile != marker || !marker.isFile ||
            marker.length() != 36L || marker.readText() != id
        ) {
            return false
        }
        if (row != null) {
            check(installed(row) && row.cartridgeId == id && row.fileUri == PREFIX + id)
            check(marker.delete())
            return false
        }
        dir.walkTopDown().onFail { _, cause -> throw cause }.forEach { check(it.canonicalFile == it) }
        check(dir.deleteRecursively())
        return true
    }

    fun saveDirectory(
        root: File,
        game: Game,
    ): File {
        if (!installed(game)) return root
        val target = directory(root, game)
        require(target.canonicalFile == File(root.canonicalFile, "riivolution/${game.cartridgeId}")) {
            "Invalid Wii storage path"
        }
        check(target.isDirectory || target.mkdirs()) { "Cannot create isolated Wii storage" }
        return target
    }

    fun cartridge(
        base: Game,
        name: String,
    ): Game {
        require(base.systemId == "wii" && !installed(base) && name.isNotBlank())
        val id = UUID.randomUUID().toString()
        return Game(
            fileName = "rii-$id.wiimod",
            fileUri = PREFIX + id,
            title = name,
            systemId = base.systemId,
            developer = base.developer,
            coverFrontUrl = base.displayCoverUrl(),
            lastIndexedAt = System.currentTimeMillis(),
            cartridgeId = id,
        )
    }

    // Kept in memory only for this manager session. Never trust a URI, ZIP size or stale cache marker.
    class Extraction internal constructor(
        private val root: File,
        private val hashes: Map<String, ByteArray>,
        private val directories: Set<File>,
        val bytes: Long,
    ) {
        fun verify(progress: (Int, Long) -> Unit = { _, _ -> }) {
            val invalid = "Staged files changed or are missing. Import the ZIP again."
            val buffer = ByteArray(65536)
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            var count = 0
            var processed = 0L
            require(root.isDirectory && root.canonicalFile == root) { invalid }
            val remainingDirectories = directories.toMutableSet()
            root.walkTopDown().onEnter {
                require(it.canonicalFile == it && remainingDirectories.remove(it)) { invalid }
                true
            }.filter { it.isFile }.forEach { file ->
                require(file.canonicalFile == file) { invalid }
                val expected = requireNotNull(hashes[file.relativeTo(root).path]) { invalid }
                file.inputStream().use { input ->
                    while (true) {
                        val length = input.read(buffer)
                        if (length < 0) break
                        processed += length
                        require(processed <= bytes) { invalid }
                        digest.update(buffer, 0, length)
                        progress(count, processed)
                    }
                }
                require(digest.digest().contentEquals(expected)) { invalid }
                progress(++count, processed)
            }
            require(remainingDirectories.isEmpty() && count == hashes.size && processed == bytes) { invalid }
        }
    }

    // Only create ordinary files inside a new private directory. Never restore ZIP permissions or links.
    fun extract(
        input: InputStream,
        directory: File,
        progress: (Int, Long) -> Unit = { _, _ -> },
    ): Extraction {
        require(directory.mkdirs()) { "Package already exists" }
        try {
            val root = File(directory, "package").canonicalFile.apply { check(mkdir()) }
            val seen = mutableSetOf<String>()
            val hashes = mutableMapOf<String, ByteArray>()
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            var files = 0
            var remaining = 16L shl 30
            val buffer = ByteArray(65536)
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    progress(files, (16L shl 30) - remaining)
                    val name = entry.name.removeSuffix("/")
                    val parts = name.split('/')
                    require(
                        name.length <= 768 && parts.size <= 32 &&
                            parts.none { it.isEmpty() || it == "." || it == ".." } &&
                            name.none { it == '\\' || it == ':' || it.isISOControl() },
                    ) { "Unsafe ZIP path" }
                    require(seen.size < 65536 && seen.add(name.lowercase())) { "Duplicate or excessive ZIP entries" }
                    val target = File(root, name)
                    require(target.canonicalPath == target.absolutePath) { "Unsafe package path" }
                    if (entry.isDirectory) {
                        require(zip.read() == -1 && (target.mkdirs() || target.isDirectory)) { "Invalid ZIP folder" }
                    } else {
                        target.parentFile!!.mkdirs()
                        require(target.createNewFile()) { "Duplicate file $name" }
                        target.outputStream().use { out ->
                            while (true) {
                                val n = zip.read(buffer)
                                if (n < 0) break
                                remaining -= n
                                require(remaining >= 0) { "Package exceeds 16 GiB" }
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                progress(files, (16L shl 30) - remaining)
                            }
                        }
                        hashes[name] = digest.digest()
                        progress(++files, (16L shl 30) - remaining)
                    }
                }
            }
            require(files > 0) { "Choose a Riivolution ZIP" }
            // Empty directories now affect compatibility. Verify them as well as file hashes on retries.
            val directories = root.walkTopDown().filter { it.isDirectory }.toSet()
            return Extraction(root, hashes, directories, (16L shl 30) - remaining)
        } catch (e: Exception) {
            directory.deleteRecursively()
            throw e
        }
    }

    data class Discovery(
        val detected: List<String>,
        val ignored: List<String>,
        val compatible: Int,
        val classifications: List<String> = emptyList(),
    ) {
        fun summary(): String {
            val names = ignored.take(3).joinToString()
            val patches = detected.take(3).joinToString()
            return "Patch configurations: ${detected.size} detected, $compatible compatible. " +
                (if (patches.isEmpty()) "" else "$patches. ") +
                "Metadata ignored: ${ignored.size}" + if (names.isEmpty()) "" else " ($names)"
        }
    }

    fun scan(
        directory: File,
        disc: WiiDisc,
        report: (Discovery) -> Unit = {},
    ): List<RiivolutionXml> {
        val root = File(directory, "package").canonicalFile
        require(root == File(directory.canonicalFile, "package") && root.isDirectory) { "Missing or unsafe package" }
        // Existing installations must launch with precisely the configurations selected at install time.
        val installedPaths =
            if (File(directory, "installation").isFile) {
                val saved = settings(directory)
                val count = saved.getProperty("count").toInt()
                require(count in 1..64) { "Invalid installation" }
                List(count) { saved.getProperty("xml$it") }.toSet()
            } else {
                null
            }
        val candidates =
            root.walkTopDown().onEnter {
                require(it.canonicalFile == it) { "Unexpected directory link in package" }
                true
            }.filter {
                it.isFile && it.extension.equals("xml", true) &&
                    !it.name.startsWith("._") && "__MACOSX" !in it.relativeTo(root).path.split('/') &&
                    (installedPaths == null || it.relativeTo(directory.canonicalFile).path in installedPaths)
            }.sortedBy { it.path }.toList()
        require(candidates.all { it.canonicalFile == it }) { "Unexpected XML link in package" }
        require(candidates.size <= 64 && candidates.sumOf { it.length() } <= 8L shl 20) {
            "Package exceeds 64 XML documents or 8 MiB of XML"
        }
        val detected = mutableListOf<String>()
        val ignored = mutableListOf<String>()
        val classifications = mutableListOf<String>()
        val matches = mutableListOf<RiivolutionXml>()
        val mismatches = mutableListOf<String>()
        try {
            for (file in candidates) {
                try {
                    val config = RiivolutionXml.read(file, disc, root)
                    val classification =
                        when {
                            config == null -> "Metadata ignored"
                            config.compatible -> "Compatible patch"
                            else -> "Incompatible patch · ${config.incompatibility}"
                        }
                    classifications += "${file.relativeTo(root)} · $classification"
                    if (config == null) {
                        ignored += file.name
                    } else {
                        detected += file.name
                        if (config.compatible) {
                            config.options
                            matches += config
                        } else {
                            mismatches += "${file.name} ${config.incompatibility}"
                        }
                    }
                } catch (error: Exception) {
                    throw IllegalArgumentException("${file.relativeTo(root)}: ${error.message ?: "Invalid XML"}", error)
                }
            }
        } finally {
            report(Discovery(detected, ignored, matches.size, classifications))
        }
        require(detected.isNotEmpty()) { "No wiidisc patch configuration found. Check the ZIP contents." }
        require(matches.isNotEmpty()) {
            "No compatible patch for ${disc.id}, disc ${disc.number}, revision ${disc.revision}. " +
                mismatches.take(3).joinToString(". ")
        }
        return matches
    }

    // Freeze the XML and the package inventory without hashing gigabytes of track data on each boot.
    private fun inventory(
        directory: File,
        includeDirectories: Boolean,
    ): String {
        val root = File(directory, "package").canonicalFile
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val files =
            root.walkTopDown().onEnter {
                require(it.canonicalFile == it) { "Unexpected directory link in package" }
                true
            }.filter { it.isFile || includeDirectories }.sortedBy { it.path }
        for (file in files) {
            require(file.canonicalFile == file) { "Unexpected file link in package" }
            val size = if (file.isDirectory) -1L else file.length()
            digest.update("${file.relativeTo(root).path}:$size\n".toByteArray())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun configure(
        directory: File,
        base: Game,
        disc: WiiDisc,
        selected: List<List<Int>>,
    ): List<String> {
        val configs = scan(directory, disc)
        val warnings = validate(configs, selected)
        val settings = Properties()
        settings.setProperty("base", base.cartridgeId)
        settings.setProperty("disc", disc.key)
        settings.setProperty("inventory", inventory(directory, includeDirectories = true))
        settings.setProperty("inventoryVersion", "2")
        settings.setProperty("count", configs.size.toString())
        configs.forEachIndexed { i, xml ->
            settings.setProperty("xml$i", xml.file.relativeTo(directory.canonicalFile).path)
            settings.setProperty("hash$i", xml.hash)
            settings.setProperty("choices$i", selected[i].joinToString(","))
        }
        val pending = File(directory, "installation.tmp")
        pending.outputStream().use { settings.store(it, null) }
        check(pending.renameTo(File(directory, "installation"))) { "Could not save patch choices" }
        return warnings
    }

    private fun validate(
        configs: List<RiivolutionXml>,
        selected: List<List<Int>>,
    ): List<String> {
        require(configs.size == selected.size) { "Changed XML selection. Review patch options." }
        val result = RiivolutionValidation()
        configs.zip(selected).forEach { (xml, indices) -> xml.validate(indices, result) }
        result.finish()
        return result.warnings
    }

    private fun settings(directory: File) =
        Properties().apply {
            val file = File(directory, "installation")
            require(file.isFile) { "Installation missing. Reimport the package." }
            file.inputStream().use { load(it) }
        }

    fun baseId(directory: File): String = settings(directory).getProperty("base")

    fun inspect(
        directory: File,
        disc: WiiDisc,
    ): Pair<List<RiivolutionXml>, List<List<Int>>> {
        val settings = settings(directory)
        require(settings.getProperty("disc") == disc.key) { "Restore the original disc region and revision" }
        val configs = scan(directory, disc)
        require(configs.size.toString() == settings.getProperty("count")) { "Missing XML. Reimport the package." }
        val selected =
            configs.mapIndexed { i, xml ->
                require(
                    settings.getProperty("xml$i") == xml.file.relativeTo(directory.canonicalFile).path &&
                        settings.getProperty("hash$i") == xml.hash,
                ) { "Changed XML. Reimport the package." }
                settings.getProperty("choices$i").split(',').map { it.toInt() }
            }
        val warnings = validate(configs, selected)
        val includeDirectories = settings.getProperty("inventoryVersion") == "2"
        require(settings.getProperty("inventory") == inventory(directory, includeDirectories)) {
            (listOf("Incomplete package. Reimport the original ZIP.") + warnings).joinToString("\n")
        }
        return configs to selected
    }

    fun prepare(
        directory: File,
        baseFile: File,
    ): File {
        require(baseFile.isFile && baseFile.extension.lowercase() in setOf("iso", "wbfs", "ciso", "rvz")) {
            "Restore the original Wii disc"
        }
        if (!baseFile.extension.equals("ciso", true)) {
            val identity =
                baseFile.inputStream().use {
                    WiiDiscIdentity.probe(baseFile.name, it.channel)
                }
            require(identity.platform == NextGenDiscIdentity.Platform.WII) {
                "Invalid or damaged Wii image. Restore the original disc."
            }
        }
        val disc = baseFile.inputStream().use(WiiDisc::read)
        val (configs, selected) = inspect(directory, disc)
        val descriptor =
            buildJsonObject {
                put("type", "dolphin-game-mod-descriptor")
                put("version", 1)
                put("base-file", baseFile.absolutePath)
                put(
                    "riivolution",
                    buildJsonObject {
                        put(
                            "patches",
                            JsonArray(
                                configs.zip(selected).map {
                                        (xml, choices) ->
                                    xml.descriptor(choices)
                                },
                            ),
                        )
                    },
                )
            }
        val path = File(directory, "launch.json")
        val pending = File(directory, "launch.tmp")
        pending.writeText(descriptor.toString())
        check(pending.renameTo(path)) { "Unable to write Dolphin descriptor" }
        return path
    }

    fun report(
        files: File,
        game: Game,
        status: String,
    ) {
        runCatching { File(directory(files, game), "status").writeText(status.take(512)) }
    }
}
