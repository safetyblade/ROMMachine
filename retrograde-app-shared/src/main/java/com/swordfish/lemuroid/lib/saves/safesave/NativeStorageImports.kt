package com.swordfish.lemuroid.lib.saves.safesave

import android.content.Context
import com.swordfish.lemuroid.lib.mods.ModArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.io.RandomAccessFile

/**
 * P1B-05B: existing native save targets only. No arbitrary filesystem picker,
 * guessed cartridge mapping, firmware, installed titles, NAND image or conversion.
 * All operations must run under the legacy owner's SaveStorageLease.
 */
object NativeStorageImports {
    const val LIMIT = 128L * 1024 * 1024
    private const val MAX_TARGETS = 256
    private val component = Regex("[A-Za-z0-9_ .!()+@-]{1,128}")
    private val hex8 = Regex("[0-9a-fA-F]{8}")
    private val hex32 = Regex("[0-9a-fA-F]{32}")
    private val vmu = Regex("(?:[A-Za-z0-9_ .()+-]+[._])?(?:vmu_save_)?[A-D][12]\\.bin")
    private val rawCard = Regex("MemoryCard[AB](?:\\.(?:USA|EUR|JAP))?\\.raw")

    enum class Family(val label: String, val directory: Boolean) {
        DREAMCAST("Dreamcast VMU", false),
        GAMECUBE("GameCube card or GCI", false),
        WII("Wii title savedata ZIP", true),
        WII_U("Wii U user savedata ZIP", true),
        THREE_DS("Nintendo 3DS title savedata ZIP", true),
    }

    data class Target internal constructor(
        val family: Family,
        val relativePath: String,
        val cartridgeId: String?,
        val systemRoot: Boolean = false,
    )

    private fun validComponent(name: String): Boolean =
        component.matches(name) && name !in setOf(".", "..") && name == name.trim()

    private fun safeRelative(path: String): Boolean =
        path.length <= 1024 && path.split('/').size <= 24 && path.split('/').all(::validComponent)

    private fun safeFile(
        root: File,
        relative: String,
    ): File {
        require(safeRelative(relative))
        val file = File(root.canonicalFile, relative)
        require(file.canonicalFile == file) { "Native storage links are not supported" }
        return file
    }

    private fun root(
        context: Context,
        target: Target,
    ): File =
        when {
            target.family == Family.WII_U -> context.filesDir
            target.systemRoot -> DirectoriesManager(context).getSystemDirectory()
            else -> DirectoriesManager(context).getSavesDirectory()
        }

    private fun matches(target: Target): Boolean {
        if (!safeRelative(target.relativePath)) return false
        val p = target.relativePath.split('/')
        return when (target.family) {
            Family.DREAMCAST ->
                target.cartridgeId == null &&
                    if (target.systemRoot) {
                        p.size == 4 && p.take(3) == listOf("native", "dc", "dc") &&
                            p.last().matches(Regex("vmu_save_[A-D][12]\\.bin"))
                    } else {
                        p.size == 3 && p.take(2) == listOf("native", "dc") && vmu.matches(p.last())
                    }
            Family.GAMECUBE ->
                !target.systemRoot && target.cartridgeId == null &&
                    p.take(4) == listOf("native", "gc", "User", "GC") &&
                    ((p.size == 5 && rawCard.matches(p.last())) ||
                        (p.size == 7 && p[4] in setOf("USA", "EUR", "JAP") &&
                            p[5] in setOf("Card A", "Card B") && p.last().endsWith(".gci", true)))
            Family.WII ->
                !target.systemRoot && target.cartridgeId == null && p.size == 8 &&
                    p.take(5) == listOf("native", "wii", "User", "Wii", "title") &&
                    p[5] in setOf("00010000", "00010001", "00010004") && hex8.matches(p[6]) && p[7] == "data"
            Family.WII_U ->
                !target.systemRoot && target.cartridgeId != null && p.size == 13 &&
                    p.take(3) == listOf("native", "wiiu", "cartridges") &&
                    p[3] == target.cartridgeId && runCatching { requireCartridgeUuid(p[3]) }.isSuccess &&
                    p.subList(4, 10) == listOf("saves", "Cemu", "mlc01", "usr", "save", "00050000") &&
                    hex8.matches(p[10]) && p[11] == "user" && p[12].matches(Regex("8[0-9a-fA-F]{7}"))
            Family.THREE_DS -> {
                val start = if (p.take(2) == listOf("Citra", "Citra")) 2 else 1
                !target.systemRoot && target.cartridgeId == null && p.firstOrNull() == "Citra" &&
                    p.size == start + 9 && p[start] == "sdmc" && p[start + 1] == "Nintendo 3DS" &&
                    hex32.matches(p[start + 2]) && hex32.matches(p[start + 3]) &&
                    p[start + 4] == "title" && p[start + 5] == "00040000" &&
                    hex8.matches(p[start + 6]) && p[start + 7] == "data" && p[start + 8] == "00000001"
            }
        }
    }

