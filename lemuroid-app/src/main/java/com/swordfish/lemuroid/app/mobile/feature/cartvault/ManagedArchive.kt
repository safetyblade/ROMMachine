package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.DataFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal data class ArchiveGame(
    val name: String,
    val systems: List<GameSystem>,
    val sources: Map<String, ArchiveReader.Member>,
) {
    val bytes = sources.values.sumOf { it.size }
}

internal class ManagedArchive(private val context: Context, private val db: RetrogradeDatabase) {
    val stagedBytes get() = if (::image.isInitialized) image.length() else 0L
    private val session = File(context.cacheDir, "archive-review/" + UUID.randomUUID())
    private lateinit var image: File
    private val policy = StoragePolicy(context)
    private val reserve get() = policy.reserve
    private lateinit var archiveHash: String
    var retentionWarning = false
        private set
    private lateinit var sourceUri: Uri
    var skipped = 0
        private set

    fun close() {
        session.deleteRecursively()
        active.remove(session)
    }

    suspend fun inspect(
        uri: Uri,
        report: (String) -> Unit,
    ): List<ArchiveGame> {
        close()
        sourceUri = uri
        check(session.mkdirs()) { "Cannot create inspection storage." }
        active.add(session)
        skipped = 0
        val tmp = File(session, "source")
        try {
            report("Reading the selected document")
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
            input.buffered().use { stream ->
                stream.mark(8)
                val signature = ByteArray(6)
                java.io.DataInputStream(stream).readFully(signature)
                stream.reset()
                val ext =
                    when {
                        signature.take(4) == listOf<Byte>(80, 75, 3, 4) -> "zip"
                        signature.contentEquals(byteArrayOf(55, 122, -68, -81, 39, 28)) -> "7z"
                        else -> error("Choose a complete ZIP or 7z file. Split volumes are unsupported.")
                    }
                image = File(session, "source.$ext")
                archiveHash =
                    copy(stream, tmp, null, null) { report("Preparing $ext · ${it / 1048576} MiB") }
                        .joinToString("") { "%02x".format(it) }
            }
            check(tmp.renameTo(image)) { "Cannot stage the selected document." }
            report("Checking archive and disc families")
            val members = runInterruptible { ArchiveReader.inspect(image) }
            val siblings = members.groupBy { it.name.substringBeforeLast('/', "") }
            val games = mutableListOf<ArchiveGame>()
            for (folder in siblings.values) {
                val peer = folder.associateBy { it.name.substringAfterLast('/') }
                val used = mutableSetOf<String>()
                val descriptors = setOf("cue", "gdi", "m3u")
                for ((name, member) in peer.entries.sortedBy { if (it.key.endsWith(".m3u", true)) 0 else 1 }) {
                    currentCoroutineContext().ensureActive()
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (name.startsWith(".") || name in used) continue
                    if (ext in setOf("zip", "7z", "vpk", "apk", "exe", "raw", "wav")) continue
                    if (ext == "bin" &&
                        peer.keys.any { it.substringAfterLast('.').lowercase() in descriptors }
                    ) {
                        continue
                    }
                    val systems =
                        GameSystem.all().filter {
                            ext in it.supportedExtensions &&
                                it.id.dbname != "vita" && NativeGameSystems.active(it.id.dbname)
                        }
                    if (systems.isEmpty()) continue
                    val family = linkedMapOf<String, ArchiveReader.Member>()
                    val visiting = mutableSetOf<String>()

                    fun visit(
                        request: String,
                        depth: Int,
                    ) {
                        val actual = requireNotNull(DiscReferences.resolve(request, peer.keys))
                        require(depth <= 2 && visiting.add(actual) && family.size < 512)
                        require(!request.startsWith("."))
                        if (request in family) {
                            visiting.remove(actual)
                            return
                        }
                        val part = peer.getValue(actual)
                        if (actual.substringAfterLast('.').lowercase() in descriptors) {
                            require(part.size in 1..65536)
                            val bytes = ByteArray(part.size.toInt())
                            ArchiveReader.openEntry(context, Uri.fromFile(image), part.name).use {
                                java.io.DataInputStream(it).readFully(bytes)
                                require(it.read() == -1)
                            }
                            requireNotNull(
                                DiscReferences.parse(actual, bytes.decodeToString()),
                            ).forEach { visit(it, depth + 1) }
                        }
                        family[request] = part
                        visiting.remove(actual)
                    }
                    try {
                        visit(name, 0)
                    } catch (_: IllegalArgumentException) {
                        skipped++
                        continue
                    }
                    used.addAll(family.values.map { it.name.substringAfterLast('/') })
                    games += ArchiveGame(member.name, systems, family)
                }
            }
            check(games.isNotEmpty()) {
                "No supported games. Check the console format and keep all disc tracks beside each descriptor."
            }
            return games
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private suspend fun copy(
        input: java.io.InputStream,
        out: File,
        expected: Long?,
        crc: Long?,
        progress: (Long) -> Unit,
    ): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        val checksum = CRC32()
        var total = 0L
        val buffer = ByteArray(256 * 1024)
        out.outputStream().use { dst ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                check(n > 0 && total + n <= (expected ?: (32L shl 30))) { "Archive length exceeds safe limits." }
                if (total == 0L || total / 4194304 != (total + n) / 4194304) {
                    check(out.parentFile!!.usableSpace > reserve) { "Free more device storage and retry." }
                    progress(total + n)
                }
                hash.update(buffer, 0, n)
                if (crc != null) checksum.update(buffer, 0, n)
                dst.write(buffer, 0, n)
                total += n
            }
            dst.fd.sync()
        }
        check(total > 0 && (expected == null || total == expected) && (crc == null || checksum.value == crc)) {
            "Incomplete or damaged archive member. Obtain a complete copy."
        }
        return hash.digest()
    }

