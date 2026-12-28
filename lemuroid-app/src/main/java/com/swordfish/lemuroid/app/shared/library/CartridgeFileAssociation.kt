package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.app.shared.filemanager.FileNode
import com.swordfish.lemuroid.app.shared.filemanager.SafFileStore
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Explicit verified single-file relocation, not a new import. Room and shelf
 * journal retain UUID, integer ID, player metadata and frozen save aliases.
 * Source cleanup is deliberately subsequent to successful reconciliation.
 */
internal class CartridgeFileAssociation(
    context: Context,
    private val db: RetrogradeDatabase,
) {
    private val app = context.applicationContext

    data class Association(val game: Game, val sidecar: Boolean)

    suspend fun associations(uri: String): List<Association> =
        withContext(Dispatchers.IO) {
            val games = db.gameDao().selectShelfGames().first()
            val byId = games.associateBy { it.id }
            val primary =
                games.filter { CartridgeSourceMatch.sameDocument(it.fileUri, uri) }
                    .map { Association(it, false) }
            val sidecars =
                db.dataFileDao().selectAll()
                    .filter { CartridgeSourceMatch.sameDocument(it.fileUri, uri) }
                    .mapNotNull { byId[it.gameId]?.let { game -> Association(game, true) } }
            (primary + sidecars).distinct()
        }

    suspend fun protectedSources(): Set<String> =
        withContext(Dispatchers.IO) {
            db.gameDao().selectShelfGames().first().map { it.fileUri }.toSet() +
                db.retiredCartridgeDao().selectAll().map { it.fileUri } +
                db.dataFileDao().selectAll().map { it.fileUri }
        }

    suspend fun candidates(node: FileNode): List<Game> =
        withContext(Dispatchers.IO) {
            if (node.isDirectory || node.extension in COMPOUND_FORMATS) return@withContext emptyList()
            val systems = GameSystem.all().filter { node.extension in it.supportedExtensions }.map { it.id.dbname }
            db.gameDao().selectShelfGames().first().filter {
                it.systemId in systems && extension(it.fileName) == node.extension &&
                    it.fileUri.startsWith("content://") && db.dataFileDao().selectDataFilesForGame(it.id).isEmpty()
            }
        }

    suspend fun relocate(
        cartridgeId: String,
        store: SafFileStore,
        target: FileNode,
        removeOld: Boolean,
    ): String =
        withContext(Dispatchers.IO) {
            LibraryIndexWork.refreshLock.withLock {
                val lease = checkNotNull(SaveStorageLease.acquire(app)) { "Close games and save sync first" }
                lease.use {
                    LegacySafeSaveAccess.requireOwner(app)
                    val shelf = ShelfStore(app)
                    val journal = LibraryRefreshJournal(app)
                    val dao = db.gameDao()
                    val games = dao.selectShelfGames().first()
                    val retired = db.retiredCartridgeDao().selectAll()
                    journal.reconcile(games, shelf, retired)
                    val old = checkNotNull(dao.selectByCartridgeId(cartridgeId))
                    val policy = com.swordfish.lemuroid.app.mobile.feature.cartvault.StoragePolicy(app)
                    check(!policy.protected(old)) { "Remove protection in Storage Manager before relocating." }
                    require(old in candidates(target)) { "Only compatible single-file cartridges can be relocated" }
                    val selected =
                        checkNotNull(store.selectedDocumentUri(target)) { "Selected file changed or lost access" }
                    val destination = indexedUri(selected)
                    val previous = Uri.parse(old.fileUri)
                    require(
                        games.none {
                            it.cartridgeId != cartridgeId &&
                                CartridgeSourceMatch.sameDocument(it.fileUri, destination.toString())
                        },
                    ) { "Destination already belongs to another cartridge" }
                    require(retired.none { CartridgeSourceMatch.sameDocument(it.fileUri, destination.toString()) }) {
                        "Destination belongs to an unavailable cartridge; use cartridge recovery instead"
                    }
                    require(
                        db.dataFileDao().selectAll().none {
                            CartridgeSourceMatch.sameDocument(it.fileUri, destination.toString())
                        },
                    ) { "Destination is an indexed disc dependency" }
                    val same = CartridgeSourceMatch.sameDocument(old.fileUri, destination.toString())
                    require(
                        previous.authority?.endsWith(".documents") == true &&
                            destination.authority?.endsWith(".documents") == true,
                    ) { "Provider does not expose a supported document identity" }
                    val proof = hash(previous)
                    val candidateProof = hash(destination)
                    require(proof.first == target.sizeBytes && proof == candidateProof) {
                        "ROM bytes differ; identity will not be transferred"
                    }
                    require(store.selectedDocumentUri(target) == selected) { "Destination changed during verification" }
                    val destinationKey = shelfGameKey(old.systemId, destination.toString())
                    val originalKey = shelfGameKey(old.systemId, old.fileUri)
                    val cells = shelf.read().sections.flatMap { it.cells }
                    require(originalKey == destinationKey || cells.none { it.gameKey == destinationKey }) {
                        "Destination already has a shelf placement"
                    }
                    check(retired.none { it.cartridgeId == cartridgeId }) { "Review ownership in Game Library." }
                    journal.prepareProtected(games, retired)
                    db.withTransaction {
                        val current = checkNotNull(dao.selectByCartridgeId(cartridgeId))
                        require(current.fileUri == old.fileUri && current.id == old.id)
                        require(db.dataFileDao().selectDataFilesForGame(current.id).isEmpty())
                        val destinationOwner = dao.selectByFileUri(destination.toString())?.cartridgeId
                        require(destinationOwner in setOf(null, cartridgeId))
                        dao.update(
                            rebindVerifiedRom(current, destination.toString(), target.name, proof, candidateProof),
                        )
                    }
                    journal.reconcile(dao.selectShelfGames().first(), shelf, db.retiredCartridgeDao().selectAll())
                    // A crash or provider refusal here leaves a safe extra copy, never a lost cartridge.
                    val removed =
                        removeOld && !same &&
                            runCatching {
                                LegacySafeSaveAccess.requireOwner(app)
                                require(proof == hash(previous) && proof == hash(destination))
                                val indexed = protectedSources()
                                require(indexed.none { CartridgeSourceMatch.sameDocument(it, previous.toString()) })
                                val oldFile = checkNotNull(DocumentFile.fromSingleUri(app, previous))
                                require(oldFile.isFile && oldFile.canWrite())
                                oldFile.delete()
                            }.getOrDefault(false)
                    when {
                        same -> "Cartridge source re-associated; identity and progress retained."
                        removed -> "Cartridge relocated and original ROM removed after verification."
                        else -> "Cartridge relocated. Original retained; remove the extra copy before rescanning."
                    }
                }
            }
        }

    /** Scanner must enumerate the destination after relocation, not just have a transient grant. */
    private fun indexedUri(selected: Uri): Uri {
        val key = app.getString(com.swordfish.lemuroid.lib.R.string.pref_key_extenral_folder)
        val tree =
            SharedPreferencesHelper.getLegacySharedPreferences(app).getString(key, null)
                ?.let(Uri::parse) ?: error("Choose the library ROM folder before relocating")
        require(selected.authority == tree.authority)
        require(DocumentsContract.getTreeDocumentId(selected) == DocumentsContract.getTreeDocumentId(tree)) {
            "Destination must be selected through the configured library ROM folder"
        }
        require(app.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission })
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getDocumentId(selected))
    }

    private fun hash(uri: Uri): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var bytes = 0L
        requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                bytes += count
                digest.update(buffer, 0, count)
            }
        }
        require(bytes > 0)
        return bytes to digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase()

    private companion object {
        val COMPOUND_FORMATS = setOf("zip", "7z", "rar", "cue", "gdi", "m3u", "ccd", "exe", "rpx", "elf")
    }
}

/** Only source fields change; immutable cartridge and legacy aliases are deliberately copied unchanged. */
internal fun rebindVerifiedRom(
    game: Game,
    uri: String,
    name: String,
    source: Pair<Long, String>,
    destination: Pair<Long, String>,
): Game {
    require(source.first > 0 && source == destination) { "ROM bytes differ" }
    require(uri.isNotBlank() && name.isNotBlank())
    return game.copy(fileUri = uri, fileName = name)
}
