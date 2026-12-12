package com.swordfish.lemuroid.lib.saves.safesave

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.mods.ModArchive
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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
        XBOX("Xbox UDATA save group ZIP", true),
        XBOX_360("Xbox 360 profile saved game package", false),
        PS3("PS3 selected user savedata ZIP", true),
        VITA("PS Vita native user savedata ZIP", true),
        PC("PC / DOS dedicated progress ZIP", true),
        ;

        val requiresCartridge: Boolean get() = this == WII_U || this == PC

        val privateRoot: Boolean get() = this in setOf(WII_U, XBOX, XBOX_360, PS3, VITA, PC)
    }

    data class Target internal constructor(
        val family: Family,
        val relativePath: String,
        val cartridgeId: String?,
        val systemRoot: Boolean = false,
    )

    private const val VITA_USERS = "cartdeck/vita-owner/vita/ux0/user"
    private val vitaComponent = Regex("[A-Za-z0-9_-]{1,64}")

    private fun vitaArchivePrefix(target: Target): String {
        if (target.family != Family.VITA) return ""
        val path = target.relativePath.split('/')
        val nativeUser = path[path.size - 3]
        return "vita/$nativeUser/${path.last()}/"
    }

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
            target.family.privateRoot -> context.filesDir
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
                    (
                        (p.size == 5 && rawCard.matches(p.last())) ||
                            (
                                p.size == 7 && p[4] in setOf("USA", "EUR", "JAP") &&
                                    p[5] in setOf("Card A", "Card B") && p.last().endsWith(".gci", true)
                            )
                    )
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
            Family.XBOX ->
                !target.systemRoot && target.cartridgeId == null && p.size == 7 &&
                    p.take(5) == listOf("native", "xbox", "hdd", "Partition1", "UDATA") &&
                    hex8.matches(p[5]) && validComponent(p[6])
            Family.XBOX_360 ->
                !target.systemRoot && target.cartridgeId == null && p.size == 7 &&
                    p.take(3) == listOf("native", "xbox360", "content") &&
                    p[3].matches(Regex("[0-9A-F]{16}")) && p[3] != "0000000000000000" &&
                    hex8.matches(p[4]) && p[4] != "FFFE07D1" && p[5] == "00000001"
            Family.PS3 -> {
                val home =
                    when (p.getOrNull(2)) {
                        "armsx3" -> listOf("native", "ps3", "armsx3", "guest", "dev_hdd0", "home")
                        "rpcs3-libretro" ->
                            listOf("native", "ps3", "rpcs3-libretro", "system", "rpcs3", "dev_hdd0", "home")
                        else -> return false
                    }
                !target.systemRoot && target.cartridgeId == null && p.size == home.size + 3 &&
                    p.take(home.size) == home && p[home.size].matches(Regex("[0-9]{8}")) &&
                    p[home.size] != "00000000" && p[home.size + 1] == "savedata"
            }
            Family.VITA ->
                !target.systemRoot && target.cartridgeId == null && p.size == 8 &&
                    p.take(5).joinToString("/") == VITA_USERS && vitaComponent.matches(p[5]) &&
                    p[6] == "savedata" && vitaComponent.matches(p[7])
            Family.PC ->
                !target.systemRoot && target.cartridgeId != null && p.size == 4 &&
                    p[0] == "pc" && p[1] == "00000000-0000-4000-8000-000000000001" &&
                    p[2] == target.cartridgeId && runCatching { requireCartridgeUuid(p[2]) }.isSuccess &&
                    p[3] == "progress"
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
                Family.XBOX -> listOf("native/xbox/hdd/Partition1/UDATA" to false)
                Family.XBOX_360 -> {
                    val xuid = currentXuid(context) ?: return emptyList()
                    listOf("native/xbox360/content/$xuid" to false)
                }
                Family.PS3 ->
                    listOf("armsx3", "rpcs3-libretro").mapNotNull { engine ->
                        val storage = Ps3Storage(context.filesDir, engine)
                        val user = storage.profiles().singleOrNull { it.selected } ?: return@mapNotNull null
                        val directory = File(storage.guest, "dev_hdd0/home/${user.id}/savedata")
                        directory.relativeTo(context.filesDir).invariantSeparatorsPath to false
                    }
                Family.VITA -> listOf(VITA_USERS to false)
                Family.PC -> {
                    val id = requireCartridgeUuid(requireNotNull(cartridgeId))
                    val store = PcCartridgeStore(context.filesDir)
                    val entry = store.entries().singleOrNull { it.id.toString() == id } ?: return emptyList()
                    val progress = store.workspace(entry).progress.relativeTo(context.filesDir).invariantSeparatorsPath
                    listOf(progress to false)
                }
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
                    Family.XBOX -> 2
                    Family.XBOX_360 -> 3
                    Family.PS3 -> 1
                    Family.VITA -> 3
                    Family.PC -> 0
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
                    target.family == Family.XBOX_360 -> {
                        if (input.length() !in 0x3ADL..LIMIT) return false
                        val magic = ByteArray(4).also(input::readFully).toString(Charsets.US_ASCII)
                        if (magic != "CON ") return false
                        input.seek(0x344)
                        if (input.readInt() != 1) return false
                        input.seek(0x360)
                        val title = "%08X".format(input.readInt())
                        input.seek(0x3A9)
                        title.equals(target.relativePath.split('/')[4], true) && input.readInt() == 0
                    }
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
                if (family.privateRoot != (base == context.filesDir.canonicalFile)) continue
                val id =
                    when (family) {
                        Family.WII_U -> parts.getOrNull(3)
                        Family.PC -> parts.getOrNull(2)
                        else -> null
                    }
                if (!family.directory && matches(Target(family, path, id, system))) return true
                if (family.directory) {
                    for (end in 1 until parts.size) {
                        val group = parts.take(end).joinToString("/")
                        if (matches(Target(family, group, id, system)) &&
                            safeRelative(parts.drop(end).joinToString("/")) &&
                            (family != Family.PC || pcProgressFile(parts.drop(end).joinToString("/")))
                        ) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    /** The provisioned offline XUID must already exist; never create or switch an account during import. */
    private fun currentXuid(context: Context): String? =
        runCatching {
            val root = context.filesDir.canonicalFile
            val marker = safeFile(root, "native/xbox360/profile/player-one.xuid")
            if (!marker.isFile || marker.length() !in 16L..18L) return null
            val xuid = marker.readText().trim()
            if (!xuid.matches(Regex("[0-9A-F]{16}")) || xuid in setOf("0000000000000000", "FFFFFFFFFFFFFFFF")) {
                return null
            }
            val account = safeFile(root, "native/xbox360/content/$xuid/FFFE07D1/00010000/$xuid/Account")
            xuid.takeIf { account.isFile && account.length() >= 0x194 }
        }.getOrNull()

    private fun packageProfile(file: File): List<Byte> =
        RandomAccessFile(file, "r").use {
            it.seek(0x371)
            ByteArray(8).also(it::readFully).toList()
        }

    private fun ps3SaveIdentity(directory: File): Map<String, String> {
        val sfo = safeFile(directory, "PARAM.SFO")
        val pfd = safeFile(directory, "PARAM.PFD")
        require(sfo.isFile && sfo.length() in 20L..1048576L && pfd.isFile && pfd.length() > 0)
        val bytes = sfo.readBytes()
        val fields = checkNotNull(Ps3Metadata.fields(bytes)) { "Invalid PS3 save metadata" }
        require(fields["CATEGORY"] == "SD" && !fields["SAVEDATA_DIRECTORY"].isNullOrBlank())
        // Account and PARAMS can be binary PSF fields. Preserve them rather than
        // relying only on the text parser or claiming that PFD signatures were checked.
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val keys = buffer.getInt(8)
        val values = buffer.getInt(12)
        val count = buffer.getInt(16)
        val identity = fields.filterKeys { it in setOf("CATEGORY", "SAVEDATA_DIRECTORY", "ACCOUNT_ID", "TITLE_ID") }
        val result = identity.toMutableMap()
        repeat(count) { index ->
            val offset = 20 + index * 16
            val key = keys + (buffer.getShort(offset).toInt() and 65535)
            var end = key
            while (end < values && bytes[end] != 0.toByte()) end++
            val name = bytes.copyOfRange(key, end).toString(Charsets.US_ASCII)
            if (name in setOf("ACCOUNT_ID", "PARAMS", "PARAMS2")) {
                val size = buffer.getInt(offset + 4)
                val start = values + buffer.getInt(offset + 12)
                require(size in 0..1048576 && start >= values && start <= bytes.size - size)
                result["binary:$name"] =
                    bytes.copyOfRange(start, start + size).joinToString("") { "%02x".format(it.toInt() and 255) }
            }
        }
        return result
    }

    private fun pcProgressFile(path: String): Boolean =
        safeRelative(path) && path.substringAfterLast('.', "").lowercase() in setOf("sav", "srm", "save", "sgm")

    private fun receipt(target: Target): BoundSaveRestore.NativeReceipt =
        BoundSaveRestore.NativeReceipt(
            ownerId = PlayerProfile.LEGACY_OWNER_ID,
            family = target.family.name,
            relativePath = target.relativePath,
            cartridgeId = target.cartridgeId,
            systemRoot = target.systemRoot,
        )

    /** Re-resolve the exact saved group and reject added files, changed owner or moved storage. */
    internal fun matchesReceipt(
        context: Context,
        receipt: BoundSaveRestore.NativeReceipt,
        files: List<File>,
    ): Boolean =
        runCatching {
            if (receipt.family == "PLAY") {
                return@runCatching PlayFolderCards.matchesReceipt(context, receipt, files)
            }
            val family = Family.valueOf(receipt.family)
            val target = Target(family, receipt.relativePath, receipt.cartridgeId, receipt.systemRoot)
            if (target !in discover(context, family, receipt.cartridgeId)) return@runCatching false
            val destination = safeFile(root(context, target), target.relativePath)
            if (!family.directory) {
                files == listOf(destination)
            } else {
                var visited = 0
                val actual =
                    destination.walkTopDown().onEnter {
                        require(it == it.canonicalFile)
                        require(it.relativeTo(destination).invariantSeparatorsPath.split('/').size < 16)
                        true
                    }.filter {
                        require(++visited <= 1024 && it == it.canonicalFile)
                        it.isFile
                    }.toSet()
                actual == files.toSet()
            }
        }.getOrDefault(false)

    /** Export the same native target that import accepts, never an entire console environment. */
    fun exportExisting(
        context: Context,
        target: Target,
        destination: File,
    ) {
        check(!BoundSaveRestore.recoveryPending(context))
        require(target in discover(context, target.family, target.cartridgeId)) {
            "Native save destination has changed"
        }
        require(destination == destination.canonicalFile && destination.isFile)
        val source = safeFile(root(context, target), target.relativePath)
        if (!target.family.directory) {
            require(cardValid(target, source))
            val hash = ModFiles.sha256(source)
            source.inputStream().use { require(ModFiles.copyBounded(it, destination, LIMIT) == source.length()) }
            check(ModFiles.sha256(destination) == hash)
            return
        }
        require(source.isDirectory)
        if (target.family == Family.PS3) ps3SaveIdentity(source)
        var visited = 0
        var bytes = 0L
        val files =
            source.walkTopDown().onEnter {
                require(it == it.canonicalFile)
                require(it.relativeTo(source).invariantSeparatorsPath.split('/').size < 16)
                true
            }.filter {
                require(++visited <= 1024 && it == it.canonicalFile)
                require(it.isFile || it.isDirectory)
                it.isFile
            }.map { file ->
                val path = file.relativeTo(source).invariantSeparatorsPath
                require(safeRelative(path) && (target.family != Family.PC || pcProgressFile(path)))
                require(file.length() <= LIMIT - bytes)
                bytes += file.length()
                path to file
            }.toList()
        require(files.isNotEmpty() && files.size <= 512)
        require(bytes <= LIMIT - 1024 * 1024)
        val prefix = vitaArchivePrefix(target)
        val hashes = files.associate { (name, file) -> prefix + name to ModFiles.sha256(file) }
        ZipOutputStream(destination.outputStream()).use { zip ->
            // No high-compression ratio surprises when this backup is re-imported.
            zip.setLevel(0)
            files.forEach { (name, file) ->
                zip.putNextEntry(ZipEntry(prefix + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        val inspector =
            ModArchive(
                ModArchive.Limits(entries = 512, compressedBytes = LIMIT, expandedBytes = LIMIT, ratio = 2000),
            )
        val extracted = inspector.extract(destination, context.cacheDir.canonicalFile, ::safeRelative)
        try {
            val readback =
                extracted.walkTopDown().filter { it.isFile }.associate {
                    it.relativeTo(extracted).invariantSeparatorsPath to ModFiles.sha256(it)
                }
            check(readback == hashes) { "Native backup verification failed" }
        } finally {
            extracted.deleteRecursively()
        }
    }

    /** Exact existing save-group shape only; never delete unrecognised files or create foreign title roots. */
    fun importExisting(
        context: Context,
        target: Target,
        source: File,
    ): Int {
        check(!BoundSaveRestore.recoveryPending(context))
        require(matches(target))
        if (target.family.privateRoot) {
            require(target in discover(context, target.family, target.cartridgeId)) {
                "Native owner or storage destination changed"
            }
        }
        val destination = safeFile(root(context, target), target.relativePath)
        if (!target.family.directory) {
            require(cardValid(target, destination) && cardValid(target, source)) { "Invalid native card format" }
            if (target.family == Family.XBOX_360) {
                require(packageProfile(destination) == packageProfile(source)) { "Saved game profile differs" }
            } else {
                require(destination.length() == source.length()) { "Card size differs from the existing card" }
            }
            if (target.relativePath.endsWith(".gci", true)) {
                fun code(file: File): List<Byte> =
                    RandomAccessFile(file, "r").use { input -> ByteArray(6).also(input::readFully).toList() }
                require(code(destination) == code(source)) { "GCI game identity differs" }
            }
            val kind =
                if (target.family == Family.XBOX_360) {
                    CartSaveArchive.Kind.GAME_SAVE
                } else {
                    CartSaveArchive.Kind.MEMORY_CARD
                }
            val artifact = CartSaveArchive.artifact(kind, source)
            BoundSaveRestore(context).restore(
                listOf(BoundSaveRestore.Replacement(destination, source, artifact)),
                nativeReceipt = receipt(target),
            )
            return 1
        }
        require(destination.isDirectory)
        val inspector =
            ModArchive(
                ModArchive.Limits(entries = 512, compressedBytes = LIMIT, expandedBytes = LIMIT, ratio = 2000),
            )
        val entries = inspector.inspect(source).filterNot { it.directory }
        val prefix = vitaArchivePrefix(target)
        require(entries.isNotEmpty() && entries.all { safeRelative(it.path) && it.path.startsWith(prefix) }) {
            "Archive does not match the selected native user and savedata group."
        }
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
        require(existing == entries.map { it.path.removePrefix(prefix) }.toSet()) {
            "Archive must match the existing save group's complete file set"
        }
        val stage = inspector.extract(source, context.cacheDir.canonicalFile, ::safeRelative)
        try {
            if (target.family == Family.PS3) {
                val old = ps3SaveIdentity(destination)
                require(old["SAVEDATA_DIRECTORY"] == destination.name && old == ps3SaveIdentity(stage)) {
                    "PS3 save metadata identity differs"
                }
            }
            if (target.family == Family.PC) {
                require(entries.all { pcProgressFile(it.path) }) {
                    "Only explicitly classified PC progress files are allowed"
                }
            }
            val replacements =
                entries.map { entry ->
                    val file = safeFile(stage, entry.path)
                    val live = safeFile(destination, entry.path.removePrefix(prefix))
                    require(live.isFile)
                    BoundSaveRestore.Replacement(
                        live,
                        file,
                        CartSaveArchive.artifact(CartSaveArchive.Kind.GAME_SAVE, file),
                    )
                }
            BoundSaveRestore(context).restore(replacements, nativeReceipt = receipt(target))
            return replacements.size
        } finally {
            stage.deleteRecursively()
        }
    }
}
