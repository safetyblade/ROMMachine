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

    fun mania(name: String) = Regex("sonic[ _-]*mania", RegexOption.IGNORE_CASE).containsMatchIn(name)

    private val maniaFolders = setOf("Mania", "SonicMania")

    const val GTA = "GTASA0000"
    const val DOUBLE_DRAGON = "DDIV00001"

    private fun readable(path: File) =
        path.absoluteFile == path.canonicalFile && path.isFile && path.length() > 0L && path.canRead()

    private fun armLibrary(bytes: ByteArray): Boolean =
        bytes.size == 52 && bytes.take(7) == listOf<Byte>(127, 69, 76, 70, 1, 1, 1) &&
            bytes[16].toInt() == 3 && bytes[17].toInt() == 0 &&
            bytes[18].toInt() == 40 && bytes[19].toInt() == 0

    internal fun shaderHeader(input: java.io.InputStream): Boolean {
        val header = ByteArray(52)
        java.io.DataInputStream(input).readFully(header)
        return header.take(4) == listOf<Byte>(83, 67, 69, 0) || armLibrary(header)
    }

    private fun libraryHeader(input: java.io.InputStream): Boolean {
        val bytes = ByteArray(52)
        return runCatching {
            java.io.DataInputStream(input).readFully(bytes)
            armLibrary(bytes)
        }.getOrDefault(false)
    }

    data class Requirement(
        val name: String,
        val available: Boolean,
        val explanation: String,
        val source: String? = null,
        val canImport: Boolean = false,
    )

    data class SetupStatus(
        val installed: Boolean,
        val dataReadable: Boolean,
        val dataRequired: Boolean,
        val requirements: List<Requirement>,
    ) {
        val needsData: Boolean get() = dataRequired && !dataReadable
        val needsDependencies: Boolean get() = requirements.any { !it.available }
    }

    private fun configuredKernel(vita: File): List<String> {
        val config =
            listOf("ux0", "ur0").map { File(vita, "$it/tai/config.txt") }
                .firstOrNull { it.isFile }?.takeIf { readable(it) && it.length() <= 262144 }
        return config?.readLines().orEmpty().map { it.substringBefore('#').trim() }
            .dropWhile { it != "*KERNEL" }.drop(1).takeWhile { !it.startsWith("*") }
    }

    internal fun requirements(
        vita: File,
        id: String,
        nativeName: String = "",
    ): List<Requirement> {
        if (id != GTA && !isDoom(nativeName)) return emptyList()
        val result = mutableListOf<Requirement>()
        if (id == GTA) {
            val kernel = configuredKernel(vita)
            val managed = VitaDependencies.managed(vita)

            fun configured(plugin: String): Boolean =
                kernel.any { entry ->
                    val volume = entry.substringBefore(":tai/")
                    val name = entry.substringAfter(":tai/", "")
                    volume in setOf("ux0", "ur0") && name.equals(plugin, ignoreCase = true) &&
                        readable(File(vita, "$volume/tai/$name")) &&
                        (plugin != "kubridge.skprx" || VitaDependencies.validBridge(vita, "$volume/tai/$name"))
                }
            result +=
                Requirement(
                    "kubridge.skprx",
                    managed || configured("kubridge.skprx"),
                    "Kernel extension for the port. Engine loading is unverified; " +
                        "CARTDECK will not edit global kernel configuration.",
                    "https://github.com/TheOfficialFloW/kubridge/releases/",
                )
            result +=
                Requirement(
                    "fd_fix.skprx or rePatch",
                    kernel.none { it.endsWith("fd_fix.skprx", true) || it.endsWith("repatch.skprx", true) } ||
                        (configured("fd_fix.skprx") xor configured("repatch.skprx")),
                    "Vita3K retains open files on pause. Check conflicting or missing guest plugins.",
                    "https://github.com/TheOfficialFloW/FdFix/releases/",
                )
        }
        result +=
            Requirement(
                "libshacccg.suprx",
                VitaDependencies.valid(vita, VitaDependencies.shader) ||
                    (id == GTA && VitaDependencies.externalShader(vita)),
                "Vita graphics compiler. Import your own extracted library; " +
                    "a readable file is not proof of engine compatibility.",
                "https://samilops2.gitbook.io/vita-troubleshooting-guide/shader-compiler/extract-libshacccg.suprx",
                canImport = true,
            )
        if (id == GTA) {
            val lib = File(vita, "ux0/data/gtasa/libGTASA.so")
            result +=
                Requirement(
                    "ARMv7 libGTASA.so",
                    readable(lib) && lib.inputStream().use(::libraryHeader),
                    "Use Android v2.00 game files from your own copy in the gtasa folder; " +
                        "import through Add game data.",
                    "https://github.com/TheOfficialFloW/gtasa_vita",
                )
        }
        return result
    }

    fun launchIssue(
        vita: File,
        id: String,
    ): String? {
        if (id != GTA) return null
        val missing =
            requirements(vita, id).filterNot {
                it.available
            }.map { it.name } + gtaMissing(File(vita, "ux0/data/gtasa"))
        return if (missing.isEmpty()) {
            null
        } else {
            "GTA San Andreas cannot start. Missing or unconfigured: ${missing.joinToString()}. " +
                "Open Manage dependencies in CARTVAULT. Engine compatibility remains unverified."
        }
    }

    private fun gtaMissing(folder: File) =
        listOf(
            "data/gta.dat",
            "texdb/gta3.img",
        ).filterNot { readable(File(folder, it)) }

    private fun mediaReady(
        vita: File,
        id: String,
        assets: File,
    ): Boolean {
        if (!assets.isDirectory || assets.canonicalFile != assets.absoluteFile) return false
        if (id == GTA && (gtaMissing(assets).isNotEmpty() || !readable(File(assets, "libGTASA.so")))) return false
        if (assets.name in maniaFolders) {
            if (!readable(File(assets, "Data.rsdk"))) return false
            if (assets.name == "Mania" &&
                listOf("Game.suprx", "Settings.ini", "mods/modconfig.ini").any {
                    !readable(File(assets, it))
                }
            ) {
                return false
            }
        }
        val root = vita.parentFile?.parentFile?.parentFile ?: return false
        val index = inventory(root, id, assets.name, assets.parentFile?.name == "data")
        if (index.isFile) {
            return index.useLines { lines ->
                var count = 0
                lines.all { row ->
                    val file = File(assets, row.substringAfter('\t'))
                    count++
                    file.canonicalFile == file.absoluteFile &&
                        file.toPath().startsWith(assets.toPath()) &&
                        file.isFile &&
                        file.canRead()
                } && count > 0
            }
        }
        return assets.walkTopDown().maxDepth(32).onEnter {
            it.canonicalFile == it.absoluteFile
        }.any { readable(it) && it.name != "libGTASA.so" }
    }

    fun setupStatus(
        vita: File,
        id: String,
        nativeName: String = "",
    ): SetupStatus {
        requireNotNull(VitaLaunchContract.installedTitleUri(id))
        val game = File(vita, "ux0/app/$id")
        val assets =
            when {
                mania(nativeName) ->
                    maniaFolders.map {
                        File(vita, "ux0/data/$it")
                    }.firstOrNull { mediaReady(vita, id, it) } ?: File(vita, "ux0/data/SonicMania")
                id == GTA -> File(vita, "ux0/data/gtasa")
                isDoom(nativeName) -> File(vita, "ux0/data/dhewm3")
                else -> File(game, "Media")
            }
        return SetupStatus(
            readable(File(game, "eboot.bin")),
            mediaReady(vita, id, assets),
            mania(nativeName) || id == GTA || id == DOUBLE_DRAGON || isDoom(nativeName),
            requirements(vita, id, nativeName),
        )
    }

    fun verify(
        vita: File,
        id: String,
    ): String {
        val status = setupStatus(vita, id)
        require(status.installed) { "Application incomplete. Reinstall this title." }
        val media =
            when {
                status.dataReadable -> "Additional media readable."
                status.dataRequired -> "Media not found. Add required game data."
                else -> "No Media folder detected. Standalone games may not need one."
            }
        return "Application installed. $media"
    }

    /** Import only the specifically supported user-supplied shader library, not a global kernel plugin. */
    fun importShader(
        vita: File,
        sourceName: String,
        input: java.io.InputStream,
    ) {
        require(sourceName == "libshacccg.suprx") { "Choose libshacccg.suprx from your own Vita system files." }
        VitaDependencies.change(vita, VitaDependencies.shader, input, false)
    }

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
        require(name in maniaFolders || name == id || name == "dhewm3" || (id == GTA && name == "gtasa")) {
            "Choose the title ID or a registered Vita data folder."
        }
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

    private const val GTA_LIBRARY = "lib/armeabi-v7a/libGTASA.so"

    // Treat the owner-supplied Android package only as an archive. Ignore Android code and other ABIs.
    private fun assetPath(
        sourceName: String,
        entry: String,
    ): String? {
        if (!sourceName.endsWith(".apk", true)) return entry
        return when {
            entry == GTA_LIBRARY -> "libGTASA.so"
            entry.startsWith("assets/") -> entry.removePrefix("assets/")
            else -> null
        }
    }

    fun inspect(
        source: File,
        name: String,
        id: String,
        nativeName: String = "",
    ): Plan =
        ZipFile(source).use { zip ->
            val androidPackage = name.endsWith(".apk", true)
            if (androidPackage || name.endsWith(".obb", true)) {
                require(id == GTA) { "This Android data format is supported only for GTA San Andreas." }
                if (androidPackage) {
                    require(zip.getEntry(GTA_LIBRARY) != null) { "Use the ARMv7 Android v2.00 game package." }
                } else {
                    require(
                        name.lowercase().matches(Regex("(main|patch)[.]8[.]com[.]rockstargames[.]gtasa[.]obb")),
                    ) {
                        "Use main.8 or patch.8 from GTA San Andreas Android v2.00."
                    }
                }
            }
            require(zip.size() in 1..50000) { "Choose a ZIP containing 1–50,000 entries." }
            var bytes = 0L
            val files = mutableSetOf<String>()
            val titlePattern = Regex("[A-Z]{4}[0-9]{5}", RegexOption.IGNORE_CASE)
            val paths = mutableListOf<List<String>>()
            for (entry in zip.entries()) {
                val mapped = assetPath(name, entry.name) ?: continue
                if (mapped == "") continue
                val path = mapped.removeSuffix("/").split('/')
                require(path.size <= 32 && entry.name.length <= 1024) { "The ZIP folder structure is too deep." }
                path.forEach(::segment)
                require(entry.size in 0..(LIMIT - bytes) && entry.crc >= 0) { "Invalid ZIP or over 8 GiB expanded." }
                if (entry.isDirectory) continue
                if (path.first() == "__MACOSX" || path.last() == ".DS_Store") continue
                val gtaLibrary =
                    (androidPackage && entry.name == GTA_LIBRARY) ||
                        (
                            !androidPackage && id == GTA && entry.name in
                                setOf(
                                    "libGTASA.so", "gtasa/libGTASA.so", "data/gtasa/libGTASA.so",
                                    "ux0/data/gtasa/libGTASA.so",
                                )
                        )
                if (mania(nativeName) && entry.name in setOf("Mania/Game.suprx", "data/Mania/Game.suprx")) {
                    require(zip.getInputStream(entry).use(::shaderHeader)) { "Invalid Sonic Mania guest module" }
                } else if (gtaLibrary) {
                    require(zip.getInputStream(entry).use(::libraryHeader)) {
                        "Use the ARMv7 libGTASA.so from your Android v2.00 copy."
                    }
                } else {
                    require(path.last().substringAfterLast('.').lowercase() !in executable) {
                        "Unsupported module ${path.last()}. Import plugins in Firmware and Dependencies."
                    }
                }
                val scoped =
                    when {
                        id == GTA && entry.name.startsWith("ux0/data/gtasa/") -> path.drop(3)
                        id == DOUBLE_DRAGON && entry.name.startsWith("ux0/app/$id/Media/") -> path.drop(4)
                        else -> path
                    }
                require(scoped.none { it.lowercase() in reserved }) { "Protected Vita files cannot be replaced." }
                require(path.none { titlePattern.matches(it) && it != id }) { "Archive names another Vita title." }
                require(files.add(mapped.lowercase())) { "ZIP contains duplicate filenames." }
                bytes += entry.size
                paths.add(path)
            }
            require(bytes > 0) { "No game data found in this ZIP." }
            if (mania(nativeName)) {
                val wrapper =
                    listOf("SonicMania/", "data/SonicMania/", "Mania/", "data/Mania/").firstOrNull { prefix ->
                        paths.all { it.joinToString("/").startsWith(prefix) }
                    } ?: error("Select SonicMania or Mania without VPKs or optional plugins.")
                require(zip.getEntry(wrapper + "Data.rsdk")?.size?.let { it > 0 } == true) { "Missing Data.rsdk" }
                if (wrapper.endsWith("/Mania/") || wrapper == "Mania/") {
                    require(
                        listOf(
                            "Game.suprx",
                            "Settings.ini",
                            "mods/modconfig.ini",
                        ).all {
                            (zip.getEntry(wrapper + it)?.size ?: 0) > 0
                        },
                    ) { "Include Game.suprx, Settings.ini and mods/modconfig.ini from the matching Vita port" }
                }
                return@use Plan(paths.size, bytes, wrapper, wrapper.dropLast(1).substringAfterLast('/'))
            }
            if (id == GTA) {
                val prefix =
                    listOf("ux0/data/gtasa/", "data/gtasa/", "gtasa/").firstOrNull { wrapper ->
                        paths.all { it.joinToString("/").startsWith(wrapper) }
                    }
                require(paths.none { it.first() == "ux0" && prefix == null })
                require(
                    paths.all {
                        it.last() != "libGTASA.so" ||
                            it.joinToString("/").removePrefix(prefix.orEmpty()) == "libGTASA.so"
                    },
                ) { "Select the gtasa folder containing libGTASA.so." }
                return@use Plan(paths.size, bytes, prefix, "gtasa")
            }
            if (id == DOUBLE_DRAGON) {
                val wrapper = paths.first().dropLast(1).indexOfFirst { it.equals("Media", true) }
                if (wrapper >= 0) {
                    val prefix = paths.first().take(wrapper + 1).joinToString("/") + "/"
                    require(paths.all { it.joinToString("/").startsWith(prefix) }) {
                        "Choose just the Media folder or Media.zip for Double Dragon IV."
                    }
                    return@use Plan(paths.size, bytes, prefix, "Media")
                }
                // Loose contents of the Media directory can be supplied in a renamed archive.
                val prefix = "$id/".takeIf { paths.all { it.size > 1 && it.first() == id } }
                return@use Plan(paths.size, bytes, prefix, "Media")
            }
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
        replaceMedia: Boolean = false,
        progress: (Long, Long) -> Unit,
    ): Plan {
        recover(root, id)
        val application = app(root, id)
        if (id == GTA) require(shared && destination == "gtasa") { "Use ux0:data/gtasa for this port." }
        val title =
            if (shared) {
                require(
                    (
                        mania(nativeName) &&
                            destination in maniaFolders
                    ) ||
                        destination == id ||
                        (
                            id == GTA &&
                                destination == "gtasa"
                        ) ||
                        (destination == "dhewm3" && isDoom(nativeName)),
                ) {
                    "This data folder is not registered to the selected title."
                }
                dataRoot(application, id, destination)
            } else {
                application
            }
        val plan = inspect(source, name, id, nativeName)
        if (mania(nativeName)) require(shared && destination == plan.folder)
        if (id == GTA && name.endsWith(".obb", true)) {
            require(readable(File(title, "gtasa/libGTASA.so"))) {
                "Install the Android v2.00 APK assets first"
            }
        }
        if (id == GTA && name.startsWith("patch.", true) && name.endsWith(".obb", true)) {
            require(readable(File(title, "gtasa/texdb/gta3.img"))) { "Install main.8 before patch.8" }
        }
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
            val installed = mutableMapOf<String, Pair<Long, Long>>()
            val introduced = mutableMapOf<String, Long>()
            ZipFile(source).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory || entry.name.startsWith("__MACOSX/") ||
                        entry.name.substringAfterLast('/') == ".DS_Store"
                    ) {
                        continue
                    }
                    val mapped = assetPath(name, entry.name) ?: continue
                    val contents = mapped.removePrefix(plan.wrapper.orEmpty())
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
                    installed[relative] = written to crc.value
                    // Record newly published assets, including unfamiliar port data, but never
                    // claim configuration files: even an unchanged config remains owner data.
                    if (file.extension.lowercase() !in setOf("cfg", "ini", "sav") &&
                        file.name != "controls.txt"
                    ) {
                        introduced[relative] = crc.value
                    }
                    count++
                }
            }
            require(count == plan.count && done == plan.bytes)
            val index = inventory(root, id, destination, shared)
            if (target.exists()) {
                require(target.isDirectory) { "A file already occupies this destination." }
                val owned = mutableMapOf<String, Long>()
                if (replaceMedia && index.isFile) {
                    index.forEachLine { row -> owned[row.substringAfter('\t')] = row.substringBefore('\t').toLong() }
                }
                preserve(target, stage, target, owned)
                introduced.keys.removeAll { File(target, it).exists() && it !in owned }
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
                for ((relative, expected) in installed) {
                    val asset = File(target, relative)
                    check(
                        asset.canonicalFile == asset &&
                            asset.isFile &&
                            asset.length() == expected.first &&
                            checksum(asset) == expected.second,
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

    /** Only recorded, unchanged shared imports belonging exclusively to this title may be removed. */
    fun removeSharedImports(
        root: File,
        id: String,
        nativeName: String,
    ): Int {
        val names =
            buildList {
                add(id)
                if (mania(nativeName)) addAll(maniaFolders)
                if (id == GTA) add("gtasa")
                if (isDoom(nativeName)) add("dhewm3")
            }
        val records = File(root, "cartdeck/vita-assets")
        require(records.absoluteFile == records.canonicalFile)
        var removed = 0
        for (name in names) {
            val index = inventory(root, id, name, true)
            if (!index.isFile) continue
            val otherOwner =
                records.listFiles().orEmpty().any { owner ->
                    owner.name != id && File(owner, "data/$name").isFile
                }
            if (otherOwner) continue
            val target = File(root, "cartdeck/vita-owner/vita/ux0/data/$name")
            if (!target.exists()) continue
            removed += removeAssets(root, id, name, true, nativeName)
        }
        return removed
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
                require(
                    (
                        mania(nativeName) &&
                            name in maniaFolders
                    ) ||
                        name == id ||
                        (
                            id == GTA &&
                                name == "gtasa"
                        ) ||
                        (
                            name == "dhewm3" &&
                                isDoom(nativeName)
                        ),
                )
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
            preserve(target, stage, target, emptyMap())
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
        original: File,
        owned: Map<String, Long>,
    ) {
        for (item in requireNotNull(old.listFiles()) { "Existing data cannot be read safely." }) {
            require(!Files.isSymbolicLink(item.toPath())) { "Cannot merge symbolic links." }
            val next = File(staged, item.name)
            if (item.isDirectory) {
                require(next.isDirectory || next.mkdir()) { "Data file conflicts with an existing folder." }
                preserve(item, next, original, owned)
            } else {
                require(item.isFile)
                if (next.exists()) {
                    val recorded = owned[item.relativeTo(original).path]
                    val managed = recorded != null && recorded == checksum(item)
                    require(recorded == null || managed) { "Modified file preserved: ${item.name}" }
                    require(next.isFile && (managed || identical(item, next))) {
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
