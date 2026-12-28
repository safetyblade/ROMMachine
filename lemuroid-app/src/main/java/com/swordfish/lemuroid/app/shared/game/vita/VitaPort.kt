package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Trusted release requirements only. Packages never grant themselves write access. */
internal object VitaPort {
    data class Recipe(
        val version: Int,
        val folder: String,
        val archive: String,
        val markers: List<String>,
        val releaseBytes: Long,
        val releaseDigest: String,
    )

    // https://github.com/DrDecki/supertux-vita/releases/tag/v1.0
    private val recipes =
        mapOf(
            "STUX00001" to
                Recipe(
                    1,
                    "supertux2",
                    "data.zip",
                    listOf(
                        "levels/",
                        "images/",
                    ),
                    327223403L,
                    "cf1e42040f206017d05009940fc8bedbd3459e770b892c8cc73a153e6c4ad0b4",
                ),
        )

    fun recipe(id: String) = recipes[id]

    private val protected =
        setOf(
            "user",
            "users",
            "saves",
            "save",
            "savedata",
            "screenshots",
            "screenshot",
            "autosave",
            "profiles",
            "progress",
            "config",
            "settings",
            "backups",
            "savegames",
        )

    fun personal(path: String) =
        path.split('/').any { it.lowercase() in protected } ||
            path.substringAfterLast('.').lowercase() in
            setOf(
                "sav",
                "srm",
                "cfg",
                "ini",
                "conf",
                "bak",
                "save",
                "sqlite",
                "savegame",
                "dsg",
                "esv",
                "db",
            ) ||
            path.substringAfterLast('/').lowercase() in setOf("controls.txt", "settings.json", "config.json")

    fun destination(
        id: String,
        name: String,
    ) {
        VitaGameData.folder(name)
        require(
            name.lowercase() !in protected +
                setOf(
                    "tai",
                    "ur0",
                    "vs0",
                    "os0",
                    "app",
                    "appmeta",
                    "patch",
                    "addcont",
                    "system",
                    "license",
                    "plugins",
                    "shacccg",
                    "pspemu",
                    "temp",
                    "trophy",
                ) &&
                !name.endsWith(
                    ".suprx",
                    true,
                ),
        ) {
            "Choose a dedicated resource directory, outside system, configuration and profile folders."
        }
        require(!name.matches(Regex("[a-zA-Z]{4}[0-9]{5}")) || name == id)
        require(
            recipes.none {
                    (owner, r) ->
                owner != id && name.equals(r.folder, true)
            },
        ) { "Reserved for another Vita port." }
    }

    fun allowedShared(
        id: String,
        name: String,
        nativeName: String,
    ) {
        destination(id, name)
        require(
            when (name.lowercase()) {
                "gtasa" -> id == VitaGameData.GTA && name == "gtasa"
                "mania", "sonicmania" -> VitaGameData.mania(nativeName) && name in setOf("Mania", "SonicMania")
                "dhewm3" -> VitaGameData.isDoom(nativeName) && name == "dhewm3"
                else -> true
            },
        ) { "This port directory is reserved. Check the selected title." }
    }

    fun exclusive(
        root: File,
        id: String,
        name: String,
    ): Boolean {
        val base = File(root, "cartdeck/vita-assets")
        require(base.absoluteFile == base.canonicalFile)
        val pending = File(root, "cartdeck/vita-data-install")
        require(pending.absoluteFile == pending.canonicalFile)
        if (pending.isDirectory &&
            requireNotNull(pending.listFiles()).any { other ->
                other.name != id && File(other, "shared").exists() &&
                    File(other, "destination").let {
                        it.isFile && it.readText().equals(name, true)
                    }
            }
        ) {
            return false
        }
        if (!base.exists()) return true
        return requireNotNull(base.listFiles()).none { owner ->
            val dir = File(owner, "data")
            require(dir.canonicalFile == dir.absoluteFile)
            owner.name != id && dir.exists() && requireNotNull(dir.list()).any { it.equals(name, true) }
        }
    }

