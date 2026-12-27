package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.cartvault.Editions
import com.swordfish.lemuroid.app.mobile.feature.cartvault.archiveDirectory
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.first

/** Caller owns the publication transaction. Archive and edition IDs are content derived. */
internal fun RetrogradeDatabase.insertManaged(game: Game): Int {
    check(inTransaction())
    val retired = retiredCartridgeDao()
    val prior = retired.selectAll().singleOrNull { it.cartridgeId == game.cartridgeId }
    if (prior != null) {
        check(prior.removedFiles == null && prior.systemId == game.systemId) {
            "Restore the existing cartridge from Game Library before installing again."
        }
        retired.delete(listOf(prior))
    }
    val candidate = prior?.restore(game)?.copy(title = game.title) ?: game
    return gameDao().insert(listOf(candidate)).single().toInt().also { check(it > 0) }
}

/** Older builds could republish an exact owned URI without consuming its ordinary retirement. */
internal suspend fun RetrogradeDatabase.repairManagedIdentities(context: Context) {
    val retired = retiredCartridgeDao()
    val old = retired.selectAll().filter { it.removedFiles == null }.associateBy { it.cartridgeId }
    if (old.isEmpty()) return
    val games = gameDao().selectShelfGames().first().filter { it.cartridgeId in old }
    if (games.isEmpty()) return
    val editions = Editions(context, this)
    withTransaction {
        for (row in games) {
            val prior = old.getValue(row.cartridgeId)
            if (prior.systemId != row.systemId || prior.fileUri != row.fileUri) continue
            if (prior.fileName != row.fileName) continue
            if (archiveDirectory(context, row) == null && !editions.owns(row)) continue
            if (gameDao().selectByCartridgeId(row.cartridgeId) != row) continue
            if (prior != retired.selectAll().singleOrNull { it.cartridgeId == row.cartridgeId }) continue
            gameDao().update(
                row.copy(
                    customName = row.customName ?: prior.customName,
                    customCoverUri = row.customCoverUri ?: prior.customCoverUri,
                    isFavorite = row.isFavorite || prior.isFavorite,
                    lastPlayedAt = listOfNotNull(row.lastPlayedAt, prior.lastPlayedAt).maxOrNull(),
                    legacyFileName = prior.legacyFileName ?: row.legacyFileName,
                    legacySourceUri = prior.legacySourceUri ?: row.legacySourceUri,
                ),
            )
            retired.delete(listOf(prior))
        }
    }
}
