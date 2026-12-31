package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

internal const val MB = 1048576L
private val formats =
    setOf(
        "gb",
        "gbc",
        "gba",
        "nes",
        "sfc",
        "smc",
        "z64",
        "v64",
        "n64",
        "nds",
        "md",
        "gen",
        "sms",
        "gg",
        "pce",
        "a26",
        "a78",
        "ngp",
        "ngc",
        "ws",
        "wsc",
        "gcm",
        "iso",
        "cso",
        PspDirectory.EXT,
    )

internal fun systems(ext: String) =
    GameSystem.all().filter {
        if (ext == PspDirectory.EXT) {
            it.id.dbname == "psp" && NativeGameSystems.active("psp")
        } else {
            ext in formats && (ext != "cso" || it.id.dbname == "psp") &&
                ext in it.supportedExtensions && NativeGameSystems.active(it.id.dbname) &&
                (ext != "iso" || it.id.dbname in setOf("gc", "ps2", "psp", "psx", "scd"))
        }
    }

internal fun patchable(game: Game): Boolean {
    val uri = Uri.parse(game.fileUri)
    return uri.scheme in setOf("file", "content") && uri.fragment == null &&
        !com.swordfish.lemuroid.lib.storage.local.ArchiveReader.isArchiveUri(uri) &&
        (
            systems(File(game.fileName).extension.lowercase()).any { it.id.dbname == game.systemId } ||
                (
                    game.systemId == "gc" && File(game.fileName).extension.lowercase() in setOf("rvz", "gcz", "ciso") &&
                        systems("iso").any { it.id.dbname == "gc" }
                )
        )
}

internal fun editionId(
    system: String,
    source: String,
    delta: String,
) = UUID.nameUUIDFromBytes("cartpatch/$system/$source/$delta".toByteArray()).toString()

internal fun checkRaw(file: File) {
    require(file.length() > 0)
    val header =
        file.inputStream().use { input ->
            val bytes = ByteArray(8)
            val length = input.read(bytes)
            String(bytes, 0, length, Charsets.ISO_8859_1)
        }
    val compressed = listOf("PK\u0003\u0004", "7z¼¯", "Rar!", "MComprHD", "CISO", "WBFS", "\u001f\u008b")
    require(compressed.none { header.startsWith(it) }) {
        "Select an uncompressed single-file game"
    }
}

internal fun InputStream.digestTo(
    target: File?,
    tick: (Long) -> Unit,
): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val data = ByteArray(128 * 1024)
    var total = 0L
    target?.outputStream().use { output ->
        while (true) {
            val n = read(data)
            if (n < 0) break
            total += n
            require(total <= 8192 * MB) { "File exceeds 8 GiB" }
            if (total % MB < n && target != null) {
                check(
                    target.parentFile!!.usableSpace > 65 * MB,
                ) { "Insufficient storage" }
            }
            hash.update(data, 0, n)
            output?.write(data, 0, n)
            tick(total)
        }
    }
    require(total > 0) { "The provider returned an empty file. Download it locally and retry." }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

/** Caller owns the publication transaction. Archive and edition IDs are content derived. */
internal fun RetrogradeDatabase.insertManaged(game: Game): Int {
    check(inTransaction())
    val retired = retiredCartridgeDao()
    val prior = retired.selectAll().singleOrNull { it.cartridgeId == game.cartridgeId }
    if (prior != null) {
        check(prior.removedFiles == null && prior.systemId == game.systemId) {
            "Restore the existing cartridge from Game Library before installing again."
        }
        retired.delete(listOf(prior))
    }
    val candidate = prior?.restore(game)?.copy(title = game.title) ?: game
    return gameDao().insert(listOf(candidate)).single().toInt().also { check(it > 0) }
}

internal class Editions(context: Context, val db: RetrogradeDatabase) {
    private val originalRoot = File(context.noBackupFilesDir, "cartpatch")
    val root = File(context.noBackupFilesDir.canonicalFile, "cartpatch")
    private val dao = db.gameDao()