    // Resolve only a single unambiguous root. Never flatten unrelated folders into one port.
    fun resolve(
        paths: List<List<String>>,
        id: String,
        bytes: Long,
    ): VitaGameData.Plan? {
        val first = paths.first()
        val start = first.indexOf("ux0")
        val r = recipe(id)

        fun plan(
            n: Int,
            shared: Boolean,
        ): VitaGameData.Plan {
            require(n < first.lastIndex) { "Choose the folder containing game resources." }
            val prefix = first.take(n + 1)
            require(
                paths.all {
                    it.size > prefix.size && it.take(prefix.size) == prefix
                },
            ) { "Select one resource destination at a time." }
            destination(id, first[n])
            return VitaGameData.Plan(paths.size, bytes, prefix.joinToString("/") + "/", first[n], shared)
        }
        if (start >= 0) {
            return when (first.getOrNull(start + 1)) {
                "data" -> plan(start + 2, true)
                "app" -> {
                    require(first.getOrNull(start + 2) == id) { "Package targets a different application." }
                    plan(start + 3, false)
                }
                else -> error("Only Vita application resources and port data are supported.")
            }
        }
        require(paths.none { "ux0" in it })
        if (r == null) {
            val common =
                first.dropLast(1).indices.takeWhile { i ->
                    paths.all { it.lastIndex > i && it[i] == first[i] }
                }
            // A port may itself contain data/textures. Strip only distribution wrappers here.
            val wrappers = setOf("release", "bundle", "package", "distribution", "download")
            val dataRoot =
                common.firstOrNull { n ->
                    first[n] == "data" && n <= 2 && first.take(n).all { it.lowercase() in wrappers }
                }
            if (dataRoot != null && dataRoot + 1 in common) {
                val n = dataRoot + 1
                if (n == 1 || first.first() != first[n]) return plan(n, true)
            }
            // A single top-level directory is a proposal only. Keep application Media conventions.
            if (common.isNotEmpty() && first.first() != id &&
                first.first().lowercase() !in
                setOf("media", "data", "assets", "resources", "files", "mods", "textures") &&
                runCatching { destination(id, first.first()) }.isSuccess
            ) {
                return plan(0, true)
            }
        }
        if (r != null) {
            val asset =
                paths.singleOrNull {
                    it.last() == r.archive
                } ?: error("Select the outer resource ZIP containing ${r.archive}.")
            val prefix = asset.dropLast(1)
            require(paths.all { it.take(prefix.size) == prefix }) { "Select only the port resource folder." }
            return VitaGameData.Plan(
                paths.size,
                bytes,
                if (prefix.isEmpty()) null else prefix.joinToString("/") + "/",
                r.folder,
                true,
            )
        }
        return null
    }

    fun valid(
        folder: File,
        r: Recipe,
        deep: Boolean = false,
        tick: () -> Unit = {},
    ): Boolean {
        val f = File(folder, r.archive)
        if (!f.isFile || f.canonicalFile != f.absoluteFile || !f.canRead()) return false
        return try {
            ZipFile(f).use { z ->
                require(z.size() in 1..50000)
                val pending = r.markers.toMutableSet()
                val seen = hashSetOf<String>()
                var remaining = 8L shl 30
                val buffer = ByteArray(65536)
                for (e in z.entries()) {
                    if (e.isDirectory) continue
                    require(e.name.length <= 1024 && e.size in 0..remaining && seen.add(e.name))
                    e.name.split('/').forEach { VitaGameData.segment(it) }
                    remaining -= e.size
                    if (e.size > 0)pending.removeAll { e.name.startsWith(it) }
                    if (!deep && pending.isEmpty()) return true
                    if (deep) {
                        val crc = CRC32()
                        var count = 0L
                        z.getInputStream(e).use { input ->
                            while (true) {
                                tick()
                                val n = input.read(buffer)
                                if (n < 0) break
                                count += n
                                require(count <= e.size)
                                crc.update(buffer, 0, n)
                            }
                        }
                        require(count == e.size && crc.value == e.crc)
                    }
                }
                pending.isEmpty()
            }
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
