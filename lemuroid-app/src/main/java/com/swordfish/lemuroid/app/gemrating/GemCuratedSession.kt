package com.swordfish.lemuroid.app.gemrating

import com.swordfish.lemuroid.lib.library.db.entity.Game

/**
 * Stage 3C.01: Curated three-game GEM discovery modes with genuine per-mode pool
 * differentiation and session-tracked Reroll rotation.
 */
internal enum class GemDiscoveryMode(
    val label: String,
    val subtitle: String,
) {
    GEM_PICKS(
        label = "GEM Picks",
        subtitle = "Three curated picks tailored to your taste",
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
 * Pure session-scoped three-game discovery selector.
 *
 * - Builds genuinely distinct candidate pools for GEM Picks, Shelf Finds, Hidden Gems, and DeckFit.
 * - Tracks seen work keys per mode so Reroll always replaces visible titles with fresh unseen
 *   candidates until the eligible pool is exhausted.
 * - Enforces excluded systems and optional Junior allowlist constraints.
 */
internal class GemCuratedSession {
    private val seenByMode = mutableMapOf<GemDiscoveryMode, MutableSet<String>>()
    private val lastBatchWorkKeys = mutableMapOf<GemDiscoveryMode, Set<String>>()
    private val rollCounts = mutableMapOf<GemDiscoveryMode, Int>()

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

        var unseen = uniquePool.filter { it.workKey !in seen }
        var cycleReset = false
        if (unseen.size < targetCount && seen.isNotEmpty()) {
            // Pool exhausted: restart session cycle while avoiding immediately repeating the previous batch
            // whenever enough distinct items exist.
            seen.clear()
            cycleReset = true
            val nonRepeating = uniquePool.filter { it.workKey !in previous }
            unseen =
                if (nonRepeating.size >= targetCount) {
                    nonRepeating
                } else {
                    nonRepeating + uniquePool.filter { it.workKey in previous }
                }
        }

        val chosen = selectDiverse(unseen, targetCount)
        chosen.forEach { seen += it.workKey }
        lastBatchWorkKeys[mode] = chosen.map { it.workKey }.toSet()
        val roll = (rollCounts[mode] ?: 0) + 1
        rollCounts[mode] = roll
        val remaining = uniquePool.count { it.workKey !in seen }

        return GemCuratedBatch(
            mode = mode,
            picks = chosen,
            totalEligible = uniquePool.size,
            remainingUnseen = remaining,
            cycleReset = cycleReset,
            rollNumber = roll,
        )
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
        // Pass 3: fill remaining slots with next highest-priority distinct works.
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
            // Prioritize unplayed cartridges first, then least recently played, interleaved across platforms.
            val ordered =
                shelfGames.sortedWith(
                    compareBy<Game> { it.lastPlayedAt != null }
                        .thenBy { it.lastPlayedAt ?: 0L }
                        .thenByDescending { it.isFavorite }
                        .thenBy { it.title },
                )
            return ordered.map { game ->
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
            val recommendations =
                if (input.ratings.isEmpty()) {
                    GemRatingRecommender.starter(catalogue, candidates, limit = 60)
                } else {
                    val ranked =
                        GemRatingRecommender.recommend(
                            catalogue = catalogue,
                            ratings = input.ratings,
                            limit = 60,
                            wildcardShare = (wildcardPercent.coerceIn(20, 50)) / 100.0,
                            candidateIds = candidates,
                        )
                    if (ranked.size >= DEFAULT_BATCH_SIZE) {
                        ranked
                    } else {
                        val existing = ranked.map { it.game.releaseId }.toSet()
                        ranked +
                            GemRatingRecommender.starter(catalogue, candidates - existing, limit = 30)
                    }
                }
            return recommendations.map { rec ->
                toCuratedPick(
                    rec = rec,
                    owned = rec.game.releaseId in input.ownedIds,
                    installedGame = installedByRelease[rec.game.releaseId],
                    mode = GemDiscoveryMode.GEM_PICKS,
                    hasPersonalRatings = input.ratings.isNotEmpty(),
                )
            }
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
            // lesser-known & deeper catalogue discoveries rather than repeating top headliners.
            val nonHeadliners =
                eligibleUnowned.filter { game ->
                    val prior = game.qualityPrior?.score100
                    prior == null || prior < HEADLINER_PRIOR_THRESHOLD
                }
            val effectivePool = if (nonHeadliners.size >= DEFAULT_BATCH_SIZE) nonHeadliners else eligibleUnowned
            val effectiveIds = effectivePool.map { it.releaseId }.toSet()

            val recs =
                if (input.ratings.isNotEmpty()) {
                    val personalised =
                        GemRatingRecommender.recommend(
                            catalogue = catalogue,
                            ratings = input.ratings,
                            limit = 60,
                            wildcardShare = maxOf(0.45, wildcardPercent / 100.0).coerceAtMost(0.50),
                            candidateIds = effectiveIds,
                        ).sortedWith(
                            compareByDescending<GemRatingRecommender.Recommendation> { it.wildcard }
                                .thenByDescending { it.novelty }
                                .thenByDescending { it.score }
                                .thenBy { it.game.title },
                        )
                    if (personalised.size >= DEFAULT_BATCH_SIZE) {
                        personalised
                    } else {
                        val existing = personalised.map { it.game.releaseId }.toSet()
                        personalised + buildUnderTheRadarStarter(effectivePool.filter { it.releaseId !in existing })
                    }
                } else {
                    buildUnderTheRadarStarter(effectivePool)
                }

            return recs.map { rec ->
                toCuratedPick(
                    rec = rec,
                    owned = false,
                    installedGame = null,
                    mode = GemDiscoveryMode.HIDDEN_GEMS,
                    hasPersonalRatings = input.ratings.isNotEmpty(),
                )
            }
        }

        private fun buildUnderTheRadarStarter(
            pool: List<GemRatingRecommender.Game>,
        ): List<GemRatingRecommender.Recommendation> {
            // Favor mid-tier acclaimed & deeper under-the-radar entries (deliberately distinct from
            // top-of-alphabet/headliner picks in GEM Picks), interleaved across platforms in a
            // separate order so Hidden Gems immediately feels distinct even on cold start.
            val byPlatform =
                pool.groupBy { it.platform }.values.map { group ->
                    val sorted =
                        group.sortedWith(
                            compareByDescending<GemRatingRecommender.Game> {
                                it.evidence == GemRatingRecommender.Evidence.EDITORIAL_PROVISIONAL
                            }.thenByDescending { game ->
                                val prior = game.qualityPrior?.score100
                                if (prior != null) {
                                    // Peak interest around 74–84 under-the-radar gems rather than 95+ blockbusters
                                    100.0 - kotlin.math.abs(prior - 79.0)
                                } else {
                                    0.0
                                }
                            }.thenByDescending { it.title },
                        )
                    // Rotate deeper entries ahead of the first alphabetical entry when multiple exist
                    if (sorted.size > 1) sorted.drop(1) + sorted.first() else sorted
                }.sortedByDescending { it.first().platform }

            val interleaved = mutableListOf<GemRatingRecommender.Game>()
            val seenWorks = mutableSetOf<String>()
            val maxDepth = (byPlatform.maxOfOrNull { it.size } ?: 0).coerceAtMost(20)
            for (depth in 0 until maxDepth) {
                for (group in byPlatform) {
                    val candidate = group.getOrNull(depth) ?: continue
                    if (seenWorks.add(candidate.verifiedWorkId ?: candidate.releaseId)) {
                        interleaved += candidate
                    }
                    if (interleaved.size >= 60) break
                }
                if (interleaved.size >= 60) break
            }
            return interleaved.map { game ->
                val genreLabel = game.primaryGenre?.takeIf { it.isNotBlank() }
                val reason =
                    if (genreLabel != null) {
                        "Lesser-known $genreLabel pick outside your current shelf."
                    } else {
                        "Under-the-radar catalogue discovery outside your current shelf."
                    }
                GemRatingRecommender.Recommendation(
                    game = game,
                    score = game.qualityPrior?.boost(0) ?: 0.0,
                    reason = reason,
                    wildcard = true,
                    novelty = 0.75,
                )
            }
        }

        private fun deckFitGenrePriority(genre: String?): Int =
            when (genre?.lowercase()) {
                "puzzle" -> 5
                "strategy", "tactical", "turn-based" -> 4
                "rpg", "role-playing" -> 3
                "adventure" -> 2
                else -> 1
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
            val scored =
                eligible.mapNotNull { game ->
                    val fit =
                        GemDeckFit.estimate(
                            game.releaseId,
                            game.platform,
                            game.primaryGenre,
                            game.title,
                            GemDeckFit.evidenceTraits(game.playstyle, game.mechanics),
                        )
                    val halfSteps = fit.halfSteps ?: return@mapNotNull null
                    if (halfSteps < 8) return@mapNotNull null
                    Triple(game, fit, halfSteps)
                }.sortedWith(
                    compareByDescending<Triple<GemRatingRecommender.Game, GemDeckFit.Estimate, Int>> { it.third }
                        .thenByDescending { deckFitGenrePriority(it.first.primaryGenre) }
                        .thenByDescending { it.first.platform }
                        .thenBy { it.first.title },
                )

            // Interleave across platforms ordered by highest touch-suitability first.
            val grouped =
                scored.groupBy { it.first.platform }.values.sortedWith(
                    compareByDescending<List<Triple<GemRatingRecommender.Game, GemDeckFit.Estimate, Int>>> {
                        it.first().third
                    }.thenByDescending {
                        deckFitGenrePriority(it.first().first.primaryGenre)
                    }.thenByDescending { it.first().first.platform },
                )
            val ordered = mutableListOf<Triple<GemRatingRecommender.Game, GemDeckFit.Estimate, Int>>()
            val seenWorks = mutableSetOf<String>()
            for (depth in 0 until 20) {
                for (group in grouped) {
                    val item = group.getOrNull(depth) ?: continue
                    if (seenWorks.add(item.first.verifiedWorkId ?: item.first.releaseId)) {
                        ordered += item
                    }
                    if (ordered.size >= 60) break
                }
                if (ordered.size >= 60) break
            }

            return ordered.map { (game, fit, _) ->
                val owned = game.releaseId in input.ownedIds
                GemCuratedPick(
                    id = game.releaseId,
                    workKey = game.verifiedWorkId ?: game.releaseId,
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
                )
            }
        }

        private fun toCuratedPick(
            rec: GemRatingRecommender.Recommendation,
            owned: Boolean,
            installedGame: Game?,
            mode: GemDiscoveryMode,
            hasPersonalRatings: Boolean,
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
                        game.primaryGenre?.let { "Curated $it starter pick from the offline catalogue." }
                            ?: "Curated starter pick from the offline catalogue."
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
            )
        }
    }
}
