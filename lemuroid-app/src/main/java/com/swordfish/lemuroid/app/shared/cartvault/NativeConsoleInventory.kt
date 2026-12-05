package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Storage
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import java.io.File
import java.util.UUID

/** Actual engine storage, not user-created virtual capacity or an entitlement claim. */
internal object NativeConsoleInventory {
    data class Volume(
        val label: String,
        val owner: String,
        val kind: VolumeKind,
        val present: Boolean,
        val bytes: Long?,
    )

    data class Ps3Title(
        val engine: String,
        val id: String,
        val title: String,
        val version: String?,
        val executablePresent: Boolean,
        val bytes: Long?,
    )

    fun usage(root: File): Long? {
        if (!root.exists()) return 0L
        if (root != root.canonicalFile) return null
        var examined = 0
        var bytes = 0L
        return runCatching {
            root.walkTopDown().onEnter {
                require(it == it.canonicalFile)
                require(it.relativeTo(root).invariantSeparatorsPath.split('/').size <= 32)
                true
            }.forEach {
                require(++examined <= 50000 && it == it.canonicalFile)
                require(it.isDirectory || it.isFile)
                if (it.isFile) bytes = Math.addExact(bytes, it.length())
            }
            bytes
        }.getOrNull()
    }

    fun volumes(
        context: Context,
        games: List<Game>,
    ): List<Volume> {
        val files = context.filesDir.canonicalFile
        val directories = DirectoriesManager(context)
        val saves = directories.getSavesDirectory().canonicalFile
        val system = directories.getSystemDirectory().canonicalFile
        return buildList {
            fun addVolume(
                label: String,
                owner: String,
                kind: VolumeKind,
                root: File,
            ) {
                val present = root.exists() && root == root.canonicalFile
                add(Volume(label, owner, kind, present, if (present) usage(root) else null))
            }

            addVolume("Flycast per-content storage", "Shared engine", VolumeKind.MEMORY_CARD, File(saves, "native/dc"))
            addVolume("Flycast system VMUs", "Shared engine", VolumeKind.MEMORY_CARD, File(system, "native/dc/dc"))
            addVolume(
                "Dolphin GameCube cards",
                "Shared engine",
                VolumeKind.MEMORY_CARD,
                File(saves, "native/gc/User/GC"),
            )
            addVolume(
                "Play! cards",
                "Shared engine",
                VolumeKind.MEMORY_CARD,
                File(saves, "native/ps2/Play Data Files/vfs"),
            )
            addVolume("Dolphin Wii NAND", "Shared engine", VolumeKind.VIRTUAL_NAND, File(saves, "native/wii/User/Wii"))
            addVolume("Citra SD storage", "Shared engine", VolumeKind.VIRTUAL_NAND, File(saves, "Citra"))
            addVolume("Original Xbox HDD", "Shared engine", VolumeKind.VIRTUAL_HDD, File(files, "native/xbox/hdd"))
            addVolume(
                "Xenia content storage",
                "Shared console",
                VolumeKind.VIRTUAL_HDD,
                File(files, "native/xbox360/content"),
            )
            for (engine in listOf("armsx3", "rpcs3-libretro")) {
                val storage = Ps3Storage(files, engine)
                addVolume("PS3 $engine HDD", "Engine-specific", VolumeKind.VIRTUAL_HDD, File(storage.guest, "dev_hdd0"))
            }
            games.forEach { game ->
                val id = runCatching { UUID.fromString(game.cartridgeId).toString() }.getOrNull()
                if (id == null || id != game.cartridgeId) return@forEach
                val cards = Armsx2Storage.paths(files, id).memcards
                if (cards.exists()) addVolume("ARMSX2 cards", game.displayName(), VolumeKind.MEMORY_CARD, cards)
                val nand = File(files, "native/wiiu/cartridges/$id/saves/Cemu/mlc01")
                if (nand.exists()) addVolume("Cemu NAND", game.displayName(), VolumeKind.VIRTUAL_NAND, nand)
            }
        }
    }

    private fun ps3Title(
        storage: Ps3Storage,
        directory: File,
        engine: String,
    ): Ps3Title? {
        if (!directory.isDirectory || directory != directory.canonicalFile) return null
        val metadata = File(directory, "PARAM.SFO")
        if (metadata != metadata.canonicalFile || metadata.length() !in 20L..1048576L) return null
        val title = Ps3Metadata.sfo(metadata.readBytes()) ?: return null
        if (title.id != directory.name) return null
        val executable = File(directory, "USRDIR/EBOOT.BIN")
        return Ps3Title(
            engine,
            title.id,
            title.name,
            title.version,
            executable.isFile && executable == executable.canonicalFile,
            usage(File(storage.guest, "dev_hdd0/game/${title.id}")),
        )
    }

