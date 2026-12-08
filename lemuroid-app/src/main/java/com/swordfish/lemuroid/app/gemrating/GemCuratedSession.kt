package com.swordfish.lemuroid.app.gemrating

import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

/**
 * Stage 3C.01: Curated three-game GEM discovery modes with catalogue-wide weighted
 * sampling, genuine per-mode pool differentiation, persistent freshness memory, and
 * session-tracked Reroll rotation.
 */
internal enum class GemDiscoveryMode(
    val label: String,
    val subtitle: String,
) {
    GEM_PICKS(
        label = "GEM Picks",
        subtitle = "Three curated picks drawn from across the full catalogue",
    ),
    SHELF_FINDS(
        label = "Shelf Finds",
        subtitle = "Rediscover three cartridges already on your shelf",
    ),
    HIDDEN_GEMS(
        label = "Hidden Gems",
        subtitle = "Under-the-radar discoveries beyond the headline classics",
    ),
    DECKFIT(
        label = "DeckFit",
        subtitle = "Three titles well suited to handheld touch controls",
    ),
}

internal data class GemCuratedPick(
    val id: String,
    val workKey: String,
    val title: String,
    val platform: String,
    val primaryGenre: String?,
    val owned: Boolean,
    val installedGame: Game?,
    val releaseId: String?,
    val conciseReason: String,
    val deckFitText: String,
    val evidenceBadge: String,
    val wildcard: Boolean = false,
    val weight: Double = 1.0,
)

internal data class GemCuratedBatch(
    val mode: GemDiscoveryMode,
    val picks: List<GemCuratedPick>,
    val totalEligible: Int,
    val remainingUnseen: Int,
    val cycleReset: Boolean,
    val rollNumber: Int,
)

/**
 * Session-scoped catalogue-wide three-game discovery selector.
 *
 * - Builds uncapped candidate pools covering ALL eligible catalogue works for each mode
 *   (no artificial 60-item ceiling).
 * - Uses weighted randomized sampling (Efraimidis-Spirakis keys) seeded per session and roll,
 *   deprioritizing titles shown in recent sessions so reopening GEM stays fresh and never
 *   deterministically restarts on the same headliner.
 * - Enforces platform and genre diversity across the 3 drawn slots while guaranteeing zero
 *   repeats within a session until the full eligible pool is exhausted.
 * - Strictly honours excluded systems and optional Junior allowlist constraints.
 */
