package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.cartvault.Editions
import com.swordfish.lemuroid.app.mobile.feature.cartvault.archiveDirectory
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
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

internal enum class OwnershipKind(val reason: String, val proven: Boolean = false) {
    SOURCE("Same source", true),
    GRANT("Same document through another folder", true),
    MANAGED("Verified managed installation", true),
    DETACHED("Previously removed from the library"),
    SYSTEM("Different consoles"),
    MEMBER("Different archive entries"),
    ARCHIVE("Unverified installation or disconnected storage"),
    EDITION("Unverified modified edition"),
    CHANGED("Changed source or older registration"),
    METADATA("Different names, artwork or save aliases"),
}

internal data class OwnershipPair(val live: Game, val old: RetiredCartridge, val kind: OwnershipKind)

private fun classify(
    context: Context,
    editions: Editions,
    live: Game,
    old: RetiredCartridge,
): OwnershipKind {
    if (old.removedFiles != null) return OwnershipKind.DETACHED
    if (live.systemId != old.systemId) return OwnershipKind.SYSTEM
    if ((
            live.legacyFileName != null && live.legacyFileName != live.fileName &&
                old.legacyFileName != null && live.legacyFileName != old.legacyFileName
        ) ||
        (
            live.legacySourceUri != null && live.legacySourceUri != live.fileUri &&
                old.legacySourceUri != null && live.legacySourceUri != old.legacySourceUri
        ) ||
        (live.customName != null && old.customName != null && live.customName != old.customName) ||
        (live.customCoverUri != null && old.customCoverUri != null && live.customCoverUri != old.customCoverUri)
    ) {
        return OwnershipKind.METADATA
    }
    if (live.fileUri.substringAfter('#', "") != old.fileUri.substringAfter('#', "")) return OwnershipKind.MEMBER
    if (runCatching { ownedReinstall(context, editions, live, old) }.getOrDefault(false)) return OwnershipKind.MANAGED
    val sources = listOf(live.fileUri, old.fileUri)
    if (sources.any { "/cartvault-installed/" in it }) return OwnershipKind.ARCHIVE
    if (sources.any { "/cartpatch/" in it }) return OwnershipKind.EDITION
    if (sources.any { it.isBlank() }) return OwnershipKind.CHANGED
    if (live.fileUri == old.fileUri) return OwnershipKind.SOURCE
    if (live.fileUri.substringAfter('?', "") == old.fileUri.substringAfter('?', "") &&
        CartridgeSourceMatch.sameDocument(live.fileUri, old.fileUri)
    ) {
        return OwnershipKind.GRANT
    }
    return OwnershipKind.CHANGED
}

internal suspend fun RetrogradeDatabase.ownershipPairs(context: Context): List<OwnershipPair> =
    withTransaction {
        val ledger = retiredCartridgeDao().selectAll().associateBy { it.cartridgeId }
        if (ledger.isEmpty()) return@withTransaction emptyList()
        val editions = Editions(context, this)
        gameDao().selectShelfGames().first().mapNotNull { row ->
            val old = ledger[row.cartridgeId] ?: return@mapNotNull null
            OwnershipPair(row, old, classify(context, editions, row, old))
        }
    }

private suspend fun RetrogradeDatabase.consume(pair: OwnershipPair) {
    val (row, prior) = pair
    check(row.cartridgeId == prior.cartridgeId && row.systemId == prior.systemId && prior.removedFiles == null)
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
    retiredCartridgeDao().delete(listOf(prior))
}

internal suspend fun RetrogradeDatabase.confirmOwnership(
    context: Context,
    expected: OwnershipPair,
) {
    check(!LibraryRefreshJournal(context).pending()) { "Finish the pending refresh first." }
    withTransaction {
        check(expected.kind != OwnershipKind.METADATA && expected in ownershipPairs(context))
        consume(expected)
    }
}

/** Read, classify and consume only proved pairs at the same Room revision. */
internal suspend fun RetrogradeDatabase.repairManagedIdentities(context: Context) {
    withTransaction {
        ownershipPairs(context).filter { it.kind.proven }.forEach { consume(it) }
    }
}

internal fun List<OwnershipPair>.classification() =
    groupingBy { it.kind.name.lowercase(java.util.Locale.ROOT) }
        .eachCount().toSortedMap().entries.joinToString { (kind, count) -> "$kind=$count" }

internal suspend fun RetrogradeDatabase.prepareRefreshJournal(
    context: Context,
    journal: LibraryRefreshJournal,
    stage: (String) -> Unit = {},
    onProtected: ((List<OwnershipPair>) -> Unit)? = null,
) {
    if (journal.pending()) throw JournalFailure(JournalProblem.PENDING_REPLAY)
    stage("managed_identity_repair")
    val (games, retired, pairs) =
        withTransaction {
            val conflicts = ownershipPairs(context)
            conflicts.filter { it.kind.proven }.forEach { consume(it) }
            stage("journal_snapshot")
            Triple(
                gameDao().selectShelfGames().first(),
                retiredCartridgeDao().selectAll(),
                conflicts.filterNot { it.kind.proven },
            )
        }
    stage("journal_prepare")
    if (pairs.isEmpty() || onProtected == null) {
        try {
            journal.prepare(games, retired)
        } catch (failure: JournalFailure) {
            failure.conflicts = pairs.classification()
            throw failure
        }
    } else {
        journal.prepareProtected(games, retired)
        onProtected(pairs)
    }
}

internal suspend fun RetrogradeDatabase.replayRefreshJournal(
    journal: LibraryRefreshJournal,
    shelf: ShelfStore,
) {
    if (!journal.pending()) return
    val (games, retired) =
        withTransaction {
            gameDao().selectShelfGames().first() to retiredCartridgeDao().selectAll()
        }
    journal.reconcile(games, shelf, retired)
}
