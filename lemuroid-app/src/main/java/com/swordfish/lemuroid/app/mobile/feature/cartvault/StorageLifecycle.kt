package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.library.GameDeleter
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.util.UUID

internal class StoragePolicy(val context: Context) {
    val prefs = context.getSharedPreferences("storage-lifecycle-v1", Context.MODE_PRIVATE)
    val reserve get() = prefs.getInt("reserve", 64).coerceIn(64, 8192).toLong() shl 20

    fun source(id: String) = prefs.getString("source.$id", null)?.let(Uri::parse)

    fun offline(id: String) = prefs.getBoolean("offline.$id", false)

    fun folderKey(game: Game) = folderKey(game.fileUri)

    fun folderKey(source: String): String {
        val uri = Uri.parse(source)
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

internal data class InstallationAccess(val directory: File?, val guidance: String)

internal fun registeredFile(
    value: String,
    expected: File,
): Boolean {
    val uri = Uri.parse(value)
    if (uri.scheme != "file" || !uri.authority.isNullOrEmpty() ||
        uri.query != null || uri.fragment != null
    ) {
        return false
    }
    val path = uri.path ?: return false
    if (!path.startsWith('/') || path.split('/').any { it == ".." || it == "." }) return false
    val actual = File(path)
    return actual.name == expected.name && actual.canonicalFile == expected && expected.canonicalFile == expected
}

// Only Android supplies roots. An alias above the app's files directory is legitimate.
// Links within the installation, stale IDs and foreign roots never grant deletion rights.
internal fun installationAccess(
    game: Game,
    volumes: List<InstallVolume>,
): InstallationAccess {
    val id = game.cartridgeId
    val review =
        InstallationAccess(null, "Installation identity or path changed. Review ownership in Game Library. Files kept.")
    if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id ||
        !DiscReferences.safeName(game.fileName)
    ) {
        return review
    }
    val uri = Uri.parse(game.fileUri)
    val file = File(uri.path ?: return review)
    val parent = file.parentFile ?: return review
    if (uri.scheme != "file" || file.name != game.fileName || parent.name != id ||
        parent.parentFile?.name != "cartvault-installed"
    ) {
        return review
    }
    return try {
        val storedRoot = parent.parentFile?.parentFile ?: return review
        val volume =
            volumes.singleOrNull { it.folder.canonicalFile == storedRoot.canonicalFile }
                ?: return if (storedRoot.path.startsWith("/storage/")) {
                    InstallationAccess(null, "Reinsert or unlock the original drive. Recheck in Storage Manager.")
                } else {
                    review
                }
        val root = volume.folder.canonicalFile
        val dir = File(root, "cartvault-installed/$id")
        if (dir.canonicalFile != dir || !registeredFile(game.fileUri, File(dir, game.fileName))) return review
        if (!root.canRead() || !root.canWrite()) {
            return InstallationAccess(
                null,
                "Unlock installation storage and recheck in Storage Manager.",
            )
        }
        InstallationAccess(dir, volume.name)
    } catch (_: java.io.IOException) {
        InstallationAccess(
            null,
            "Cannot read installation storage. Reconnect the original drive and recheck in Storage Manager.",
        )
    } catch (_: SecurityException) {
        InstallationAccess(null, "Access denied. Unlock the original storage and recheck in Storage Manager.")
    }
}

internal fun archiveDirectory(
    context: Context,
    game: Game,
    volumes: List<InstallVolume>? = null,
): File? =
    if ("/cartvault-installed/" in game.fileUri) {
        installationAccess(
            game,
            volumes ?: installVolumes(context),
        ).directory
    } else {
        null
    }

internal enum class StorageAction(val label: String) {
    LINK("Connect archive"),
    OFFLOAD("Offload"),
    RESTORE("Reinstall"),
    REMOVE("Uninstall"),
    DETACH("Remove from library"),
    DELETE_SOURCE("Delete game files"),
    UNINSTALL("Uninstall"),
}

internal class StorageLifecycle(
    private val context: Context,
    private val db: RetrogradeDatabase,
    private val deleter: GameDeleter,
) {
    private val policy = StoragePolicy(context)

    suspend fun removeOne(
        item: StorageGame,
        action: StorageAction,
    ) {
        val game = item.game
        if (action == StorageAction.UNINSTALL && item.origin == StorageOrigin.VITA) {
            check(!item.shared && item.ready && !policy.protected(game))
            val title = requireNotNull(VitaLaunchContract.titleId(game.systemId, game.fileUri))
            VitaInstalledCatalogue.uninstall(context, db, title, expectedCartridge = game.cartridgeId)
            return
        }
        LibraryIndexWork.refreshLock.withLock {
            check(
                GameProcessLock.withIdleAccess(context) {
                    val row = checkNotNull(db.gameDao().selectByCartridgeId(game.cartridgeId))
                    check(row.id == game.id && row.fileUri == game.fileUri && row.systemId == game.systemId)
                    val origin = storageOrigin(row, Editions(context, db))
                    check(origin == item.origin && row.fileName == game.fileName) {
                        "Cartridge changed. Refresh and reopen its details."
                    }
                    check(!policy.protected(row)) { "Unprotect this game before removing it." }
                    if (action == StorageAction.DETACH) {
                        deleter.removeRegistration(row)
                    } else {
                        check(!item.shared) { "Shared content must be kept." }
                        val edition = origin == StorageOrigin.PATCH || origin == StorageOrigin.RII
                        check(
                            (action == StorageAction.DELETE_SOURCE && origin == StorageOrigin.LINK) ||
                                (action == StorageAction.UNINSTALL && edition),
                        )
                        checkNotNull(SaveStorageLease.acquire(context)) { "Wait for SafeSave to finish." }.use {
                            currentCoroutineContext().ensureActive()
                            // Once a provider commits a deletion, finish retiring this exact row.
                            withContext(NonCancellable) { deleter.delete(row, deleteProgress = false) }
                        }
                    }
                },
            ) { "Close the running game before removing this cartridge." }
        }
    }

    suspend fun run(
        game: Game,
        action: StorageAction,
        replacement: Uri? = null,
        report: (String) -> Unit = {},
    ) = LibraryIndexWork.refreshLock.withLock {
        require(action in setOf(StorageAction.REMOVE, StorageAction.OFFLOAD, StorageAction.RESTORE, StorageAction.LINK))
        val id = game.cartridgeId
        check(db.retiredCartridgeDao().selectAll().none { it.cartridgeId == id }) {
            "Review cartridge ownership in Game Library before changing storage."
        }
        val access = installationAccess(game, installVolumes(context))
        val dir = checkNotNull(access.directory) { access.guidance }
        check(dir.canonicalFile == dir.absoluteFile)
        val row = checkNotNull(db.gameDao().selectByCartridgeId(id))
        check(row.id == game.id && row.fileUri == game.fileUri && row.systemId == game.systemId)
        val parts = db.dataFileDao().selectDataFilesForGame(row.id)
        val names = parts.map { it.fileName } + row.fileName
        check(
            parts.all {
                DiscReferences.safeName(it.fileName) && registeredFile(it.fileUri, File(dir, it.fileName))
            },
        )
        check(names.distinct().size == names.size)
        if (action == StorageAction.RESTORE) {
            val links = (
                db.gameDao().selectShelfGames().first().filter { it.id != row.id }.map { it.fileUri } +
                    db.dataFileDao().selectAll().filter { it.gameId != row.id }.map { it.fileUri } +
                    db.retiredCartridgeDao().selectAll().flatMap { record ->
                        listOf(record.fileUri) +
                            if (record.removedFiles != null) {
                                GameDeleter.parts(record, 0).map { it.fileUri }
                            } else {
                                emptyList()
                            }
                    }
            )
            check(
                links.none { value ->
                    val uri = Uri.parse(value)
                    uri.scheme == "file" &&
                        File(requireNotNull(uri.path)).canonicalFile.toPath().startsWith(dir.toPath())
                },
            ) { "Another cartridge references this installation. Review Game Library first." }
        }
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
                check(
                    java.nio.file.Files.notExists(dir.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                        (policy.offline(id) || replacement != null),
                ) {
                    "Installation already present. Refresh storage."
                }
                session.restore(row, requireNotNull(target), report)
                if (replacement != null) {
                    try {
                        policy.link(row, replacement, target.name)
                    } catch (_: IllegalStateException) {
                        error("Game restored. Reconnect the archive with persistent access for future offloads.")
                    }
                }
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
