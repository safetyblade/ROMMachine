package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.library.GameDeleter
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import java.io.DataInputStream
import java.io.File
import java.util.UUID

internal class StoragePolicy(val context: Context) {
    val prefs = context.getSharedPreferences("storage-lifecycle-v1", Context.MODE_PRIVATE)
    val reserve get() = prefs.getInt("reserve", 64).coerceIn(64, 8192).toLong() shl 20

    fun source(id: String) = prefs.getString("source.$id", null)?.let(Uri::parse)

    fun offline(id: String) = prefs.getBoolean("offline.$id", false)

    fun folderKey(game: Game): String {
        val uri = Uri.parse(game.fileUri)
        val path =
            if (uri.scheme == "content") {
                runCatching {
                    android.provider.DocumentsContract.getDocumentId(uri).substringBeforeLast('/', "")
                }.getOrNull()
            } else {
                uri.path?.substringBeforeLast('/')
            }
        return "directory." + uri.authority + "." + path.orEmpty()
    }

    fun protected(game: Game) =
        prefs.getBoolean("protect." + game.cartridgeId, false) ||
            prefs.getBoolean(folderKey(game), false) ||
            prefs.getBoolean("system." + game.systemId, false)

    fun link(
        game: Game,
        uri: Uri,
        member: String,
    ) {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            check(
                context.contentResolver.persistedUriPermissions.any {
                    it.uri == uri && it.isReadPermission
                },
            ) { "Choose a local archive with persistent read access." }
        } else {
            require(uri.scheme == "file")
        }
        val id = game.cartridgeId
        check(
            prefs.edit().putString("source.$id", uri.toString()).putString("member.$id", member)
                .putLong("installed.$id", game.lastIndexedAt).commit(),
        ) { "Cannot record the recovery source." }
    }

    fun mark(
        id: String,
        offline: Boolean,
    ) {
        check(prefs.edit().putBoolean("offline.$id", offline).commit()) { "Cannot record storage state." }
    }
}

internal fun archiveDirectory(
    context: Context,
    game: Game,
    volumes: List<InstallVolume>? = null,
): File? {
    val id = game.cartridgeId
    if (!game.fileUri.contains("/cartvault-installed/") || runCatching {
            UUID.fromString(id).toString()
        }.getOrNull() != id ||
        !DiscReferences.safeName(game.fileName)
    ) {
        return null
    }
    return (volumes ?: installVolumes(context)).map { File(it.folder, "cartvault-installed/$id") }.singleOrNull { dir ->
        Uri.fromFile(File(dir, game.fileName)).toString() == game.fileUri && dir.canonicalFile == dir.absoluteFile
    }
}

internal enum class StorageAction(val label: String) {
    LINK("Connect archive"),
    OFFLOAD("Offload"),
    RESTORE("Reinstall"),
    REMOVE("Uninstall"),
}

internal class StorageLifecycle(
    private val context: Context,
    private val db: RetrogradeDatabase,
    private val deleter: GameDeleter,
) {
    private val policy = StoragePolicy(context)

    suspend fun run(
        game: Game,
        action: StorageAction,
        replacement: Uri? = null,
        report: (String) -> Unit = {},
    ) = LibraryIndexWork.refreshLock.withLock {
        val id = game.cartridgeId
        check(db.retiredCartridgeDao().selectAll().none { it.cartridgeId == id }) {
            "Review cartridge ownership in Game Library before changing storage."
        }
        val dir = checkNotNull(archiveDirectory(context, game)) { "Use the console installer for this cartridge." }
        check(dir.canonicalFile == dir.absoluteFile)
        val row = checkNotNull(db.gameDao().selectByCartridgeId(id))
        check(row.id == game.id && row.fileUri == game.fileUri && row.systemId == game.systemId)
        val parts = db.dataFileDao().selectDataFilesForGame(row.id)
        val names = parts.map { it.fileName } + row.fileName
        check(
            parts.all {
                DiscReferences.safeName(it.fileName) && Uri.fromFile(File(dir, it.fileName)).toString() == it.fileUri
            },
        )
        check(names.distinct().size == names.size)
        val session = ManagedArchive(context, db)
        try {
            val retained = RetainedInstallers(policy).source(id)
            val source = replacement ?: retained ?: policy.source(id)
            val target =
                if (action != StorageAction.REMOVE) {
                    val uri = checkNotNull(source) { "Connect the original ZIP or 7z first." }
                    if (uri.scheme == "file") {
                        check(
                            !File(requireNotNull(uri.path)).canonicalFile.toPath().startsWith(dir.toPath()),
                        )
                    }
                    val member = if (replacement == null) policy.prefs.getString("member.$id", null) else null
                    session.inspect(uri, report).singleOrNull { candidate ->
                        (member == null || candidate.name == member) &&
                            candidate.name.substringAfterLast('/') == row.fileName &&
                            candidate.systems.any { it.id.dbname == row.systemId } &&
                            candidate.sources.keys == names.toSet()
                    } ?: error("Select the original archive with exactly this game and all its tracks.")
                } else {
                    null
                }
            if (action == StorageAction.RESTORE) {
                check(policy.offline(id) && !dir.exists()) { "Installation already present. Refresh storage." }
                session.restore(row, requireNotNull(target), report)
                if (replacement != null) policy.link(row, replacement, target.name)
                return@withLock
            }
            check(
                GameProcessLock.withIdleAccess(context) {
                    checkNotNull(SaveStorageLease.acquire(context)) { "Wait for SafeSave to finish." }.use {
                        check(
                            dir.isDirectory && dir.listFiles()?.map { it.name }?.toSet() == names.toSet() &&
                                names.all {
                                    val f = File(dir, it)
                                    f.isFile && f.canonicalFile == f.absoluteFile
                                },
                        ) {
                            "Installation incomplete or includes unrecognised files. Inspect it before continuing."
                        }
                        if (target != null) {
                            report("Verifying all installed files")
                            val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
                            fingerprint.update(row.systemId.toByteArray())
                            val a = ByteArray(131072)
                            val b = ByteArray(a.size)
                            for ((leaf, entry) in target.sources) {
                                val hash = java.security.MessageDigest.getInstance("SHA-256")
                                val file = File(dir, leaf)
                                check(
                                    file.length() == entry.size,
                                ) { "File size differs from the original. Kept installed." }
                                session.openMember(entry.name).use { stream ->
                                    val original = DataInputStream(stream)
                                    file.inputStream().use { installed ->
                                        while (true) {
                                            currentCoroutineContext().ensureActive()
                                            val n = installed.read(a)
                                            if (n < 0) break
                                            original.readFully(b, 0, n)
                                            hash.update(a, 0, n)
                                            check(
                                                (0 until n).all { a[it] == b[it] },
                                            ) { "Archive differs from installed content. Kept installed." }
                                        }
                                        check(original.read() == -1)
                                    }
                                }
                                fingerprint.update(hash.digest())
                            }
                            check(UUID.nameUUIDFromBytes(fingerprint.digest()).toString() == id) {
                                "Original installation signature differs. Kept installed."
                            }
                            if (source != retained) policy.link(row, requireNotNull(source), target.name)
                        }
                        if (action != StorageAction.LINK) {
                            check(!policy.protected(row)) { "Protected. Review protection settings first." }
                            currentCoroutineContext().ensureActive()
                            deleter.delete(row, deleteProgress = false, offload = action == StorageAction.OFFLOAD)
                        }
                    }
                },
            ) { "Close gameplay and other storage operations first." }
        } finally {
            session.close()
        }
    }
}
