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
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.lib.game.rii.Riivolution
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * Permanent, user-initiated delete of a library game — the direct delete the
 * owner asked for. Hiding a game only changes its visibility.
 *
 * Order is the safety contract:
 * 1. Preflight all owners and grants. Only revalidated GDI sets permit multiple deletes.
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
    internal suspend fun delete(
        game: Game,
        vaultVisibility: VaultVisibility? = null,
        deleteProgress: Boolean = true,
    ): GameDeleteResult =
        withContext(Dispatchers.IO) {
            val current =
                database.gameDao().selectByCartridgeId(game.cartridgeId)
                    ?: throw IOException("The game is no longer in the library")
            check(current.id == game.id && current.fileUri == game.fileUri && current.fileName == game.fileName) {
                "Cartridge changed. Reopen it before deleting."
            }
            val managed = managedDirectory(current)
            if (managed == null) deleteMedia(current)
            check(managed == null || !deleteProgress) { "Keep progress selected for installed editions." }
            database.withTransaction {
                database.retiredCartridgeDao().deleteByCartridgeId(current.cartridgeId)
                if (!deleteProgress) {
                    database.retiredCartridgeDao().insert(
                        listOf(RetiredCartridge.fromGame(current, System.currentTimeMillis())),
                    )
                }
                database.gameDao().delete(listOf(current))
            }
            if (managed != null && managed.exists() && !managed.deleteRecursively()) {
                throw IOException("Edition removed. Some installation files remain in managed storage.")
            }
            // PREP-10 Step 5: cleanup failures are returned, not only logged, so the
            // caller can name the record types that could not be cleaned up.
            val failures = if (deleteProgress) cleanupCartridgeRecords(current, vaultVisibility) else emptyList()
            GameDeleteResult(cleanupFailures = failures)
        }

    private fun managedDirectory(game: Game): File? {
        val root = appContext.noBackupFilesDir.canonicalFile
        val editions = Editions(appContext, database)
        val directory =
            when {
                Riivolution.installed(game) -> Riivolution.directory(root, game)
                editions.owns(game) -> requireNotNull(editions.file(game).parentFile)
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

    private fun deleteMedia(game: Game) {
        val dao = database.dataFileDao()
        val source = Uri.parse(game.fileUri).buildUpon().fragment(null).build()
        val files = dao.selectDataFilesForGame(game.id).filter { it.fileUri.substringBefore('#') != source.toString() }
        val targets =
            if (game.systemId == "dc" && game.fileName.endsWith(".gdi", true) && game.fileUri == source.toString() &&
                files.isNotEmpty()
            ) {
                discTracks(game, source, files) + source
            } else {
                check(files.isEmpty()) { "Grouped media cannot be removed safely. Hide from Shelf to keep the files." }
                listOf(source)
            }
        for (uri in targets) {
            check(!dao.anotherOwner(uri.toString(), game.id)) {
                "Another cartridge uses this file. Hide from Shelf to keep the shared media."
            }
            check(deleteProbe.canDelete(uri)) {
                "In cartridge management, grant write access to the same library folder and retry."
            }
        }
        targets.forEachIndexed { i, uri ->
            check(sourceDeleter.delete(uri)) {
                "Deleted $i of ${targets.size} files. Check folder permissions and refresh."
            }
        }
    }

    private fun discTracks(
        game: Game,
        source: Uri,
        files: List<DataFile>,
    ): List<Uri> {
        val error = "GDI tracks changed or are incomplete. Refresh the library and check the disc folder."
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
        return files.map { file ->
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
                    check(
                        appContext.contentResolver.query(uri, columns, null, null, null)?.use {
                            it.moveToFirst() && it.getString(0) == file.fileName
                        } == true,
                    ) { error }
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
