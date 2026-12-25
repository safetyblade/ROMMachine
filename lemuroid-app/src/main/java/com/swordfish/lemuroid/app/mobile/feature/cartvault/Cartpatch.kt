package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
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
    )

internal fun systems(ext: String) =
    GameSystem.all().filter {
        ext in formats && ext in it.supportedExtensions && NativeGameSystems.active(it.id.dbname) &&
            (ext != "iso" || it.id.dbname in setOf("gc", "ps2", "psp", "psx", "scd"))
    }

internal fun patchable(game: Game): Boolean {
    val uri = Uri.parse(game.fileUri)
    return uri.scheme in setOf("file", "content") && uri.fragment == null &&
        !com.swordfish.lemuroid.lib.storage.local.ArchiveReader.isArchiveUri(uri) &&
        systems(File(game.fileName).extension.lowercase()).any { it.id.dbname == game.systemId }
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

internal class Editions(context: Context, val db: RetrogradeDatabase) {
    val root = File(context.noBackupFilesDir, "cartpatch")
    private val dao = db.gameDao()

    fun file(game: Game): File {
        require(UUID.fromString(game.cartridgeId).toString() == game.cartridgeId)
        val ext = File(game.fileName).extension
        require(ext in formats && game.fileName == "edition-${game.cartridgeId}.$ext")
        return File(File(root, game.cartridgeId), game.fileName).also {
            require(Uri.fromFile(it).toString() == game.fileUri && it.canonicalFile == it.absoluteFile)
        }
    }

    fun owns(game: Game) = game.fileName.startsWith("edition-") && runCatching { file(game) }.isSuccess

    // An unregistered directory may be detached. Only reclaim work with our pending marker.
    suspend fun recover() {
        check(root.isDirectory || root.mkdirs())
        for (dir in root.listFiles().orEmpty()) {
            if (dir.canonicalFile != dir.absoluteFile) continue
            if (dir.name == "incoming") {
                check(dir.deleteRecursively())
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

    suspend fun publish(
        source: Uri,
        delta: Uri,
        ext: String,
        system: String,
        title: String,
        base: Game?,
        previous: Game?,
        open: (Uri) -> InputStream,
        report: (String) -> Unit,
        choice: PatchChoice? = null,
        reviewed: PatchBase? = null,
    ): Game {
        require(title.isNotBlank() && systems(ext).any { it.id.dbname == system })
        require(source != delta) { "Choose a separate patch file." }
        if (base != null) {
            val current = dao.selectByCartridgeId(base.cartridgeId)
            check(current?.fileUri == source.toString() && current.systemId == system && patchable(current)) {
                "Library source changed. Select the base cartridge again."
            }
        }
        val job = currentCoroutineContext()
        val work = File(root, "incoming")
        check(work.mkdir())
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
            val input = File(work, "base")
            val patch = File(work, "patch")
            check(work.usableSpace > 65 * MB) { "Insufficient staging storage" }
            if (reviewed != null && choice != null) {
                check(work.usableSpace >= choice.needed(reviewed)) { "Free more space before installing." }
            }
            report("Validating original")
            val src = open(source).use { it.digestTo(input) { n -> tick("Reading original", n) } }
            checkRaw(input)
            val original =
                reviewed ?: input.inputStream().use {
                    PatchInputs.base("base.$ext", it) { job.ensureActive() }
                }
            require(original.sha256 == src) { "The original changed. Select it again." }
            val selected =
                open(delta).use {
                    PatchInputs.read(it, choice?.label ?: "patch", work, choice, ::tick).single()
                }
            require(choice == null || selected == choice) { "Patch changed. Select the modification again." }
            val diff = selected.hash
            val problem = selected.mismatch(original)
            require(problem == null) { problem.orEmpty() }
            require(original.detected == null || original.detected == system) { "Select the detected console." }
            require((system == "gc") == (original.detected == "gc")) { "Check the GameCube disc header." }
            require(selected.remix == null || (ext == "z64" && system == "n64")) { "Select a USA Z64 game." }
            check(work.usableSpace >= selected.target + 64 * MB) { "Insufficient output storage." }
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
            report("Applying ${selected.format}")
            PatchDecoder().decode(input, patch, out) { offset ->
                tick("Applying patch", offset)
                job.isActive
            }
            report("Verifying output")
            checkRaw(out)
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
            val digest = out.inputStream().use { it.digestTo(null) { n -> tick("Verifying output", n) } }
            require(digest != src) { "Patch made no changes" }
            check(input.delete() && patch.delete())
            File(work, "receipt").writeText(listOf(system, src, diff, digest).joinToString("\n"))
            if (previous == null) File(work, "registering").writeText(id)
            job.ensureActive()
            report("Registering cartridge")
            job.ensureActive()
            return withContext(NonCancellable) {
                val backup = File(root, "$id.old")
                if (live.exists()) check(previous != null && live.renameTo(backup))
                try {
                    check(work.renameTo(live))
                    if (previous == null) check(dao.insert(listOf(game)).single() > 0)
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
