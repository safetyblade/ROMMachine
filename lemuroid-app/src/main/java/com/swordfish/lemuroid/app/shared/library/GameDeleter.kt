package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.feature.cartvault.Editions
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StoragePolicy
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.app.mobile.feature.cartvault.installVolumes
import com.swordfish.lemuroid.app.mobile.feature.cartvault.installationAccess
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.DataFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleteProbe
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter
import com.swordfish.lemuroid.lib.storage.GameSourceDeleteProbe
import com.swordfish.lemuroid.lib.storage.GameSourceDeleter
import com.swordfish.lemuroid.lib.storage.SourceRemoval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import timber.log.Timber
import java.io.File
import java.io.IOException

internal class InstallationUnavailable(message: String) : IllegalStateException(message)

/**
 * Permanent, user-initiated delete of a library game — the direct delete the
 * owner asked for. Hiding a game only changes its visibility.
 *
 * Order is the safety contract:
 * 1. Preflight all owners and grants. Revalidate disc descriptors before deleting tracks.
 * 2. Remove the library row in a transaction (data files cascade). Keep a retired
 *    identity when retaining progress, so reimport can reconnect to it.
 * 3. For explicitly requested progress deletion, per-cartridge records (saves, GEM receipts, achievements, ratings,
 *    corrections, covers, hidden flag) are cleaned up best-effort; a failure
 *    there leaves an inert orphan keyed by a cartridge that no longer exists,
 *    never a resurrection path. Past support reports keep their cartridgeId:
 *    they are historical evidence and are deliberately not rewritten.
 *
 * Callers must hold the library refresh lock and idle game access.
 */

