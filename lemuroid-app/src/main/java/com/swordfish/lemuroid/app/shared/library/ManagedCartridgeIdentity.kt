package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.cartvault.Editions
import com.swordfish.lemuroid.app.mobile.feature.cartvault.archiveDirectory
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.flow.first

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
