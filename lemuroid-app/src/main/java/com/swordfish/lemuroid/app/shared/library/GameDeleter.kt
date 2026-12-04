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
) {
    internal suspend fun delete(
        game: Game,
        vaultVisibility: VaultVisibility? = null,
        deleteProgress: Boolean = true,
    ) {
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
            if (deleteProgress) cleanupCartridgeRecords(current, vaultVisibility)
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
        val managedRoot = File(appContext.filesDir, "pc-cartridges-v1").canonicalFile.toPath()
        check(!file.canonicalFile.toPath().startsWith(managedRoot)) {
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
