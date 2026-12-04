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
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter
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
 * 1. The source files are deleted first — primary file and every indexed
 *    data file. If storage refuses any of them, the delete aborts with the
 *    library row untouched: deleting the row while a file remains would let
 *    the next scan resurrect the game.
 * 2. The library row and any retired identity for the cartridge are removed
 *    in one transaction (data files cascade). No retired record is created,
 *    so a later scan cannot resurrect the cartridge identity either.
 * 3. Per-cartridge records (saves, GEM receipts, achievements, ratings,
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
) {
    internal suspend fun delete(
        game: Game,
        vaultVisibility: VaultVisibility? = null,
    ) {
        withContext(Dispatchers.IO) {
            val current =
                database.gameDao().selectByCartridgeId(game.cartridgeId)
                    ?: throw IOException("The game is no longer in the library")
            refuseManagedPc(current)
            val dataFiles = database.dataFileDao().selectDataFilesForGame(current.id)
            val sourceUris =
                (dataFiles.map { it.fileUri } + current.fileUri).distinct()
            sourceUris.forEach { uri ->
                check(sourceDeleter.delete(Uri.parse(uri))) {
                    "Could not delete the game file; nothing was removed"
                }
            }
            database.withTransaction {
                database.retiredCartridgeDao().deleteByCartridgeId(current.cartridgeId)
                database.gameDao().delete(listOf(current))
            }
            cleanupCartridgeRecords(current, vaultVisibility)
        }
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
        val managed = runCatching { PcCartridgeStore(appContext.filesDir).resolve(file) }.getOrNull() ?: return
        check(managed.id.toString() != game.cartridgeId) {
            "Managed PC games are deleted from CARTVAULT recovery"
        }
    }

    private fun cleanupCartridgeRecords(
        game: Game,
        vaultVisibility: VaultVisibility?,
    ) {
        val cartridgeId = game.cartridgeId
        runCatching { saveBinding.deleteCartridgeData(cartridgeId) }
            .onFailure { Timber.w(it, "Save cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching { GemActivityStats(appContext).removeCartridge(cartridgeId) }
            .onFailure { Timber.w(it, "Activity cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching {
            achievementLedgers().forEach { it.removeCartridge(cartridgeId) }
        }.onFailure { Timber.w(it, "Achievement cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching { GemRatingLocalStore.open(appContext).removeCartridge(cartridgeId) }
            .onFailure { Timber.w(it, "Rating cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching { GemLocalCorrections(appContext).clear(game) }
            .onFailure { Timber.w(it, "Corrections cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching { customCoverManager.deleteCoversForGames(listOf(game)) }
            .onFailure { Timber.w(it, "Cover cleanup failed for deleted cartridge %s", cartridgeId) }
        runCatching { (vaultVisibility ?: VaultVisibility(appContext)).setHidden(cartridgeId, false) }
            .onFailure { Timber.w(it, "Visibility cleanup failed for deleted cartridge %s", cartridgeId) }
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
