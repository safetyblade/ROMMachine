package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** Front-end evidence projection. A catalogue link must be explicit or confirmed, never title-only. */
internal object GemAchievementReview {
    data class Result(
        val player: String,
        val receipts: List<GemActivityStats.Receipt>,
        val progress: List<GemMilestones.Progress>,
        val snapshot: GemAchievementLedger.Snapshot,
    ) {
        val pending: List<GemMilestones.Progress>
            get() = if (!snapshot.notifications) {
                emptyList()
            } else {
                progress.filter { it.id in snapshot.earned && it.id !in snapshot.notified }
                    .sortedWith(
                        compareByDescending<GemMilestones.Progress> { it.tier.ordinal }
                            .thenBy { snapshot.earned[it.id] }
                            .thenBy { it.id },
                    )
            }
    }

    fun review(
        context: Context,
        games: List<Game>,
    ): Result {
        val local = GemRatingLocalStore.open(context)
        val player = local.session.profileId
        val allowed = games.map { it.cartridgeId }.toSet()
        val rows = GemActivityStats(context).receipts(player).filter { it.cartridge in allowed }
        val ledger = GemAchievementLedger(context, player)
        val qualified = rows.filter { it.millis >= GemMilestones.QUALIFYING_MS }.map { it.cartridge }.toSet()
        val completed = ledger.snapshot().completed.intersect(qualified)
        val ratings = local.repository.snapshot(local.session).records.count { it.score != null }
        val genres = runCatching {
            val catalogue = GemCatalogueVersions(context).load()
            val corrections = GemLocalCorrections(context)
            games.filter { it.cartridgeId in qualified }.mapNotNull { game ->
                val release =
                    corrections.read(game)?.let(catalogue.index::find)
                        ?: (catalogue.match(game) as? GemCatalogueIndex.Match.Confirmed)?.release
                release?.takeIf { it.systemId == game.systemId }?.let {
                    GemGenreTaxonomy.classify(it.primaryGenre, it.title).takeIf { classification ->
                        classification.gameEligible
                    }?.primary
                }
            }.distinct().size
        }.getOrNull()
        val evidence =
            GemMilestones.fromReceipts(rows, ratings, completed.size, games.map { it.systemId }.toSet())
                .copy(genres = genres)
        val progress = GemMilestones.evaluate(evidence)
        return Result(player, rows, progress, ledger.reconcile(progress))
    }
}