    fun openMember(name: String) = ArchiveReader.openEntry(context, Uri.fromFile(image), name)

    suspend fun restore(
        game: Game,
        selected: ArchiveGame,
        report: (String) -> Unit,
    ) {
        val live = requireNotNull(archiveDirectory(context, game))
        val root = requireNotNull(live.parentFile)
        check(
            GameProcessLock.withIdleAccess(context) {
                check(!live.exists() && db.gameDao().selectByCartridgeId(game.cartridgeId) == game)
                check(
                    root.parentFile!!.usableSpace >= selected.bytes + reserve,
                ) { "Free more destination storage for extraction and reserve." }
                root.mkdirs()
                val pending = File(root, ".pending-" + UUID.randomUUID())
                check(pending.mkdir())
                try {
                    val digest = MessageDigest.getInstance("SHA-256")
                    digest.update(game.systemId.toByteArray())
                    for ((name, member) in selected.sources) {
                        require(DiscReferences.safeName(name) && !name.startsWith("."))
                        val hash =
                            openMember(member.name).use {
                                copy(
                                    it,
                                    File(pending, name),
                                    member.size,
                                    null,
                                ) { done -> report("Restoring $name · ${done / 1048576} MiB") }
                            }
                        digest.update(hash)
                    }
                    check(UUID.nameUUIDFromBytes(digest.digest()).toString() == game.cartridgeId) {
                        "Archive revision changed. Select the exact original. Your cartridge is unchanged."
                    }
                    currentCoroutineContext().ensureActive()
                    check(
                        archiveDirectory(context, game) == live &&
                            java.nio.file.Files.notExists(live.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS),
                    ) {
                        "Installation storage changed. Recheck before retrying."
                    }
                    check(pending.renameTo(live)) { "Cannot publish the restored game." }
                    policy.mark(game.cartridgeId, false)
                } finally {
                    pending.deleteRecursively()
                }
            },
        ) { "Close the running game and retry." }
    }