    /** Bounded enumeration of only the known save namespaces. */
    fun discover(
        context: Context,
        family: Family,
        cartridgeId: String? = null,
    ): List<Target> {
        val roots =
            when (family) {
                Family.DREAMCAST -> listOf("native/dc" to false, "native/dc/dc" to true)
                Family.GAMECUBE -> listOf("native/gc/User/GC" to false)
                Family.WII -> listOf("native/wii/User/Wii/title" to false)
                Family.WII_U -> {
                    val id = requireCartridgeUuid(requireNotNull(cartridgeId))
                    listOf("native/wiiu/cartridges/$id/saves/Cemu/mlc01/usr/save/00050000" to false)
                }
                Family.THREE_DS -> listOf("Citra/sdmc/Nintendo 3DS" to false, "Citra/Citra/sdmc/Nintendo 3DS" to false)
            }
        val result = mutableListOf<Target>()
        for ((prefix, system) in roots) {
            val sample = Target(family, prefix, cartridgeId, system)
            val base = root(context, sample).canonicalFile
            val start = runCatching { safeFile(base, prefix) }.getOrNull() ?: continue
            if (!start.isDirectory) continue
            val depth =
                when (family) {
                    Family.DREAMCAST -> 1
                    Family.GAMECUBE, Family.WII, Family.WII_U -> 3
                    Family.THREE_DS -> 7
                }
            var visited = 0
            fun visit(
                file: File,
                remaining: Int,
            ) {
                if (++visited > 4096 || result.size >= MAX_TARGETS) return
                if (file.canonicalFile != file) return
                val target = sample.copy(relativePath = file.relativeTo(base).invariantSeparatorsPath)
                val correctType = if (family.directory) file.isDirectory else file.isFile
                if (matches(target) && correctType) {
                    if (family.directory || cardValid(target, file)) result += target
                    return
                }
                if (remaining <= 0 || !file.isDirectory) return
                file.listFiles()?.sortedBy { it.name }?.take(512)?.forEach { visit(it, remaining - 1) }
            }
            visit(start, depth)
        }
        return result.distinct().sortedBy { it.relativePath }
    }

    private fun cardValid(
        target: Target,
        file: File,
    ): Boolean =
        runCatching {
            if (!file.isFile || file.canonicalFile != file) return false
            RandomAccessFile(file, "r").use { input ->
                when {
                    target.family == Family.DREAMCAST -> {
                        if (input.length() != 131072L) return false
                        input.seek(255L * 512)
                        val magic = ByteArray(16)
                        input.readFully(magic)
                        magic.all { it == 0x55.toByte() }
                    }
                    target.relativePath.endsWith(".gci", true) -> {
                        if (input.length() < 64L) return false
                        val code = ByteArray(6)
                        input.readFully(code)
                        input.seek(0x38)
                        val blocks = input.readUnsignedShort()
                        code.all { it.toInt().toChar().isLetterOrDigit() && it.toInt() in 48..90 } &&
                            blocks > 0 && input.length() == 64L + blocks * 8192L
                    }
                    target.family == Family.GAMECUBE -> {
                        if (input.length() !in setOf(512L, 1024L, 2048L, 4096L, 8192L, 16384L).map { it * 1024 }) {
                            return false
                        }
                        val header = ByteArray(512)
                        input.readFully(header)
                        var sum = 0
                        var inverse = 0
                        for (i in 0 until 0x1fc step 2) {
                            val word = ((header[i].toInt() and 255) shl 8) or (header[i + 1].toInt() and 255)
                            sum = (sum + word) and 65535
                            inverse = (inverse + (word xor 65535)) and 65535
                        }
                        fun stored(i: Int) = ((header[i].toInt() and 255) shl 8) or (header[i + 1].toInt() and 255)
                        header.any { it != 0.toByte() } && header.any { it != (-1).toByte() } &&
                            stored(0x1fc) == (if (sum == 65535) 0 else sum) &&
                            stored(0x1fe) == (if (inverse == 65535) 0 else inverse)
                    }
                    else -> false
                }
            }
        }.getOrDefault(false)

