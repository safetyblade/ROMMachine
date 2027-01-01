package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer
import java.util.UUID

/** The managed stick is already scoped to a cartridge and player. No writes through PSP/TEXTURES. */
class PspTexturePacks(stick: File, private val installation: File) {
    data class Pack(val id: String, val label: String, val active: Boolean)

    data class Conflict(val count: Int, val example: String, val token: String)

    private val root = File(stick, ".texture-packs")
    private val catalog = File(root, "packs")
    private val current = File(root, "current")
    private val receipt = File(installation, "psp-receipt")
    private val base = File(installation, "psp-content/PSP/TEXTURES")
    private val disc by lazy {
        receipt.bufferedReader().use {
            check(it.readLine() == "PSP-1")
            checkNotNull(it.readLine()).also { id -> require(PspEdition.validCheatId(id)) }
        }
    }

    init {
        require(
            listOf(root, catalog, current).all { it.canonicalFile == it.absoluteFile },
        )
    }

    private fun key(path: String) = Normalizer.normalize(path, Normalizer.Form.NFC).lowercase()

    private fun folder(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(catalog, id).also { require(it.canonicalFile == it.absoluteFile) }
    }

    private fun state(): List<String> {
        if (!current.isFile)return emptyList()
        val lines = current.readLines()
        if (lines.size < 2 || lines[1] != SafeSaveStore.sha256(receipt))return emptyList()
        return lines.drop(2).onEach { check(folder(it).isDirectory) }
    }

    fun list(): List<Pack> {
        val active = state()
        return catalog.listFiles().orEmpty().filter { it.name.length == 36 }.map {
            val dir = folder(it.name)
            Pack(dir.name, File(dir, "label").readText(), dir.name in active)
        }.sortedBy { it.label }
    }

    // Move validated snapshots from the app's private staging directory. Publish in one rename.
    fun install(
        label: String,
        files: Map<String, File>,
    ): String {
        require(files.isNotEmpty() && files.size <= 50000)
        check(catalog.isDirectory || catalog.mkdirs())
        val id = UUID.randomUUID().toString()
        val temp = File(catalog, "pending-$id")
        check(temp.mkdir())
        try {
            val names = mutableSetOf<String>()
            for ((name, file) in files) {
                require(
                    name.split('/').all {
                        it.isNotBlank() && it != "." && it != ".." &&
                            it.none {
                                    c ->
                                c.isISOControl() || c in "\\:"
                            }
                    },
                )
                require(
                    names.add(key(name)) && file.isFile && file.canonicalFile == file.absoluteFile && file.length() > 0,
                )
                val out = File(temp, "assets/$name")
                check(out.parentFile!!.isDirectory || out.parentFile!!.mkdirs())
                check(file.renameTo(out))
            }
            File(temp, "label").writeText(label.take(160))
            check(temp.renameTo(folder(id)))
        } finally {
            temp.deleteRecursively()
        }
        return id
    }

    private fun entries(dir: File): Map<String, File> {
        if (!dir.exists())return emptyMap()
        val result = linkedMapOf<String, File>()
        dir.walkTopDown().onEnter {
            check(it.canonicalFile == it.absoluteFile)
            true
        }.onFail {
                _,
                e,
            ->
            throw e
        }.filter { it.isFile }.forEach {
            check(it.canonicalFile == it.absoluteFile)
            result[it.relativeTo(dir).invariantSeparatorsPath] = it
        }
        return result
    }

    /** Later layers win only after confirmation against this exact base and active order. */
    fun setEnabled(
        id: String,
        on: Boolean,
        approval: String? = null,
    ): Conflict? {
        require(folder(id).isDirectory)
        val previous = state()
        val order = (previous - id) + if (on) listOf(id) else emptyList()
        val hash = SafeSaveStore.sha256(receipt)
        val token = "$hash:$previous:$id"
        val paths = mutableMapOf<String, String>()
        val sources = linkedMapOf<String, File>()
        val originals = entries(File(base, disc))
        val byName = originals.keys.groupBy { key(it.substringAfterLast('/')) }
        for ((path, file) in originals) {
            paths[key(path)] = path
            sources[path] = file
        }
        val collisions = mutableListOf<String>()
        for (pack in order) {
            val touched = mutableSetOf<String>()
            val assets = entries(File(folder(pack), "assets"))
            check(assets.isNotEmpty())
            for ((relative, file) in assets) {
                val same = byName[key(file.name)].orEmpty()
                val path =
                    paths[key(relative)] ?: same.singleOrNull() ?: run {
                        require(same.isEmpty()) { "Multiple base files named ${file.name}. Import matching paths." }
                        relative
                    }
                require(touched.add(key(path))) { "Overlapping variants. Import each variant separately." }
                if (on && pack == id && path in sources)collisions += path
                paths[key(path)] = path
                sources[path] = file
            }
        }
        if (collisions.isNotEmpty() && token != approval)return Conflict(collisions.size, collisions.first(), token)
        val generation = UUID.randomUUID().toString()
        val view = File(root, "view-$generation")
        val tmp = File(root, "next-$generation")
        try {
            if (order.isNotEmpty()) {
                for ((path, file) in sources) {
                    val dest = File(view, "$disc/$path")
                    check(dest.parentFile!!.isDirectory || dest.parentFile!!.mkdirs())
                    Files.createSymbolicLink(dest.toPath(), file.toPath())
                }
            }
            tmp.writeText((listOf(generation, hash) + order).joinToString("\n"))
            Files.move(
                tmp.toPath(),
                current.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            tmp.delete()
            // Never follow asset links during rollback or retirement.
            val keep = current.firstLineOrNull()
            root.listFiles().orEmpty().filter { it.name.startsWith("view-") && it.name != "view-$keep" }.forEach {
                    old ->
                Files.walk(old.toPath()).use {
                        stream ->
                    stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
        return null
    }

    private fun File.firstLineOrNull() = if (isFile) bufferedReader().use { it.readLine() } else null

    fun remove(id: String) {
        if (id in state())setEnabled(id, false)
        check(folder(id).deleteRecursively())
    }

    internal fun target(): File {
        if (state().isEmpty()) return base
        val gen = UUID.fromString(current.firstLineOrNull())
        return File(root, "view-$gen").also { check(it.isDirectory && it.canonicalFile == it.absoluteFile) }
    }

    internal fun owns(path: File) =
        path == base || path.parentFile == root && path.name.matches(Regex("view-[a-f0-9-]{36}"))
}
