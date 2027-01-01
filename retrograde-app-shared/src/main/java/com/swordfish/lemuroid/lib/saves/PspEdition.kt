package com.swordfish.lemuroid.lib.saves

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import java.io.File
import java.nio.file.Files
import java.util.UUID

/** Only CARTPATCH's private, receipt-bound PSP editions use this Memory Stick.
 * The two constant links contain no progress and are never taken from user input.
 */
object PspEdition {
    fun managed(
        context: Context,
        game: Game,
    ): Boolean {
        if (game.systemId != "psp" || !game.fileName.startsWith("edition-"))return false
        val id = game.cartridgeId
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id)return false
        val dir = File(context.noBackupFilesDir, "cartpatch/$id")
        return File(dir, "psp-receipt").exists() || File(dir, "psp-content").exists()
    }

    fun installation(
        context: Context,
        game: Game,
    ): File? {
        if (game.systemId != "psp" || !game.fileName.startsWith("edition-")) return null
        val id = game.cartridgeId
        if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false).not()) return null
        val dir = File(context.noBackupFilesDir.canonicalFile, "cartpatch/$id")
        val image = File(dir, game.fileName)
        val names = listOf("edition-$id.iso", "edition-$id.cso", "edition-$id.pspdir")
        if (game.fileName !in names || Uri.parse(game.fileUri).path?.let {
                File(it).canonicalFile
            } != image
        ) {
            return null
        }
        val receipt = File(dir, "psp-receipt")
        if (!receipt.exists() && !File(dir, "psp-content").exists()) return null
        check(image.isFile) { "Restore this PSP image in CARTPATCH." }
        check(receipt.isFile && receipt.canonicalFile == receipt && dir.canonicalFile == dir) {
            "Repair this PSP edition in CARTPATCH."
        }
        return dir
    }

    // No paths from a manifest, external storage, handler list or the player's Memory Stick.
    fun discDirectory(installation: File): File {
        val root = File(installation, "psp-content/disc")
        val game = File(root, "PSP_GAME")
        check(
            root.canonicalFile == root && game.canonicalFile == game && game.isDirectory &&
                root.list()?.all { it == "PSP_GAME" || it == "UMD_DATA.BIN" } == true &&
                listOf(File(root, "UMD_DATA.BIN"), File(game, "PARAM.SFO"), File(game, "SYSDIR/EBOOT.BIN")).all {
                    it.canonicalFile == it && it.isFile && it.length() > 0L
                },
        ) { "Incomplete or changed PSP folder. Repair this cartridge in CARTPATCH." }
        return root
    }

    fun stick(
        context: Context,
        game: Game,
        ownerRoot: File,
    ): File {
        val scope = UUID.nameUUIDFromBytes(ownerRoot.canonicalPath.toByteArray())
        val root = File(context.filesDir.canonicalFile, "cartpatch-sticks/${game.cartridgeId}/$scope")
        check(root.canonicalFile == root)
        return root
    }

    fun prepare(
        root: File,
        owner: File,
        installation: File,
    ): Boolean {
        val (id, plan) =
            File(installation, "psp-receipt").bufferedReader().use {
                require(it.readLine() == "PSP-1")
                val disc = checkNotNull(it.readLine())
                require(disc.isNotBlank())
                disc to checkNotNull(it.readLine())
            }
        val content = File(installation, "psp-content")
        check(content.isDirectory && content.canonicalFile == content)
        val psp = File(root, "PSP")
        check(psp.canonicalFile == psp && (psp.isDirectory || psp.mkdirs()))
        val data = PspSavedataAdapter.savedataRoot(root)
        require(data.isDirectory || data.mkdirs()) { "Unable to create PSP savedata folder." }
        check(data.canWrite()) { "The edition Memory Stick is read-only." }
        val enabled = !File(installation, "psp-disabled").exists()
        val packs = PspTexturePacks(root, installation)
        val textures = if (enabled) packs.target() else File(content, "PSP/TEXTURES")
        for (kind in listOf("TEXTURES", "GAME")) {
            val target = if (kind == "TEXTURES") textures else File(content, "PSP/$kind")
            val link = File(psp, kind)
            if (Files.isSymbolicLink(link.toPath())) {
                val old = Files.readSymbolicLink(link.toPath()).toFile()
                check(old == target || kind == "TEXTURES" && packs.owns(old))
                if (!enabled || !target.exists() || old != target) Files.delete(link.toPath())
            }
            if (enabled && target.isDirectory) {
                require(target.canonicalFile == target)
                if (!Files.isSymbolicLink(link.toPath())) {
                    if (link.isDirectory && link.list()?.isEmpty() == true) check(link.delete())
                    check(
                        !link.exists(),
                    ) { "Unexpected local $kind content. Keep the existing files and review the edition." }
                    Files.createSymbolicLink(link.toPath(), target.toPath())
                }
            }
        }
        prepareCheats(id, psp, content, enabled)
        val marker = File(root, "initial-progress")
        val live = PspSavedataAdapter.savedataRoot(root)
        val unused = !live.exists() || live.list()?.isEmpty() == true
        if (!marker.exists() || (marker.length() == 0L && unused)) {
            val seed = File(content, "PSP/SAVEDATA")
            val names =
                if (plan.isNotBlank()) {
                    listOf(plan)
                } else if (seed.isDirectory) {
                    requireNotNull(seed.list()).toList()
                } else {
                    emptyList()
                }
            val approvals = File(installation, "psp-save-names")
            val approved =
                if (plan.isEmpty() && unused && approvals.isFile) {
                    require(approvals.canonicalFile == approvals && approvals.length() <= 8L * 1024 * 1024)
                    approvals.readLines().toSet()
                } else {
                    emptySet()
                }
            seedProgress(if (plan.isNotBlank())owner else content, root, names, approved)
            if (names.isNotEmpty() && unused) {
                marker.writeText("verified")
            } else if (!marker.exists()) {
                check(marker.createNewFile())
            }
        }
        return enabled && textures.isDirectory
    }

    fun validCheatId(id: String) = id.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _-]{0,63}")) && id == id.trim()

    // PPSSPP can edit its INI. Keep each player's copy outside the immutable receipt tree.
    private fun prepareCheats(
        id: String,
        psp: File,
        content: File,
        enabled: Boolean,
    ) {
        if (!validCheatId(id)) return
        val source = File(content, "PSP/Cheats/$id.ini")
        val local = File(psp.parentFile, "edition-cheats.ini")
        val folder = File(psp, "Cheats")
        val link = File(folder, "$id.ini")
        val projected = File(psp.parentFile, ".cartdeck-cw/$id.active")
        if (folder.canonicalFile == folder && Files.isSymbolicLink(link.toPath()) &&
            Files.readSymbolicLink(link.toPath()) == projected.toPath()
        ) {
            Files.delete(link.toPath())
        }
        if (!source.exists() && !local.exists()) return
        check(folder.canonicalFile == folder && local.canonicalFile == local)
        check(!Files.isSymbolicLink(local.toPath()))
        if (Files.isSymbolicLink(link.toPath())) {
            check(Files.readSymbolicLink(link.toPath()) == local.toPath())
            if (!enabled || !source.exists()) Files.delete(link.toPath())
        }
        if (!enabled || !source.exists() || link.exists()) return
        check(source.isFile && source.canonicalFile == source && source.length() in 1..1048576L)
        check(folder.isDirectory || folder.mkdirs())
        if (!local.exists()) {
            val temp = File.createTempFile("cheats-", ".tmp", psp.parentFile)
            try {
                source.copyTo(temp, overwrite = true)
                check(temp.length() == source.length())
                Files.move(temp.toPath(), local.toPath())
            } finally {
                temp.delete()
            }
        }
        check(local.isFile)
        if (!Files.isSymbolicLink(link.toPath())) Files.createSymbolicLink(link.toPath(), local.toPath())
    }

    /** Probe the same filesystem operations as a native group, without opening any existing save. */
    fun checkMemoryStick(root: File): String {
        require(root.isAbsolute)
        val data = PspSavedataAdapter.savedataRoot(root)
        val system = File(data.parentFile, "SYSTEM")
        for (directory in listOf(data, system)) {
            check(directory.canonicalFile == directory && (directory.isDirectory || directory.mkdirs()))
        }
        val group = File(data, ".cartdeck-check-" + UUID.randomUUID())
        check(group.mkdir())
        val probe = File(group, "test.tmp")
        val published = File(group, "test.bin")
        try {
            val payload = byteArrayOf(0x50, 0x53, 0x50)
            probe.writeBytes(payload)
            check(probe.renameTo(published) && published.readBytes().contentEquals(payload))
        } finally {
            probe.delete()
            published.delete()
            check(group.delete())
        }
        return "hostWrite=verified freeMiB=" + data.usableSpace / 1048576
    }

    // Bounded, read-only metadata snapshot taken on the report worker. No group names leave the device.
    fun saveSummary(root: File): String {
        val data = PspSavedataAdapter.savedataRoot(root)
        if (!data.isDirectory) return "savedata=missing"
        var groups = 0
        var metadata = 0
        var blocked = 0
        var sampled = false
        Files.newDirectoryStream(data.toPath()).use { entries ->
            for ((index, entry) in entries.withIndex()) {
                if (index >= 128) {
                    sampled = true
                    break
                }
                if (Files.isSymbolicLink(entry)) continue
                val dir = entry.toFile()
                if (!dir.isDirectory || dir.name.startsWith("."))continue
                groups++
                val sfo = File(dir, "PARAM.SFO")
                if (!dir.canWrite() || Files.isSymbolicLink(sfo.toPath())) {
                    blocked++
                } else if (sfo.isFile && sfo.length() > 0) {
                    metadata++
                    if (!sfo.canWrite())blocked++
                }
            }
        }
        val free = data.usableSpace / 1048576
        return "groups=$groups metadata=$metadata blocked=$blocked limited=$sampled freeMiB=$free"
    }

    fun evidence(
        root: File,
        installation: File,
    ): String {
        val data = PspSavedataAdapter.savedataRoot(root)
        val file = File(installation, "psp-disc")
        val disc = if (file.isFile && file.length() <= 256)file.readText() else "disc=unrecorded"
        val verified = File(root, "initial-progress").length() > 0
        val state = if (data.list()?.isNotEmpty() == true)"populated" else "empty"
        val receipt = File(installation, "psp-install-v2")
        val evidence =
            if (receipt.isFile && receipt.length() in 1..2048 && receipt.canonicalFile == receipt) {
                receipt.readText().replace('\n', ' ')
            } else {
                ""
            }
        return "$disc scope=edition-player savedata=$state writable=${data.canWrite()} seedVerified=$verified $evidence"
            .trimEnd()
    }

    /** Only seed an empty edition. Never merge with live groups, including after a failed launch. */
    fun seedProgress(
        source: File,
        stick: File,
        names: List<String>,
        approved: Set<String> = emptySet(),
    ) {
        val live = PspSavedataAdapter.savedataRoot(stick)
        if (names.isEmpty() || (live.exists() && live.list()?.isEmpty() != true))return
        val temp = File(stick, "initial-staging")
        require(temp.canonicalFile == temp)
        if (temp.exists())check(temp.deleteRecursively())
        check(temp.mkdirs())
        for (name in names) {
            val group = PspSavedataAdapter.discover(source, name)
            val metadata = File(group.directory, "PARAM.SFO")
            require(
                group.totalBytes <= 512L * 1024 * 1024 && group.files.size <= 4096 && metadata.length() in 20..1048576,
            )
            val fields = com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata.fields(metadata.readBytes())
            require(fields?.get("CATEGORY") == "MS") { "Incompatible native PSP save group." }
            val declared = requireNotNull(fields?.get("SAVEDATA_DIRECTORY"))
            if (declared != name) {
                // Only the reviewed, byte-identical SFO may use its distributed folder name.
                require("${SafeSaveStore.sha256(metadata)} $name $declared" in approved) {
                    "PSP save names changed. Review the supplied save folders again."
                }
            }
            val dest = PspSavedataAdapter.destination(temp, name)
            if (dest.exists()) check(dest.deleteRecursively())
            for (file in group.files) {
                val copy = File(dest, PspSavedataAdapter.relativePath(group.directory, file))
                require(copy.canonicalFile == copy && stick.usableSpace > file.length() + 67108864L)
                file.copyTo(copy, overwrite = false)
                check(SafeSaveStore.sha256(copy) == SafeSaveStore.sha256(file))
                copy.setLastModified(file.lastModified())
            }
        }
        val stage = PspSavedataAdapter.savedataRoot(temp)
        check(stage.list()?.toSet() == names.toSet())
        if (live.exists())check(live.isDirectory && live.list()?.isEmpty() == true && live.delete())
        check(!live.exists() && stage.renameTo(live)) { "Could not activate the PSP save. Progress retained." }
    }
}