    suspend fun install(
        chosen: Map<ArchiveGame, String>,
        report: (String) -> Unit,
    ): List<Game> {
        require(chosen.isNotEmpty())
        val bytes = chosen.keys.sumOf { it.bytes }
        val volume = policy.destination(chosen.values)
        val root = File(volume.folder, "cartvault-installed")
        check(root.canonicalFile == root.absoluteFile)
        check(volume.folder.usableSpace >= bytes + reserve) { "Free more device storage before installing." }
        val batch = mutableListOf<Pair<Game, List<File>>>()
        val staged = mutableListOf<File>()
        val published = mutableListOf<File>()
        check(
            GameProcessLock.withIdleAccess(context) {
                root.mkdirs()
                // The lock excludes live installers. Resolve abandoned publications against committed Room IDs.
                for (dir in root.listFiles().orEmpty()) {
                    if (dir.canonicalFile != dir.absoluteFile || !dir.isDirectory) continue
                    if (dir.name.matches(Regex("[.]pending-[a-f0-9-]{36}"))) {
                        dir.deleteRecursively()
                    } else if (File(dir, ".registering").isFile && db.gameDao().selectByCartridgeId(dir.name) == null) {
                        dir.deleteRecursively()
                    }
                }
                var committed = false
                try {
                    val zipCrc =
                        if (image.extension == "zip") {
                            ZipFile(image).use { z ->
                                z.entries().asSequence().associate { it.name to it.crc }
                            }
                        } else {
                            emptyMap()
                        }
                    var done = 0L
                    for ((game, system) in chosen) {
                        require(game.systems.any { it.id.dbname == system })
                        val dir = File(root, ".pending-" + UUID.randomUUID())
                        check(dir.mkdir())
                        staged += dir
                        val digest = MessageDigest.getInstance("SHA-256")
                        digest.update(system.toByteArray())
                        for ((leaf, member) in game.sources) {
                            require(DiscReferences.safeName(leaf) && !leaf.startsWith("."))
                            val target = File(dir, leaf)
                            check(!target.exists())
                            report("Extracting $leaf")
                            val hash =
                                ArchiveReader.openEntry(context, Uri.fromFile(image), member.name).use { input ->
                                    copy(input, target, member.size, zipCrc[member.name]) {
                                        report("Extracting $leaf · ${(done + it) * 100 / bytes}%")
                                    }
                                }
                            digest.update(hash)
                            done += member.size
                        }
                        val id = UUID.nameUUIDFromBytes(digest.digest()).toString()
                        val live = File(root, id)
                        check(
                            !live.exists() && db.gameDao().selectByCartridgeId(id) == null &&
                                batch.none { it.first.cartridgeId == id },
                        ) {
                            "Already installed or selected twice. Deselect the duplicate and retry."
                        }
                        val name = game.name.substringAfterLast('/')
                        val primary = File(live, name)
                        File(dir, ".registering").writeText(id)
                        val row =
                            Game(
                                fileName = name,
                                fileUri =
                                    Uri.fromFile(
                                        primary,
                                    ).toString(),
                                title = name.substringBeforeLast('.'),
                                developer = null,
                                coverFrontUrl = null,
                                legacyFileName = "installed-$id." + name.substringAfterLast('.'),
                                systemId = system,
                                lastIndexedAt = System.currentTimeMillis(),
                                cartridgeId = id,
                            )
                        batch += row to game.sources.keys.filter { it != name }.map { File(live, it) }
                    }
                    currentCoroutineContext().ensureActive()
                    report("Registering cartridges")
                    withContext(NonCancellable) {
                        db.withTransaction {
                            for ((i, pair) in batch.withIndex()) {
                                val (row, parts) = pair
                                val live = File(root, row.cartridgeId)
                                check(staged[i].renameTo(live))
                                published += live
                                val key = db.insertManaged(row)
                                check(key > 0)
                                db.dataFileDao().insert(
                                    parts.map {
                                        DataFile(
                                            gameId = key,
                                            fileName = it.name,
                                            fileUri = Uri.fromFile(it).toString(),
                                            lastIndexedAt = row.lastIndexedAt,
                                            path = "cartvault-installed",
                                        )
                                    },
                                )
                            }
                        }
                        committed = true
                        for ((index, pair) in batch.withIndex()) {
                            val row = pair.first
                            policy.mark(row.cartridgeId, false)
                            // Providers with transient access still support ordinary installation.
                            runCatching { policy.link(row, sourceUri, chosen.keys.elementAt(index).name) }
                        }
                        if (policy.prefs.getBoolean("retain", false)) {
                            retentionWarning =
                                runCatching {
                                    val ids = batch.map { it.first.cartridgeId }
                                    RetainedInstallers(policy).retain(image, archiveHash, ids)
                                }.isFailure
                        }
                        published.forEach { File(it, ".registering").delete() }
                    }
                } finally {
                    staged.forEach { it.deleteRecursively() }
                    if (!committed) published.forEach { it.deleteRecursively() }
                }
            },
        ) { "Close the running game or storage operation and retry." }
        close()
        return batch.map { requireNotNull(db.gameDao().selectByCartridgeId(it.first.cartridgeId)) }
    }

    companion object {
        private val active = java.util.concurrent.ConcurrentHashMap.newKeySet<File>()

        fun abandoned(context: Context): List<File> {
            val root = File(context.cacheDir, "archive-review")
            return root.listFiles().orEmpty().filter { dir ->
                dir !in active && dir.isDirectory && dir.canonicalFile == dir.absoluteFile &&
                    runCatching { UUID.fromString(dir.name).toString() == dir.name }.getOrDefault(false) &&
                    System.currentTimeMillis() - dir.lastModified() > 86400000L
            }.flatMap { dir ->
                dir.listFiles().orEmpty().filter {
                    it.name in setOf("source", "source.zip", "source.7z") &&
                        it.isFile && it.canonicalFile == it.absoluteFile
                }
            }
        }
    }
}
