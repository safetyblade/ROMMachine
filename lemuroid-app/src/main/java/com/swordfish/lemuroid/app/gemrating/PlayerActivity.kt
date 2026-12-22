package com.swordfish.lemuroid.app.gemrating

// B2-07 Player Activity: the product layer over the session data the app already
// records. Session receipts remain owned by GemActivityStats and achievements by
// GemAchievementLedger/GemMilestones — this file only aggregates them. There is no
// parallel stats store: every number here is derived from those existing records
// and from the library rows (lastPlayedAt / isFavorite) at read time.

/** One recorded play session, mapped from a GemActivityStats receipt. */
data class PlaySession(
    val sessionId: String,
    val cartridgeId: String,
    val systemId: String,
    val playMillis: Long,
    val lastPlayedAt: Long,
)

/** The library facts Player Activity needs, mapped from a Game row. */
data class LibraryGameView(
    val cartridgeId: String,
    val title: String,
    val systemId: String,
    val lastPlayedAt: Long?,
    val isFavorite: Boolean,
)

/** One achievement's display state, mapped from GemMilestones progress + the ledger. */
data class AchievementView(
    val id: String,
    val title: String,
    val unlocked: Boolean,
)

data class CartridgeActivity(
    val cartridgeId: String,
    val title: String?,
    val systemId: String,
    val sessions: Int,
    val playMillis: Long,
    val lastPlayedAt: Long,
    val isFavorite: Boolean,
)

data class PlayerActivitySummary(
    val totalSessions: Int,
    val totalPlayMillis: Long,
    val cartridgesPlayed: Int,
    val perCartridge: List<CartridgeActivity>,
    val recentlyPlayed: List<CartridgeActivity>,
    val favourites: List<CartridgeActivity>,
    val achievementsUnlocked: Int,
    val achievementsTotal: Int,
    val achievements: List<AchievementView>,
    val history: List<PlaySession> = emptyList(),
)

object PlayerActivity {
    /**
     * Builds the summary. Sessions are the primary evidence; a library row's own
     * lastPlayedAt is used only for a cartridge that has no session receipts, so a
     * game played before receipt recording still appears in Recently Played.
     * Receipts for cartridges no longer in the library are kept (history is not
     * rewritten by a library change) with a null title.
     */
    fun build(
        sessions: List<PlaySession>,
        library: List<LibraryGameView>,
        achievements: List<AchievementView>,
        recentLimit: Int = 10,
    ): PlayerActivitySummary {
        val libraryByCartridge = library.associateBy { it.cartridgeId }
        val sessionsByCartridge = sessions.groupBy { it.cartridgeId }
        val cartridgeIds = sessionsByCartridge.keys + library.filter { it.lastPlayedAt != null }.map { it.cartridgeId }
        val perCartridge =
            cartridgeIds.map { cartridgeId ->
                val rows = sessionsByCartridge[cartridgeId].orEmpty()
                val game = libraryByCartridge[cartridgeId]
                CartridgeActivity(
                    cartridgeId = cartridgeId,
                    title = game?.title,
                    systemId = rows.firstOrNull()?.systemId ?: game?.systemId ?: "",
                    sessions = rows.size,
                    playMillis = rows.sumOf { it.playMillis },
                    lastPlayedAt = rows.maxOfOrNull { it.lastPlayedAt } ?: game?.lastPlayedAt ?: 0L,
                    isFavorite = game?.isFavorite ?: false,
                )
            }
        val byRecency =
            perCartridge.sortedWith(
                compareByDescending<CartridgeActivity> {
                    it.lastPlayedAt
                }.thenBy { it.cartridgeId },
            )
        return PlayerActivitySummary(
            totalSessions = sessions.size,
            totalPlayMillis = sessions.sumOf { it.playMillis },
            cartridgesPlayed = sessionsByCartridge.size,
            perCartridge = byRecency,
            recentlyPlayed = byRecency.take(recentLimit),
            favourites = byRecency.filter { it.isFavorite },
            achievementsUnlocked = achievements.count { it.unlocked },
            achievementsTotal = achievements.size,
            achievements = achievements,
            history = sessions,
        )
    }
}