    fun ps3Titles(files: File): List<Ps3Title> =
        listOf("armsx3", "rpcs3-libretro").flatMap { engine ->
            val storage = Ps3Storage(files.canonicalFile, engine)
            val root = File(storage.guest, "dev_hdd0/game")
            if (root != root.canonicalFile) return@flatMap emptyList()
            root.listFiles().orEmpty().take(2048).mapNotNull { ps3Title(storage, it, engine) }
        }

    data class ArchivedTitle(val engine: String, val name: String, val title: Ps3Title)

    fun archivedPs3Titles(files: File): List<ArchivedTitle> =
        listOf("armsx3", "rpcs3-libretro").flatMap { engine ->
            val storage = Ps3Storage(files.canonicalFile, engine)
            val root = File(storage.backups, "installed-titles")
            if (root != root.canonicalFile) return@flatMap emptyList()
            root.listFiles().orEmpty().take(2048).mapNotNull { directory ->
                if (!directory.name.matches(Regex("[A-Z]{4}[0-9]{5}-[0-9a-f-]{36}"))) return@mapNotNull null
                val id = directory.name.substringBefore('-')
                val sfo = File(directory, "PARAM.SFO")
                if (directory != directory.canonicalFile || sfo != sfo.canonicalFile ||
                    sfo.length() !in 20L..1048576L
                ) {
                    return@mapNotNull null
                }
                val title = Ps3Metadata.sfo(sfo.readBytes()) ?: return@mapNotNull null
                if (title.id != id) return@mapNotNull null
                val eboot = File(directory, "USRDIR/EBOOT.BIN")
                val entry = Ps3Title(engine, id, title.name, title.version, eboot.isFile, usage(directory))
                ArchivedTitle(engine, directory.name, entry)
            }
        }

    private fun treeHashes(root: File): Map<String, String> {
        require(root.isDirectory && root == root.canonicalFile)
        val entries = linkedMapOf<String, String>()
        var visited = 0
        root.walkTopDown().onEnter {
            require(it == it.canonicalFile)
            require(it.relativeTo(root).invariantSeparatorsPath.split('/').size <= 32)
            true
        }.forEach {
            require(++visited <= 50000 && it == it.canonicalFile)
            require(it.isFile || it.isDirectory)
            if (it != root) {
                val path = it.relativeTo(root).invariantSeparatorsPath
                entries[if (it.isDirectory) "$path/" else path] = if (it.isFile) ModFiles.sha256(it) else "directory"
            }
        }
        return entries
    }

    fun restorePs3Title(
        files: File,
        expected: ArchivedTitle,
    ) {
        val storage = Ps3Storage(files.canonicalFile, expected.engine)
        require(!storage.hasPendingFirmwareReplacement() && !Ps3PackageInstall.pending(storage))
        require(expected in archivedPs3Titles(files))
        val source = File(storage.backups, "installed-titles/${expected.name}")
        val target = File(storage.guest, "dev_hdd0/game/${expected.title.id}")
        require(target == target.canonicalFile && !target.exists())
        val hashes = treeHashes(source)
        check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
        check(source.renameTo(target))
        check(treeHashes(target) == hashes && !source.exists())
    }

    /** Archive a whole identified installed title, not individual unknown DLC files.
     * Never touch dev_hdd0/home, dev_flash, system directories or other engines.
     */
    fun archivePs3Title(
        files: File,
        expected: Ps3Title,
    ): String {
        val storage = Ps3Storage(files.canonicalFile, expected.engine)
        val source = File(storage.guest, "dev_hdd0/game/${expected.id}")
        require(expected.id.matches(Regex("[A-Z]{4}[0-9]{5}")))
        require(ps3Title(storage, source, expected.engine) == expected && expected.bytes != null)
        require(!storage.hasPendingFirmwareReplacement() && !Ps3PackageInstall.pending(storage))
        val archive = File(storage.backups, "installed-titles")
        require(archive == archive.canonicalFile)
        check(archive.isDirectory || archive.mkdirs())
        val destination = File(archive, "${expected.id}-${UUID.randomUUID()}")
        require(!destination.exists())
        val hashes = treeHashes(source)
        check(source.renameTo(destination)) { "Could not archive installed title; original retained" }
        check(destination.isDirectory && !source.exists() && treeHashes(destination) == hashes) {
            "Archive retained but verification incomplete"
        }
        return destination.name
    }
}