    /** Narrow recovery allowlist; shared root identity is never inferred from filenames. */
    internal fun isNativeSavePath(
        context: Context,
        file: File,
    ): Boolean {
        val stores = DirectoriesManager(context)
        val roots =
            listOf(
                stores.getSavesDirectory().canonicalFile to false,
                stores.getSystemDirectory().canonicalFile to true,
                context.filesDir.canonicalFile to false,
            )
        for ((base, system) in roots) {
            if (!file.path.startsWith(base.path + File.separator) || file != file.canonicalFile) continue
            val path = file.relativeTo(base).invariantSeparatorsPath
            val parts = path.split('/')
            for (family in Family.entries) {
                if ((family == Family.WII_U) != (base == context.filesDir.canonicalFile)) continue
                val id = if (family == Family.WII_U) parts.getOrNull(3) else null
                if (!family.directory && matches(Target(family, path, id, system))) return true
                if (family.directory) {
                    for (end in 1 until parts.size) {
                        val group = parts.take(end).joinToString("/")
                        if (matches(Target(family, group, id, system)) &&
                            safeRelative(parts.drop(end).joinToString("/"))
                        ) return true
                    }
                }
            }
        }
        return false
    }

    /** Exact existing save-group shape only; never delete unrecognised files or create foreign title roots. */
    fun importExisting(
        context: Context,
        target: Target,
        source: File,
    ): Int {
        check(!BoundSaveRestore.recoveryPending(context))
        require(matches(target))
        val destination = safeFile(root(context, target), target.relativePath)
        if (!target.family.directory) {
            require(cardValid(target, destination) && cardValid(target, source)) { "Invalid native card format" }
            require(destination.length() == source.length()) { "Card size differs from the existing card" }
            if (target.relativePath.endsWith(".gci", true)) {
                fun code(file: File): List<Byte> =
                    RandomAccessFile(file, "r").use { input -> ByteArray(6).also(input::readFully).toList() }
                require(code(destination) == code(source)) { "GCI game identity differs" }
            }
            val artifact = CartSaveArchive.artifact(CartSaveArchive.Kind.MEMORY_CARD, source)
            BoundSaveRestore(context).restore(listOf(BoundSaveRestore.Replacement(destination, source, artifact)))
            return 1
        }
        require(destination.isDirectory)
        val inspector =
            ModArchive(
                ModArchive.Limits(entries = 512, compressedBytes = LIMIT, expandedBytes = LIMIT, ratio = 2000),
            )
        val entries = inspector.inspect(source).filterNot { it.directory }
        require(entries.isNotEmpty() && entries.all { safeRelative(it.path) })
        val existing = mutableSetOf<String>()
        var visited = 0
        destination.walkTopDown().onEnter { dir ->
            require(dir.canonicalFile == dir)
            require(dir.relativeTo(destination).invariantSeparatorsPath.split('/').size < 16)
            true
        }.forEach {
            require(++visited <= 1024 && it.canonicalFile == it)
            require(existing.size < 512)
            require(it.isFile || it.isDirectory)
            if (it.isFile) existing += it.relativeTo(destination).invariantSeparatorsPath
        }
        require(existing == entries.map { it.path }.toSet()) {
            "Archive must match the existing save group's complete file set"
        }
        val stage = inspector.extract(source, context.cacheDir.canonicalFile, ::safeRelative)
        try {
            val replacements =
                entries.map { entry ->
                    val file = safeFile(stage, entry.path)
                    val live = safeFile(destination, entry.path)
                    require(live.isFile)
                    BoundSaveRestore.Replacement(
                        live,
                        file,
                        CartSaveArchive.artifact(CartSaveArchive.Kind.GAME_SAVE, file),
                    )
                }
            BoundSaveRestore(context).restore(replacements)
            return replacements.size
        } finally {
            stage.deleteRecursively()
        }
    }
}