internal class GemCuratedSession(
    private val sessionSeed: Long = System.nanoTime(),
    initialRecentlyShown: Map<GemDiscoveryMode, Set<String>> = emptyMap(),
) {
    private val seenByMode = mutableMapOf<GemDiscoveryMode, MutableSet<String>>()
    private val lastBatchWorkKeys = mutableMapOf<GemDiscoveryMode, Set<String>>()
    private val rollCounts = mutableMapOf<GemDiscoveryMode, Int>()
    private val persistedRecentByMode =
        initialRecentlyShown.mapValues { it.value.toMutableSet() }.toMutableMap()

    fun reset(mode: GemDiscoveryMode? = null) {
        if (mode == null) {
            seenByMode.clear()
            lastBatchWorkKeys.clear()
            rollCounts.clear()
        } else {
            seenByMode.remove(mode)
            lastBatchWorkKeys.remove(mode)
            rollCounts.remove(mode)
        }
    }

    fun draw(
        mode: GemDiscoveryMode,
        pool: List<GemCuratedPick>,
        batchSize: Int = DEFAULT_BATCH_SIZE,
    ): GemCuratedBatch {
        val uniquePool = pool.distinctBy { it.workKey }
        if (uniquePool.isEmpty()) {
            return GemCuratedBatch(
                mode = mode,
                picks = emptyList(),
                totalEligible = 0,
                remainingUnseen = 0,
                cycleReset = false,
                rollNumber = rollCounts[mode] ?: 0,
            )
        }
        val targetCount = minOf(batchSize, uniquePool.size)
        val seen = seenByMode.getOrPut(mode) { mutableSetOf() }
        val previous = lastBatchWorkKeys[mode].orEmpty()
        val persistedRecent = persistedRecentByMode[mode].orEmpty()

        var unseen = uniquePool.filter { it.workKey !in seen }
        var cycleReset = false
        var prioritizedUnseen: List<GemCuratedPick>? = null
        var fallbackRepeating: List<GemCuratedPick>? = null
        if (unseen.size < targetCount && seen.isNotEmpty()) {
            // Full eligible pool exhausted: restart cycle while prioritizing items not in the
            // immediately prior batch so Reroll always surfaces fresh games when >targetCount exist.
            seen.clear()
            cycleReset = true
            val nonRepeating = uniquePool.filter { it.workKey !in previous }
            if (nonRepeating.size >= targetCount) {
                unseen = nonRepeating
            } else {
                prioritizedUnseen = nonRepeating
                fallbackRepeating = uniquePool.filter { it.workKey in previous }
                unseen = nonRepeating + fallbackRepeating
            }
        }

        val nextRoll = (rollCounts[mode] ?: 0) + 1
        val rng = Random(sessionSeed xor (mode.ordinal.toLong() * 0x517CC1B727220A95UL.toLong()) xor nextRoll.toLong())
        val orderedCandidates =
            if (prioritizedUnseen != null && fallbackRepeating != null) {
                weightedShuffle(
                    candidates = prioritizedUnseen,
                    persistedRecent = persistedRecent,
                    rng = rng,
                ) +
                    weightedShuffle(
                        candidates = fallbackRepeating,
                        persistedRecent = persistedRecent,
                        rng = rng,
                    )
            } else {
                weightedShuffle(
                    candidates = unseen,
                    persistedRecent = persistedRecent,
                    rng = rng,
                )
            }
        val chosen =
            if (prioritizedUnseen != null && prioritizedUnseen.size < targetCount) {
                val leading = orderedCandidates.take(prioritizedUnseen.size)
                val remainingNeeded = targetCount - leading.size
                val trailingPool = orderedCandidates.drop(prioritizedUnseen.size)
                leading + selectDiverse(trailingPool, remainingNeeded)
            } else {
                selectDiverse(orderedCandidates, targetCount)
            }
        chosen.forEach { seen += it.workKey }
        lastBatchWorkKeys[mode] = chosen.map { it.workKey }.toSet()
        rollCounts[mode] = nextRoll
        val remaining = uniquePool.count { it.workKey !in seen }

        return GemCuratedBatch(
            mode = mode,
            picks = chosen,
            totalEligible = uniquePool.size,
            remainingUnseen = remaining,
            cycleReset = cycleReset,
            rollNumber = nextRoll,
        )
    }

    /**
     * Weighted random ordering (Efraimidis-Spirakis algorithm: key = -ln(u) / weight, smallest first).
     * Higher-weight candidates surface more frequently while every eligible item across the full
     * catalogue retains genuine probability of selection. Recently shown cross-session titles
     * receive a strong recency penalty without being permanently excluded.
     */
    private fun weightedShuffle(
        candidates: List<GemCuratedPick>,
        persistedRecent: Set<String>,
        rng: Random,
    ): List<GemCuratedPick> {
        if (candidates.size <= 1) return candidates
        return candidates.map { pick ->
            val baseWeight = pick.weight.coerceAtLeast(0.15)
            val effectiveWeight =
                if (pick.workKey in persistedRecent) {
                    (baseWeight * RECENT_SESSION_PENALTY).coerceAtLeast(0.02)
                } else {
                    baseWeight
                }
            val u = rng.nextDouble().coerceIn(1e-9, 1.0 - 1e-9)
            val key = -ln(u) / effectiveWeight
            pick to key
        }.sortedBy { it.second }.map { it.first }
    }

    private fun selectDiverse(
        candidates: List<GemCuratedPick>,
        count: Int,
    ): List<GemCuratedPick> {
        if (candidates.size <= count) return candidates
        val picked = mutableListOf<GemCuratedPick>()
        val usedWorks = mutableSetOf<String>()
        val usedPlatforms = mutableSetOf<String>()
        val usedGenres = mutableSetOf<String>()

        // Pass 1: maximize both platform and genre diversity across the 3 slots.
        for (candidate in candidates) {
            if (picked.size >= count) break
            val genre = candidate.primaryGenre?.lowercase()
            if (candidate.workKey !in usedWorks &&
                candidate.platform !in usedPlatforms &&
                (genre == null || genre !in usedGenres)
            ) {
                picked += candidate
                usedWorks += candidate.workKey
                usedPlatforms += candidate.platform
                if (genre != null) usedGenres += genre
            }
        }
        // Pass 2: maximize platform diversity.
        for (candidate in candidates) {
            if (picked.size >= count) break
            if (candidate.workKey !in usedWorks && candidate.platform !in usedPlatforms) {
                picked += candidate
                usedWorks += candidate.workKey
                usedPlatforms += candidate.platform
            }
        }
        // Pass 3: fill remaining slots with next weighted distinct works.
        for (candidate in candidates) {
            if (picked.size >= count) break
            if (candidate.workKey !in usedWorks) {
                picked += candidate
                usedWorks += candidate.workKey
            }
        }
        return picked
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 3
        private const val HEADLINER_PRIOR_THRESHOLD = 88.0
        private const val RECENT_SESSION_PENALTY = 0.08

        fun buildPool(
            mode: GemDiscoveryMode,
            input: GemDiscovery.Input,
            shelfGames: List<Game>,
            installedByRelease: Map<String, Game>,
            wildcardPercent: Int,
            excludedSystems: Set<String> = emptySet(),
            juniorAllowedCartridgeIds: Set<String>? = null,
        ): List<GemCuratedPick> {
            val allowedShelf =
                shelfGames.filter { game ->
                    game.systemId !in excludedSystems &&
                        (juniorAllowedCartridgeIds == null || game.cartridgeId in juniorAllowedCartridgeIds)
                }
            val allowedCatalogue =
                if (juniorAllowedCartridgeIds != null) {
                    val allowedOwnedReleaseIds =
                        installedByRelease.filterValues { it.cartridgeId in juniorAllowedCartridgeIds }.keys
                    input.catalogue.filter {
                        it.platform !in excludedSystems && it.releaseId in allowedOwnedReleaseIds
                    }
                } else {
                    input.catalogue.filter { it.platform !in excludedSystems }
                }

            return when (mode) {
                GemDiscoveryMode.SHELF_FINDS ->
                    buildShelfFindsPool(allowedShelf, input, installedByRelease)
                GemDiscoveryMode.GEM_PICKS ->
                    buildGemPicksPool(allowedCatalogue, input, installedByRelease, wildcardPercent)
                GemDiscoveryMode.HIDDEN_GEMS ->
                    buildHiddenGemsPool(allowedCatalogue, input, wildcardPercent)
                GemDiscoveryMode.DECKFIT ->
                    buildDeckFitPool(allowedCatalogue, input, installedByRelease)
            }
        }

        private fun buildShelfFindsPool(
            shelfGames: List<Game>,
            input: GemDiscovery.Input,
            installedByRelease: Map<String, Game>,
        ): List<GemCuratedPick> {
            val releaseByCartridgeId = installedByRelease.entries.associate { (relId, g) -> g.cartridgeId to relId }
            val catalogueById = input.catalogue.associateBy { it.releaseId }
            val now = System.currentTimeMillis()
            return shelfGames.map { game ->
                val releaseId = releaseByCartridgeId[game.cartridgeId]
                val catGame = releaseId?.let { catalogueById[it] }
                val fit =
                    GemDeckFit.estimate(
                        releaseId = releaseId ?: game.cartridgeId,
                        systemId = game.systemId,
                        primaryGenre = catGame?.primaryGenre,
                        title = game.title,
                        traits =
                            if (catGame != null) {
                                GemDeckFit.evidenceTraits(catGame.playstyle, catGame.mechanics)
                            } else {
                                emptySet()
                            },
                    )
                val reason =
                    when {
                        game.lastPlayedAt == null && game.isFavorite ->
                            "Favourited on your shelf and still waiting for its first play session."
                        game.lastPlayedAt == null ->
                            "Ready on your shelf — never launched yet."
                        else ->
                            "Previously played on your shelf; worth revisiting."
                    }
                val daysSincePlay =
                    game.lastPlayedAt?.let { ((now - it).coerceAtLeast(0L) / 86_400_000.0) }
                val weight =
                    when {
                        game.lastPlayedAt == null && game.isFavorite -> 3.2
                        game.lastPlayedAt == null -> 2.4
                        daysSincePlay != null && daysSincePlay > 14.0 -> 1.6
                        else -> 1.0
                    }
                GemCuratedPick(
                    id = game.cartridgeId,
                    workKey = catGame?.verifiedWorkId ?: releaseId ?: game.cartridgeId,
                    title = game.title,
                    platform = game.systemId,
                    primaryGenre = catGame?.primaryGenre,
                    owned = true,
                    installedGame = game,
                    releaseId = releaseId,
                    conciseReason = reason,
                    deckFitText = fit.displayText,
                    evidenceBadge = if (game.lastPlayedAt == null) "Unplayed on shelf" else "On your shelf",
                    weight = weight,
                )
            }
        }

        private fun buildGemPicksPool(
            catalogue: List<GemRatingRecommender.Game>,
            input: GemDiscovery.Input,
            installedByRelease: Map<String, Game>,
            wildcardPercent: Int,
        ): List<GemCuratedPick> {
            val allowedIds = catalogue.map { it.releaseId }.toSet()
            val candidates = input.candidates(GemDiscovery.Scope.FOR_YOU).intersect(allowedIds)
            val eligible =
                catalogue.filter {
                    it.releaseId in candidates && it.eligibility == GemRatingRecommender.Eligibility.GAME
                }
            if (eligible.isEmpty()) return emptyList()

            val byWork = linkedMapOf<String, GemCuratedPick>()
            if (input.ratings.isNotEmpty()) {
                val ranked =
                    GemRatingRecommender.recommend(
                        catalogue = catalogue,
                        ratings = input.ratings,
                        limit = eligible.size,
                        wildcardShare = (wildcardPercent.coerceIn(20, 50)) / 100.0,
                        candidateIds = candidates,
                    )
                for (rec in ranked) {
                    val key = rec.game.verifiedWorkId ?: rec.game.releaseId
                    if (key in byWork) continue
                    val scoreWeight = (1.0 + rec.score.coerceAtLeast(0.0) * 1.4 + rec.novelty * 0.6).coerceIn(0.6, 5.0)
                    byWork[key] =
                        toCuratedPick(
                            rec = rec,
                            owned = rec.game.releaseId in input.ownedIds,
                            installedGame = installedByRelease[rec.game.releaseId],
                            mode = GemDiscoveryMode.GEM_PICKS,
                            hasPersonalRatings = true,
                            weight = scoreWeight,
                        )
                }
            }

            // Include EVERY remaining eligible catalogue work (no 60-item cap!) with balanced
            // quality + exploration weights so deep catalogue titles participate naturally.
            for (game in eligible) {
                val key = game.verifiedWorkId ?: game.releaseId
                if (key in byWork) continue
                val prior = game.qualityPrior?.score100
                val weight =
                    when {
                        prior != null && prior >= 90.0 -> 2.4
                        prior != null && prior >= 80.0 -> 2.0
                        prior != null && prior >= 70.0 -> 1.5
                        else -> 1.0
                    }
                val rec =
                    GemRatingRecommender.Recommendation(
                        game = game,
                        score = game.qualityPrior?.boost(0) ?: 0.0,
                        reason = "",
                        wildcard = false,
                    )
                byWork[key] =
                    toCuratedPick(
                        rec = rec,
                        owned = game.releaseId in input.ownedIds,
                        installedGame = installedByRelease[game.releaseId],
                        mode = GemDiscoveryMode.GEM_PICKS,
                        hasPersonalRatings = input.ratings.isNotEmpty(),
                        weight = weight,
                    )
            }
            return byWork.values.toList()
        }

        private fun buildHiddenGemsPool(
            catalogue: List<GemRatingRecommender.Game>,
            input: GemDiscovery.Input,
            wildcardPercent: Int,
        ): List<GemCuratedPick> {
            val allowedIds = catalogue.map { it.releaseId }.toSet()
            val discoverIds = input.candidates(GemDiscovery.Scope.DISCOVER).intersect(allowedIds)
            val eligibleUnowned =
                catalogue.filter {
                    it.releaseId in discoverIds && it.eligibility == GemRatingRecommender.Eligibility.GAME
                }
            if (eligibleUnowned.isEmpty()) return emptyList()

            // Exclude mainstream/top-prominence headliners so Hidden Gems genuinely surfaces
            // lesser-known & deeper catalogue discoveries across the ENTIRE eligible catalogue.
            val nonHeadliners =
                eligibleUnowned.filter { game ->
                    val prior = game.qualityPrior?.score100
                    prior == null || prior < HEADLINER_PRIOR_THRESHOLD
                }
            val effectivePool = if (nonHeadliners.size >= DEFAULT_BATCH_SIZE) nonHeadliners else eligibleUnowned
            val effectiveIds = effectivePool.map { it.releaseId }.toSet()

            val byWork = linkedMapOf<String, GemCuratedPick>()
            if (input.ratings.isNotEmpty()) {
                val personalised =
                    GemRatingRecommender.recommend(
                        catalogue = catalogue,
                        ratings = input.ratings,
                        limit = effectivePool.size,
                        wildcardShare = maxOf(0.45, wildcardPercent / 100.0).coerceAtMost(0.50),
                        candidateIds = effectiveIds,
                    )
                for (rec in personalised) {
                    val key = rec.game.verifiedWorkId ?: rec.game.releaseId
                    if (key in byWork) continue
                    val w = (1.2 + rec.novelty * 1.5 + if (rec.wildcard) 0.7 else 0.0).coerceIn(0.8, 4.5)
                    byWork[key] =
                        toCuratedPick(
                            rec = rec,
                            owned = false,
                            installedGame = null,
                            mode = GemDiscoveryMode.HIDDEN_GEMS,
                            hasPersonalRatings = true,
                            weight = w,
                        )
                }
            }

            // Include ALL remaining eligible unowned non-headliners without any 60-item ceiling.
            for (game in effectivePool) {
                val key = game.verifiedWorkId ?: game.releaseId
                if (key in byWork) continue
                val prior = game.qualityPrior?.score100
                val sweetSpot =
                    if (prior != null) {
                        (1.0 + ((20.0 - abs(prior - 79.0)).coerceAtLeast(0.0) / 14.0))
                    } else {
                        1.15
                    }
                val editorialBoost =
                    if (game.evidence == GemRatingRecommender.Evidence.EDITORIAL_PROVISIONAL) 1.25 else 1.0
                val genreLabel = game.primaryGenre?.takeIf { it.isNotBlank() }
                val reason =
                    if (genreLabel != null) {
                        "Lesser-known $genreLabel pick outside your current shelf."
                    } else {
                        "Under-the-radar catalogue discovery outside your current shelf."
                    }
                val rec =
                    GemRatingRecommender.Recommendation(
                        game = game,
                        score = game.qualityPrior?.boost(0) ?: 0.0,
                        reason = reason,
                        wildcard = true,
                        novelty = 0.75,
                    )
                byWork[key] =
                    toCuratedPick(
                        rec = rec,
                        owned = false,
                        installedGame = null,
                        mode = GemDiscoveryMode.HIDDEN_GEMS,
                        hasPersonalRatings = input.ratings.isNotEmpty(),
                        weight = sweetSpot * editorialBoost,
                    )
            }
            return byWork.values.toList()
        }

        private fun deckFitGenrePriority(genre: String?): Double =
            when (genre?.lowercase()) {
                "puzzle" -> 1.6
                "strategy", "tactical", "turn-based" -> 1.45
                "rpg", "role-playing" -> 1.3
                "adventure" -> 1.15
                else -> 1.0
            }

        private fun buildDeckFitPool(
            catalogue: List<GemRatingRecommender.Game>,
            input: GemDiscovery.Input,
            installedByRelease: Map<String, Game>,
        ): List<GemCuratedPick> {
            val allowedIds = catalogue.map { it.releaseId }.toSet()
            val candidates = input.candidates(GemDiscovery.Scope.FOR_YOU).intersect(allowedIds)
            val eligible =
                catalogue.filter {
                    it.releaseId in candidates && it.eligibility == GemRatingRecommender.Eligibility.GAME
                }
            val byWork = linkedMapOf<String, GemCuratedPick>()
            for (game in eligible) {
                val key = game.verifiedWorkId ?: game.releaseId
                if (key in byWork) continue
                val fit =
                    GemDeckFit.estimate(
                        game.releaseId,
                        game.platform,
                        game.primaryGenre,
                        game.title,
                        GemDeckFit.evidenceTraits(game.playstyle, game.mechanics),
                    )
                val halfSteps = fit.halfSteps ?: continue
                if (halfSteps < 8) continue
                val fitWeight = (1.0 + (halfSteps - 7) * 0.55) * deckFitGenrePriority(game.primaryGenre)
                val owned = game.releaseId in input.ownedIds
                byWork[key] =
                    GemCuratedPick(
                        id = game.releaseId,
                        workKey = key,
                        title = game.title,
                        platform = game.platform,
                        primaryGenre = game.primaryGenre,
                        owned = owned,
                        installedGame = installedByRelease[game.releaseId],
                        releaseId = game.releaseId,
                        conciseReason = fit.evidenceText,
                        deckFitText = fit.displayText,
                        evidenceBadge = "Touchscreen suitability · estimate",
                        wildcard = false,
                        weight = fitWeight,
                    )
            }
            return byWork.values.toList()
        }

        private fun toCuratedPick(
            rec: GemRatingRecommender.Recommendation,
            owned: Boolean,
            installedGame: Game?,
            mode: GemDiscoveryMode,
            hasPersonalRatings: Boolean,
            weight: Double = 1.0,
        ): GemCuratedPick {
            val game = rec.game
            val fit =
                GemDeckFit.estimate(
                    game.releaseId,
                    game.platform,
                    game.primaryGenre,
                    game.title,
                    GemDeckFit.evidenceTraits(game.playstyle, game.mechanics),
                )
            val conciseReason =
                when {
                    rec.reason.isNotBlank() &&
                        rec.reason != "Discovery pick" &&
                        rec.reason != "Explore the catalogue" -> rec.reason
                    mode == GemDiscoveryMode.HIDDEN_GEMS ->
                        game.primaryGenre?.let { "Under-the-radar $it pick worth exploring." }
                            ?: "Under-the-radar catalogue title worth exploring."
                    hasPersonalRatings ->
                        "Matches your taste profile across ${game.primaryGenre ?: "featured genres"}."
                    else ->
                        game.primaryGenre?.let { "Curated $it discovery from across the catalogue." }
                            ?: "Curated discovery from across the offline catalogue."
                }
            val evidenceBadge =
                when {
                    owned -> "On your shelf"
                    hasPersonalRatings && rec.wildcard -> "Wildcard taste match"
                    hasPersonalRatings -> "Taste match · local ratings"
                    game.evidence == GemRatingRecommender.Evidence.SOURCE_BACKED -> "Source-backed catalogue entry"
                    else -> "Offline catalogue · research estimate"
                }
            return GemCuratedPick(
                id = game.releaseId,
                workKey = game.verifiedWorkId ?: game.releaseId,
                title = game.title,
                platform = game.platform,
                primaryGenre = game.primaryGenre,
                owned = owned,
                installedGame = installedGame,
                releaseId = game.releaseId,
                conciseReason = conciseReason,
                deckFitText = fit.displayText,
                evidenceBadge = evidenceBadge,
                wildcard = rec.wildcard,
                weight = weight,
            )
        }
    }
}
