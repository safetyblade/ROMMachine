package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.cartvault.Editions
import com.swordfish.lemuroid.app.mobile.feature.cartvault.archiveDirectory
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import kotlinx.coroutines.flow.first

// Archive registration hashes console + ordered member digests. The enclosing
// directory is that content UUID. A rename or volume change does not change it.
private fun ownedReinstall(
    context: Context,
    editions: Editions,
    live: Game,
    old: RetiredCartridge,
): Boolean {
    if (old.removedFiles != null || old.systemId != live.systemId || old.cartridgeId != live.cartridgeId) return false
    val former = live.copy(fileUri = old.fileUri, fileName = old.fileName)
    if (editions.owns(live)) return editions.owns(former)
    if (archiveDirectory(context, live) == null || archiveDirectory(context, former) == null) return false
    if (old.fileUri == live.fileUri && old.fileName == live.fileName) return true

    fun alias(name: String) = "installed-${live.cartridgeId}." + name.substringAfterLast('.')
    return old.legacyFileName == alias(old.fileName) && live.legacyFileName == alias(live.fileName)
}

/** Older installs could republish a managed ID without consuming its ordinary retirement. */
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
            if (!ownedReinstall(context, editions, row, prior)) continue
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

// Registration can commit between two standalone reads. Snapshot both tables at
// one Room revision, including suspended games and deliberate removals.
internal suspend fun RetrogradeDatabase.prepareRefreshJournal(
    context: Context,
    journal: LibraryRefreshJournal,
    stage: (String) -> Unit = {},
) {
    stage("managed_identity_repair")
    repairManagedIdentities(context)
    stage("journal_snapshot")
    val (games, retired) =
        withTransaction {
            gameDao().selectShelfGames().first() to retiredCartridgeDao().selectAll()
        }
    stage("journal_prepare")
    journal.prepare(games, retired)
}