class GameDeleter(
    private val appContext: Context,
    private val database: RetrogradeDatabase,
    private val saveBinding: CartridgeSaveBinding,
    private val customCoverManager: CustomCoverManager,
    private val sourceDeleter: GameSourceDeleter = AndroidGameSourceDeleter(appContext),
    private val deleteProbe: GameSourceDeleteProbe = AndroidGameSourceDeleteProbe(appContext),
) {
    internal suspend fun removeRegistration(game: Game) =
        database.withTransaction {
            val row = checkNotNull(database.gameDao().selectByCartridgeId(game.cartridgeId))
            check(row.id == game.id && row.fileUri == game.fileUri) { "Cartridge changed. Reopen it first." }
            val files = JSONArray()
            for (part in database.dataFileDao().selectDataFilesForGame(row.id)) {
                files.put(JSONArray().put(part.fileName).put(part.fileUri).put(part.path))
            }
            val record =
                RetiredCartridge.fromGame(
                    row,
                    System.currentTimeMillis(),
                ).copy(removedFiles = files.toString())
            check(database.retiredCartridgeDao().selectAll().none { it.cartridgeId == row.cartridgeId }) {
                "Refresh and review cartridge ownership in Game Library first."
            }
            database.retiredCartridgeDao().insert(listOf(record))
            database.gameDao().delete(listOf(row))
        }

    internal companion object {
        fun detachedGame(old: RetiredCartridge): Game =
            old.restore(
                Game(
                    fileName = old.fileName,
                    fileUri = old.fileUri,
                    title = old.title,
                    systemId = old.systemId,
                    developer = old.developer,
                    coverFrontUrl = old.coverFrontUrl,
                    lastIndexedAt = System.currentTimeMillis(),
                ),
            )

        fun parts(
            record: RetiredCartridge,
            gameId: Int,
        ): List<DataFile> {
            val rows = JSONArray(requireNotNull(record.removedFiles))
            return List(rows.length()) { index ->
                val row = rows.getJSONArray(index)
                DataFile(
                    gameId = gameId,
                    fileName = row.getString(0),
                    fileUri = row.getString(1),
                    lastIndexedAt = System.currentTimeMillis(),
                    path = if (row.isNull(2)) null else row.getString(2),
                )
            }
        }

        suspend fun restoreRegistration(
            db: RetrogradeDatabase,
            record: RetiredCartridge,
        ) = db.withTransaction {
            check(record.removedFiles != null && record in db.retiredCartridgeDao().selectAll())
            check(
                db.gameDao().selectByCartridgeId(record.cartridgeId) == null &&
                    db.gameDao().selectByFileUri(record.fileUri) == null,
            )
            val id = db.gameDao().insert(listOf(detachedGame(record))).single().toInt()
            db.dataFileDao().insert(parts(record, id))
            db.retiredCartridgeDao().delete(listOf(record))
        }
    }

    internal suspend fun delete(
        game: Game,
        vaultVisibility: VaultVisibility? = null,
        deleteProgress: Boolean = true,
        offload: Boolean = false,
    ): GameDeleteResult =
        withContext(Dispatchers.IO) {
            val current =
                database.gameDao().selectByCartridgeId(game.cartridgeId)
                    ?: throw IOException("The game is no longer in the library")
            check(current.id == game.id && current.fileUri == game.fileUri && current.fileName == game.fileName) {
                "Cartridge changed. Reopen it before deleting."
            }
            val matching = database.retiredCartridgeDao().selectAll().find { it.cartridgeId == current.cartridgeId }
            check(matching == null || matching == RetiredCartridge.fromGame(current, matching.retiredAt)) {
                "Refresh and review cartridge ownership in Game Library first."
            }
            val policy = StoragePolicy(appContext)
            check(!policy.protected(current)) { "Protected in Storage Manager. Remove protection before uninstalling." }
            val managed = managedDirectory(current)
            if (offload) {
                check(
                    !deleteProgress && managed?.parentFile?.name == "cartvault-installed" && managed.isDirectory,
                )
            }
            val removed = database.retiredCartridgeDao().selectAll().filter { it.removedFiles != null }
            val owners = database.gameDao().selectShelfGames().first() + removed.map { detachedGame(it) }
            if (current.systemId == "wii" && !Riivolution.installed(current)) {
                for (mod in owners.filter { Riivolution.installed(it) }) {
                    check(
                        Riivolution.baseId(Riivolution.directory(appContext.noBackupFilesDir, mod)) !=
                            current.cartridgeId,
                    ) {
                        "Uninstall the dependent Riivolution cartridge first. Restore it in Game Library if removed."
                    }
                }
            }
            val retained =
                removed.flatMap { record -> listOf(record.fileUri) + parts(record, 0).map { it.fileUri } }
                    .map { it.substringBefore('#') }.toSet()
            if (managed == null) {
                val existing =
                    owners.filter { it.cartridgeId != current.cartridgeId }.map { it.fileUri } +
                        database.dataFileDao().selectAll().filter { it.gameId != current.id }.map { it.fileUri }
                deleteMedia(current, retained + existing.map { it.substringBefore('#') })
            }
            check(managed == null || !deleteProgress) { "Keep progress selected for installed editions." }
            if (managed != null && managed.exists()) {
                val common = "Another cartridge uses this installation. Review shared files first."
                val refs =
                    owners.filter { it.cartridgeId != current.cartridgeId }.map { it.fileUri } +
                        database.dataFileDao().selectAll().filter { it.gameId != current.id }.map { it.fileUri } +
                        retained
                for (value in refs) {
                    val uri = Uri.parse(value)
                    if (uri.scheme != "file") continue
                    val path = File(requireNotNull(uri.path)).canonicalFile.toPath()
                    check(!path.startsWith(managed.toPath())) { common }
                }
                if (offload) {
                    val pending = File(managed.parentFile, ".pending-" + java.util.UUID.randomUUID())
                    policy.mark(current.cartridgeId, true)
                    if (!managed.renameTo(pending)) {
                        policy.mark(current.cartridgeId, false)
                        error("Storage busy. The installation was kept.")
                    }
                    check(
                        pending.deleteRecursively(),
                    ) { "Game offloaded. Finish temporary cleanup on next archive install." }
                    return@withContext GameDeleteResult(emptyList())
                }
                check(managed.deleteRecursively() && !managed.exists()) {
                    "Installation cleanup stopped. Keep the cartridge and retry Uninstall game."
                }
            }
            database.withTransaction {
                val records = database.retiredCartridgeDao().selectAll()
                check(records.find { it.cartridgeId == current.cartridgeId } == matching)
                if (matching != null) database.retiredCartridgeDao().delete(listOf(matching))
                if (!deleteProgress) {
                    database.retiredCartridgeDao().insert(
                        listOf(RetiredCartridge.fromGame(current, System.currentTimeMillis())),
                    )
                }
                database.gameDao().delete(listOf(current))
            }
            // PREP-10 Step 5: cleanup failures are returned, not only logged, so the
            // caller can name the record types that could not be cleaned up.
            val failures = if (deleteProgress) cleanupCartridgeRecords(current, vaultVisibility) else emptyList()
            GameDeleteResult(cleanupFailures = failures)
        }

    private fun managedDirectory(game: Game): File? {
        val archive = game.fileUri.contains("/cartvault-installed/")
        val root =
            if (archive) {
                val access = installationAccess(game, installVolumes(appContext))
                val dir = access.directory ?: throw InstallationUnavailable(access.guidance)
                if (!StoragePolicy(appContext).offline(game.cartridgeId) &&
                    (!dir.isDirectory || !File(dir, game.fileName).canRead())
                ) {
                    throw InstallationUnavailable("Installation missing or unreadable. Verify the original storage.")
                }
                requireNotNull(dir.parentFile?.parentFile)
            } else {
                appContext.noBackupFilesDir.canonicalFile
            }
        val editions = Editions(appContext, database)
        val directory =
            when {
                archive -> {
                    check(java.util.UUID.fromString(game.cartridgeId).toString() == game.cartridgeId)
                    val dir = File(root, "cartvault-installed/${game.cartridgeId}")
                    check(
                        DiscReferences.safeName(game.fileName) && Uri.parse(game.fileUri).scheme == "file" &&
                            File(requireNotNull(Uri.parse(game.fileUri).path)).canonicalFile ==
                            File(dir, game.fileName),
                    )
                    dir
                }
                Riivolution.installed(game) -> Riivolution.directory(root, game)
                editions.owns(game) -> requireNotNull(editions.file(game).parentFile)
                game.fileUri.startsWith("file:") && "/cartpatch/" in game.fileUri ->
                    error("Edition ownership could not be verified. Review CARTPATCH before removing files.")
                else -> return null
            }
        check(directory == directory.canonicalFile && directory.parentFile?.parentFile == root) {
            "Installation path changed. Review this edition in CARTVAULT."
        }
        // Do not follow links out of an installation during recursive cleanup.
        check(
            directory.walkTopDown().onFail {
                    _,
                    error,
                ->
                throw error
            }.all { !java.nio.file.Files.isSymbolicLink(it.toPath()) },
        )
        return directory
    }

    private fun deleteMedia(
        game: Game,
        retained: Set<String>,
    ) {
        val extension = game.fileName.substringAfterLast('.').lowercase()
        check(game.systemId != "wiiu" || extension in setOf("wua", "wux", "wud")) {
            "This Wii U folder contains multiple files. Remove from library, then manage the complete folder in Files."
        }
        val dao = database.dataFileDao()
        val source = Uri.parse(game.fileUri).buildUpon().fragment(null).build()
        val files = dao.selectDataFilesForGame(game.id).filter { it.fileUri.substringBefore('#') != source.toString() }
        val targets =
            if ((extension == "cue" || (game.systemId == "dc" && extension == "gdi")) &&
                game.fileUri == source.toString()
            ) {
                discTracks(game, source, files) + source
            } else {
                check(files.isEmpty()) { "Grouped media cannot be removed safely. Hide from Shelf to keep the files." }
                listOf(source)
            }
        for (uri in targets) {
            check(
                retained.none { CartridgeSourceMatch.sameDocument(uri.toString(), it) } &&
                    !dao.anotherOwner(uri.toString(), game.id),
            ) {
                "Another cartridge uses this file. Hide from Shelf to keep the shared media."
            }
            check(deleteProbe.canDelete(uri)) {
                "In Storage Manager, choose Restore original folder access to grant write access. " +
                    "For read-only files, choose Remove from library."
            }
        }
        targets.forEachIndexed { i, uri ->
            val result =
                if (sourceDeleter is AndroidGameSourceDeleter) {
                    sourceDeleter.remove(uri)
                } else if (sourceDeleter.delete(uri)) {
                    SourceRemoval.VERIFIED
                } else {
                    SourceRemoval.REFUSED
                }
            check(result == SourceRemoval.VERIFIED) {
                "Verified $i of ${targets.size} removals. ${result.guidance}"
            }
        }
    }

    private fun discTracks(
        game: Game,
        source: Uri,
        files: List<DataFile>,
    ): List<Uri> {
        val error = "Disc tracks changed or are incomplete. Refresh the library and check the disc folder."
        val text =
            appContext.contentResolver.openInputStream(source)?.bufferedReader()?.use {
                val buffer = CharArray(65537)
                var size = 0
                while (size < buffer.size) {
                    val count = it.read(buffer, size, buffer.size - size)
                    if (count < 0) break
                    check(count > 0) { error }
                    size += count
                }
                check(size < buffer.size) { error }
                String(buffer, 0, size)
            } ?: throw IOException(error)
        val expected = checkNotNull(DiscReferences.parse(game.fileName, text)) { error }
        val names = files.map { it.fileName }
        check(
            expected.size == files.size && expected.map {
                DiscReferences.resolve(it, names)
            }.toSet() == names.toSet(),
        ) { error }
        return files.mapNotNull { file ->
            val uri = Uri.parse(file.fileUri)
            check(
                uri.fragment == null && uri.scheme == source.scheme && uri.authority == source.authority &&
                    file.fileName.substringAfterLast('.').lowercase() in setOf("bin", "raw", "wav", "iso"),
            ) { error }
            when (uri.scheme) {
                "file" ->
                    check(
                        File(requireNotNull(source.path)).parentFile?.resolve(file.fileName)?.path == uri.path,
                    ) { error }
                "content" -> {
                    check(
                        DocumentsContract.getTreeDocumentId(source) == DocumentsContract.getTreeDocumentId(uri),
                    ) { error }
                    val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    // Tracks are removed before the descriptor. On a retry only an explicit
                    // missing document can be skipped. An unreadable provider still blocks.
                    val name =
                        try {
                            checkNotNull(
                                appContext.contentResolver.query(uri, columns, null, null, null),
                            ) { error }.use {
                                if (!it.moveToFirst()) return@mapNotNull null
                                it.getString(0)
                            }
                        } catch (_: java.io.FileNotFoundException) {
                            return@mapNotNull null
                        }
                    check(name == file.fileName) { error }
                }
                else -> throw IOException(error)
            }
            uri
        }.also { check(it.distinct().size == it.size) { error } }
    }

    /** Returns the labels of the record types whose cleanup failed (inert orphans). */
    private fun cleanupCartridgeRecords(
        game: Game,
        vaultVisibility: VaultVisibility?,
    ): List<String> {
        val cartridgeId = game.cartridgeId
        val failures = mutableListOf<String>()

        fun attempt(
            label: String,
            block: () -> Unit,
        ) {
            runCatching(block).onFailure {
                Timber.w(it, "%s cleanup failed for deleted cartridge %s", label, cartridgeId)
                failures += label
            }
        }
        attempt("Save") { saveBinding.deleteCartridgeData(cartridgeId) }
        attempt("Activity") { GemActivityStats(appContext).removeCartridge(cartridgeId) }
        attempt("Achievement") { achievementLedgers().forEach { it.removeCartridge(cartridgeId) } }
        attempt("Rating") { GemRatingLocalStore.open(appContext).removeCartridge(cartridgeId) }
        attempt("Corrections") { GemLocalCorrections(appContext).clear(game) }
        attempt("Cover") { customCoverManager.deleteCoversForGames(listOf(game)) }
        attempt("Visibility") { (vaultVisibility ?: VaultVisibility(appContext)).setHidden(cartridgeId, false) }
        return failures
    }

    private fun achievementLedgers(): List<GemAchievementLedger> {
        val root = File(appContext.noBackupFilesDir, "gem-achievements-v1")
        return root
            .listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".properties") }
            .mapNotNull { file ->
                val player = file.name.removeSuffix(".properties")
                runCatching { GemAchievementLedger(appContext, player) }.getOrNull()
            }
    }
}

/** Outcome of a completed delete; [cleanupFailures] names record types left as inert orphans. */
data class GameDeleteResult(
    val cleanupFailures: List<String> = emptyList(),
)
