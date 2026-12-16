package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile

/**
 * Reads the actual B2-07 activity summary from the existing session contracts:
 * GemActivityStats receipts (written by the gameplay process), the
 * GemAchievementLedger snapshot and GemMilestones progress for achievements, and
 * the caller's library rows for titles, favourites and last-played fallbacks.
 *
 * Read-only by design: unlike GemAchievementReview this service never reconciles
 * or writes the ledger — opening Player Activity must not mutate achievement
 * state. The player resolution and the multi-player authority check mirror
 * GemAchievementReview exactly.
 */
internal class PlayerActivityService(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun load(games: List<Game>): PlayerActivitySummary {
        check(!PlayerProfile.MULTI_PLAYER_ENABLED) { "Achievement profile authority is not connected" }
        val player = GemRatingLocalStore.open(appContext).session.profileId
        val receipts = GemActivityStats(appContext).receipts(player)
        val sessions =
            receipts.map { receipt ->
                PlaySession(
                    sessionId = receipt.session,
                    cartridgeId = receipt.cartridge,
                    systemId = receipt.system,
                    playMillis = receipt.millis,
                    lastPlayedAt = receipt.lastPlayed,
                )
            }
        val library =
            games.map { game ->
                LibraryGameView(
                    cartridgeId = game.cartridgeId,
                    title = game.displayName(),
                    systemId = game.systemId,
                    lastPlayedAt = game.lastPlayedAt,
                    isFavorite = game.isFavorite,
                )
            }
        val ledger = GemAchievementLedger(appContext, player).snapshot()
        val ratings =
            GemRatingLocalStore.open(appContext).let { store ->
                store.repository
                    .snapshot(store.session)
                    .records
                    .count { it.score != null }
            }
        val qualified = receipts.filter { it.millis >= GemMilestones.QUALIFYING_MS }.map { it.cartridge }.toSet()
        val completed = ledger.completed.intersect(qualified)
        val evidence = GemMilestones.fromReceipts(receipts, ratings, completed.size, games.map { it.systemId }.toSet())
        val achievements =
            GemMilestones.evaluate(evidence).map { progress ->
                AchievementView(
                    id = progress.id,
                    title = progress.title,
                    unlocked = progress.id in ledger.earned || progress.unlocked,
                )
            }
        return PlayerActivity.build(sessions, library, achievements)
    }
}