    fun file(game: Game): File {
        require(UUID.fromString(game.cartridgeId).toString() == game.cartridgeId) { "Invalid cartridge identity." }
        val ext = File(game.fileName).extension
        require(ext in formats && game.fileName == "edition-${game.cartridgeId}.$ext") {
            "Invalid managed filename for ${game.displayName()}."
        }
        return File(File(root, game.cartridgeId), game.fileName).also {
            val alias = File(File(originalRoot, game.cartridgeId), game.fileName)
            require(game.fileUri in setOf(Uri.fromFile(it).toString(), Uri.fromFile(alias).toString())) {
                "The managed location for ${game.displayName()} changed."
            }
            require(it.canonicalFile == it.absoluteFile) { "Unsafe managed path for ${game.displayName()}." }
        }
    }

    fun owns(game: Game) = game.fileName.startsWith("edition-") && runCatching { file(game) }.isSuccess

    // An unregistered directory may be detached. Only reclaim work with our pending marker.
    suspend fun recover() {
        check((root.isDirectory || root.mkdirs()) && root.canonicalFile == root) {
            "Cannot access private cartridge storage."
        }
        for (dir in root.listFiles().orEmpty()) {
            if (dir.canonicalFile != dir.absoluteFile) continue
            if (dir.name == "incoming") {
                check(dir.deleteRecursively())
                continue
            }
            if (dir.name.endsWith(".removing")) {
                val key = dir.name.removeSuffix(".removing")
                if (runCatching { UUID.fromString(key).toString() }.getOrNull() != key ||
                    !File(dir, "psp-receipt").isFile
                ) {
                    continue
                }
                val prior = dao.selectByCartridgeId(key)
                if (prior == null) {
                    check(dir.deleteRecursively())
                } else {
                    val original = file(prior).parentFile!!
                    check(!original.exists() && dir.renameTo(original))
                }
                continue
            }
            val id = dir.name.removeSuffix(".old")
            if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) continue
            val row = dao.selectByCartridgeId(id)
            val pending = File(dir, "registering")
            if (row == null) {
                if (pending.isFile && pending.readText() == id) check(dir.deleteRecursively())
                continue
            }
            check(owns(row))
            if (pending.exists()) check(pending.delete())
            val live = File(root, id)
            if (dir != live) check(if (live.exists()) dir.deleteRecursively() else dir.renameTo(live))
        }
    }

    suspend fun removePsp(game: Game) {
        val dir = file(game).parentFile!!
        check(game.systemId == "psp" && File(dir, "psp-receipt").isFile)
        val pending = File(root, game.cartridgeId + ".removing")
        check(!pending.exists() && dir.renameTo(pending))
        try {
            db.withTransaction {
                check(dao.selectByCartridgeId(game.cartridgeId)?.fileUri == game.fileUri)
                dao.delete(listOf(game))
                check(dao.selectByCartridgeId(game.cartridgeId) == null)
            }
        } catch (e: Throwable) {
            if (!dir.exists())pending.renameTo(dir)
            throw e
        }
        check(pending.deleteRecursively()) { "Edition removed. Open CARTPATCH again to finish cleanup." }
    }

    suspend fun publish(
        source: Uri,
        delta: Uri,
        ext: String,
        system: String,
        title: String,
        base: Game?,
        previous: Game?,
        session: PatchSession,
        report: (String) -> Unit,
        selected: PatchChoice,
        original: PatchBase,
        psp: PspPlan? = null,
    ): Game {
        report("Checking cartridge settings")
        require(title.isNotBlank() && systems(ext).any { it.id.dbname == system }) { "Check the title and console." }
        require(source != delta || psp?.image != null) { "Choose a separate patch file." }
        if (base != null) {
            val current = dao.selectByCartridgeId(base.cartridgeId)
            check(current?.fileUri == source.toString() && current.systemId == system && patchable(current)) {
                "Library source changed. Select the base cartridge again."
            }
        }
        val job = currentCoroutineContext()
        val work = File(root, "incoming")
        check(work.mkdir()) { "Cannot create private installation folder. Check storage and retry." }
        var last = ""

        fun tick(
            label: String,
            n: Long,
        ) {
            job.ensureActive()
            val msg = "$label · ${n / MB} MiB"
            if (msg != last) {
                last = msg
                report(msg)
            }
        }
        try {
            val (input, patch) = session.inputs(source, delta, original, selected)
            val publishFree = work.usableSpace
            var publishRequired = selected.needed(original) + (psp?.bytes ?: 0L)
            check(
                publishFree >= publishRequired,
            ) { "Free more space before installing." }

            fun verify(
                file: File,
                label: String,
                size: Long,
                hash: String,
            ) {
                val stage = "Checking staged $label"
                report(stage)
                val missing = "Private copy unavailable or changed. Select $label again."
                check(file.isFile && file.length() == size) { missing }
                val actual = file.inputStream().use { it.digestTo(null) { n -> tick(stage, n) } }
                check(actual == hash) { missing }
            }
            val resources = selected.format == "PSP"
            require(psp == null || (system == "psp" && selected in psp.patches))
            require(!resources || psp != null)
            if (ext == PspDirectory.EXT || input.extension == PspDirectory.EXT) {
                require(resources && ext == PspDirectory.EXT && input.extension == PspDirectory.EXT)
            }
            if (previous != null && (previous.fileName.endsWith(".pspdir") || ext == PspDirectory.EXT)) {
                require(File(previous.fileName).extension == ext) {
                    "Keep the same format for updates or create a separate cartridge."
                }
            }
            if (previous != null && psp != null) {
                require(
                    psp.replaceApproved,
                ) { "Review replacement of existing resources." }
            }
            if (resources) {
                require(input.isFile && input.length() == original.size) { "Select the original again." }
                requireNotNull(psp).validate(PspDisc.read(input))
            }
            val ups = selected.format == "UPS"
            if (ups) {
                check(input.length() == original.size && patch.length() == selected.bytes) {
                    "Staged UPS files changed. Select the original and patch again."
                }
            } else if (!resources) {
                verify(input, original.name, original.size, original.sha256)
            }
            if (!resources || ext != "cso") checkRaw(input)
            if (!ups && !resources) verify(patch, selected.label, selected.bytes, selected.hash)
            val src = original.sha256
            val diff = psp?.fingerprint(selected.hash) ?: selected.hash
            report("Matching ${selected.label} to ${original.name}")
            val problem = selected.mismatch(original)
            require(problem == null) { problem.orEmpty() }
            require(original.detected == null || original.detected == system) { "Select the detected console." }
            require((system == "gc") == (original.detected == "gc")) { "Check the GameCube disc header." }
            require(selected.remix == null || (ext == "z64" && system == "n64")) { "Select a USA Z64 game." }
            check(resources || work.usableSpace >= selected.target + 64 * MB) { "Insufficient output storage." }
            report("Preparing managed cartridge · $title")
            val id = previous?.cartridgeId ?: editionId(system, src, diff)
            val name = "edition-$id.$ext"
            val live = File(root, id)
            val uri = Uri.fromFile(File(live, name)).toString()
            val game =
                previous ?: Game(
                    fileName = name,
                    fileUri = uri,
                    title = title.trim(),
                    systemId = system,
                    developer = base?.developer,
                    coverFrontUrl = base?.displayCoverUrl(),
                    lastIndexedAt = System.currentTimeMillis(),
                    cartridgeId = id,
                )
            psp?.inventory?.let {
                require(previous != null && resources)
                it.checkCurrent(live, src)
            }
            if (previous != null && File(live, "psp-receipt").exists()) {
                require(psp != null) {
                    "Select a complete PSP modification to update this edition."
                }
            }
            check(file(game).name == name && game.systemId == system) { "Choose the original console and file type" }
            check(dao.selectByCartridgeId(id)?.id == previous?.id) { "Edition already installed or changed" }
            check(
                root.listFiles().orEmpty().none { dir ->
                    dir != live &&
                        File(dir, "receipt").let {
                            it.isFile &&
                                it.readLines().take(3) == listOf(system, src, diff)
                        }
                },
            ) { "This edition is already installed" }
            val out = File(work, name)
            report("Applying ${selected.label}")
            val upsDigest =
                if (resources) {
                    // The snapshot is app-owned and immutable. Never link the user's original.
                    runCatching { android.system.Os.link(input.path, out.path) }
                    if (!out.exists()) {
                        publishRequired += original.size
                        check(work.usableSpace >= original.size + (psp?.bytes ?: 0L) + 65 * MB) {
                            "Free space for a separate copy of ${(original.size + MB - 1) / MB} MiB."
                        }
                        input.inputStream().use {
                            require(
                                it.digestTo(out) { n -> tick("Copying PSP game", n) } == src,
                            )
                        }
                    }
                    null
                } else if (ups) {
                    UpsDecoder.decode(input, patch, out, 8L shl 30, src, selected.hash, ::tick)
                } else {
                    PatchDecoder().decode(input, patch, out) { offset ->
                        tick("Applying ${selected.label}", offset)
                        job.isActive
                    }
                    null
                }
            report("Verifying output")
            if (!resources || ext != "cso") checkRaw(out)
            require(selected.format == "IPS" || out.length() == selected.target) { "Incomplete output image." }
            java.io.RandomAccessFile(out, "r").use { f ->
                if (system == "gc") {
                    f.seek(28)
                    require(f.readInt() == 0xc2339f3d.toInt()) { "Patched GameCube header is invalid." }
                }
                if (ext == "z64") {
                    require(f.readInt() == 0x80371240.toInt()) { "Output is not a big-endian Nintendo 64 image." }
                }
                if (selected.remix != null) {
                    f.seek(16)
                    val expected =
                        if (selected.remix!!.endsWith(
                                "PAL60",
                            )
                        ) {
                            0x96d0976a2fb7654fUL.toLong()
                        } else {
                            0x34ee47491833c64cL
                        }
                    require(
                        f.readLong() == expected,
                    ) { "Smash Remix output header mismatch. Check the base and patch." }
                }
            }
            val digest =
                upsDigest ?: out.inputStream().use { it.digestTo(null) { n -> tick("Verifying output", n) } }
            require(resources || digest != src) { "Patch made no changes" }
            require(!resources || digest == src) { "PSP snapshot changed. Select the source again." }
            if (psp != null) {
                if (ext == PspDirectory.EXT) PspDirectory.verify(input, out, ::tick)
                val actual = PspDisc.read(out)
                if (previous != null) {
                    val old = File(live, "psp-receipt")
                    require(
                        old.isFile && old.useLines {
                            it.drop(1).firstOrNull()
                        } == actual.id,
                    ) { "Different PSP identity. Install a separate edition to protect existing progress." }
                }
                psp.deploy(work, actual, ::tick)
                psp.writeVerification(work, actual, out, digest, publishFree, publishRequired)
                if (psp.inventory != null && File(live, "psp-cheats-enabled").isFile) {
                    check(File(work, "psp-cheats-enabled").createNewFile())
                }
                if (File(live, "psp-disabled").exists()) check(File(work, "psp-disabled").createNewFile())
            }
            report("Writing cartridge receipt · $title")
            File(work, "receipt").writeText(listOf(system, src, diff, digest).joinToString("\n"))
            if (previous == null) File(work, "registering").writeText(id)
            job.ensureActive()
            report("Registering cartridge")
            job.ensureActive()
            return withContext(NonCancellable) {
                val backup = File(root, "$id.old")
                if (live.exists()) check(previous != null && live.renameTo(backup))
                try {
                    check(work.renameTo(live)) { "Cannot publish $title. Check free space and retry." }
                    if (previous == null) db.withTransaction { db.insertManaged(game) }
                } catch (e: Throwable) {
                    if (!work.exists()) live.renameTo(work)
                    if (backup.exists()) backup.renameTo(live)
                    throw e
                }
                File(live, "registering").delete()
                backup.deleteRecursively()
                checkNotNull(dao.selectByCartridgeId(id))
            }
        } finally {
            work.deleteRecursively()
        }
    }
}
