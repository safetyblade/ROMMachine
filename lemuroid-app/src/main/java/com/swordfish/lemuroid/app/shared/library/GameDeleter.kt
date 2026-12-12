package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.mobile.feature.cartmod.VaultVisibility
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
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
 * owner asked for, as opposed to hiding (presentation only) or the managed-PC
 * move to recovery (reversible, frees nothing).
 *
 * Order is the safety contract:
 * 1. Remove a single unshared source. Providers expose no safe rollback for
 *    a sequence of deletes, so grouped media must be kept intact.
 * 2. Remove the library row in a transaction (data files cascade). Keep a retired
 *    identity when retaining progress, so reimport can reconnect to it.
 * 3. For explicitly requested progress deletion, per-cartridge records (saves, GEM receipts, achievements, ratings,
 *    corrections, covers, hidden flag) are cleaned up best-effort; a failure
 *    there leaves an inert orphan keyed by a cartridge that no longer exists,
 *    never a resurrection path. Past support reports keep their cartridgeId:
 *    they are historical evidence and are deliberately not rewritten.
 *
 * Callers must hold the library refresh lock and idle game access, exactly
 * like the managed-PC removal flow.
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
            refuseManagedPc(current)
            val dataFiles = database.dataFileDao().selectDataFilesForGame(current.id)
            check(dataFiles.all { it.fileUri == current.fileUri }) { "Grouped media cannot be removed safely" }
            check(!database.dataFileDao().isSharedSource(current.fileUri, current.id)) {
                "This file belongs to another cartridge"
            }
            // PREP-10 Step 2 (re-scoped): non-destructive pre-flight, so a refusal —
            // most commonly a SAF folder that is still read-only — is explained before
            // any delete is attempted. The verified-gone check below is unchanged.
            check(deleteProbe.canDelete(Uri.parse(current.fileUri))) {
                "Storage cannot delete this game file yet. If it lives in a SAF library " +
                    "folder, grant write access to that folder and try again."
            }
            check(sourceDeleter.delete(Uri.parse(current.fileUri))) {
                "Storage did not confirm deletion of the game file"
            }
            database.withTransaction {
                database.retiredCartridgeDao().deleteByCartridgeId(current.cartridgeId)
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

    /**
     * Managed PC media has its own verified two-step delete (move to
     * recovery, then permanent purge in CARTVAULT). Deleting its archive
     * directly here would bypass the store's ownership checks and strand the
     * cartridge's workspace, so it is refused rather than approximated.
     */
    private fun refuseManagedPc(game: Game) {
        val uri = Uri.parse(game.fileUri)
        if (uri.scheme != "file") return
        val file = uri.path?.let(::File) ?: return
        val managedRoot = File(appContext.filesDir, "pc-cartridges-v1").canonicalFile.toPath()
        check(!file.canonicalFile.toPath().startsWith(managedRoot)) {
            "Managed PC games are deleted from CARTVAULT recovery"
        }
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
