package com.swordfish.lemuroid.app.gemrating

// B2-12 GEM Discovery: the discovery/recommendation surface logic over merged
// provenance records, enforcing Roxy's production boundaries (GEM-RANK-03 lane)
// in code. This file is a pure projection: it never mutates setup, preferences
// or any stored record, and it never invents a rating — a game with no
// production-eligible score is UNRATED (its eligible score is null).
//
// What feeds this in-tree today: PREP-06's GemProvenanceMerge preserves
// provenance on GemRatingRecord, but that record's provenance set
// (PERSONAL / CRITIC_OVERLAY / REDUMP_METADATA) is too coarse to decide Roxy
// eligibility, so discovery consumes the richer merged record defined here.
// GEM-RANK-03A (CC0 Wikidata reconciliation, Roxy's lane) has NOT landed in
// this tree; when it does, its validated records populate
// GemMergedProvenanceRecord with source WIKIDATA_CC0 + validated = true and
// become eligible with no change here.

/** Where a merged record's score came from, in Roxy's production-boundary terms. */
enum class GemScoreSource {
    /** Validated CC0 Wikidata-derived data (GEM-RANK-03A). Production-eligible once validated. */
    WIKIDATA_CC0,

    /** A crosswalk source whose licence permits product use. Production-eligible once validated. */
    PERMITTED_CROSSWALK,

    /** A validated classification-derived signal (GEM-CLASS-01). Production-eligible once validated. */
    VALIDATED_CLASSIFICATION,

    /** UVL: identity/matching metadata only (GEM-RANK-03B). Scores are NEVER product-eligible. */
    UVL,

    /** IGDB: no permission. Scores are never product-eligible. */
    IGDB,

    /** MobyGames: no permission. Scores are never product-eligible. */
    MOBYGAMES,

    /** Anything else: not production-eligible until Roxy's lane rules otherwise. */
    OTHER,
}

/**
 * One merged provenance record as discovery consumes it: the score a source
 * contributed, the provenance of that score, and the GEM-RANK-03C state.
 * [uvlIdentity] is UVL identity/matching metadata (GEM-RANK-03B); it may pass
 * through to surfaces flagged as metadata only and never carries a score.
 */
data class GemMergedProvenanceRecord(
    val discIdentity: String,
    val cartridgeId: String?,
    val title: String,
    val systemId: String,
    val score: Double?,
    val scoreSource: GemScoreSource?,
    val validated: Boolean,
    val withheld: Boolean,
    val classification: String?,
    val completeness: Double,
    val uvlIdentity: String? = null,
)

/**
 * A game as a discovery surface may show it. [eligibleScore] is the ONLY score
 * a surface may display or rank by; null means UNRATED. [uvlIdentityMetadata]
 * is metadata only and is never a score, a rank input or an aggregate input.
 */
data class GemDiscoveryEntry(
    val discIdentity: String,
    val cartridgeId: String?,
    val title: String,
    val systemId: String,
    val eligibleScore: Double?,
    val classification: String?,
    val completeness: Double,
    val uvlIdentityMetadata: String?,
) {
    val isRated: Boolean get() = eligibleScore != null
}

/** Roxy's production boundaries, enforced as the single eligibility gate for every surface. */
object GemDiscoveryEligibility {
    private val eligibleSources =
        setOf(
            GemScoreSource.WIKIDATA_CC0,
            GemScoreSource.PERMITTED_CROSSWALK,
            GemScoreSource.VALIDATED_CLASSIFICATION,
        )

    /**
     * A record may contribute its score to a surfaced/ranked output ONLY when
     * the score exists, the record is not withheld/conflicted (GEM-RANK-03C
     * holds are ineligible until resolved), the provenance is validated, and
     * the source is production-eligible. UVL, IGDB and MobyGames scores fail
     * this gate by source, however they are flagged.
     */
    fun isScoreEligible(record: GemMergedProvenanceRecord): Boolean =
        record.score != null &&
            !record.withheld &&
            record.validated &&
            record.scoreSource in eligibleSources

    /** Projects a merged record to a surface entry, dropping any ineligible score entirely. */
    fun project(record: GemMergedProvenanceRecord): GemDiscoveryEntry =
        GemDiscoveryEntry(
            discIdentity = record.discIdentity,
            cartridgeId = record.cartridgeId,
            title = record.title,
            systemId = record.systemId,
            eligibleScore = if (isScoreEligible(record)) record.score else null,
            classification = record.classification,
            completeness = record.completeness,
            uvlIdentityMetadata = record.uvlIdentity,
        )
}

/**
 * Per-cartridge activity input for discovery, keyed by cartridgeId and shaped
 * to mirror B2-07 Player Activity's CartridgeActivity summary (sessions,
 * playMillis, lastPlayedAt, isFavorite). B2-07 lives on a sibling branch that
 * is not in this tree, so discovery consumes these input records and the
 * Player Activity service maps its summary onto them when the branches land
 * together.
 */
data class GemActivityInput(
    val cartridgeId: String,
    val title: String?,
    val sessions: Int,
    val playMillis: Long,
    val lastPlayedAt: Long,
    val isFavorite: Boolean,
)

data class GemDiscoverySection(
    val kind: Kind,
    val heading: String,
    val entries: List<GemDiscoveryEntry>,
) {
    enum class Kind { TOP_RATED, RECENTLY_PLAYED, BECAUSE_YOU_PLAYED }
}

data class GemDiscoverySurfaceModel(
    val sections: List<GemDiscoverySection>,
    val entries: List<GemDiscoveryEntry>,
)

object GemDiscoverySurface {
    /**
     * Deterministic ranking over eligible data only: eligible score first
     * (unrated entries never rank in a scored list), then completeness, then
     * title, then disc identity as the final stable tie-break. No source is
     * ever preferred over another beyond eligibility — in particular there is
     * no highest-score selection across sources: each game carries the one
     * score its merged record holds, or is unrated.
     */
    fun rankRated(entries: List<GemDiscoveryEntry>): List<GemDiscoveryEntry> =
        entries.filter { it.isRated }.sortedWith(
            compareByDescending<GemDiscoveryEntry> { it.eligibleScore }
                .thenByDescending { it.completeness }
                .thenBy { it.title }
                .thenBy { it.discIdentity },
        )

    /**
     * Builds the surface model. Sections:
     *  - Top Rated: ranked eligible scores only.
     *  - Recently Played: the player's own activity, newest first; a recently
     *    played game with no eligible score still appears, as UNRATED.
     *  - Because You Played X: other games sharing the most recently played
     *    game's classification — classification-based only.
     * Recommendations are a read-only projection: building this model never
     * mutates setup or settings (GEM-IQS-02: manual choice always wins).
     */
    fun build(
        records: List<GemMergedProvenanceRecord>,
        activity: List<GemActivityInput>,
        perSectionLimit: Int = 10,
    ): GemDiscoverySurfaceModel {
        val entries = records.map { GemDiscoveryEligibility.project(it) }
        val byCartridge = entries.filter { it.cartridgeId != null }.associateBy { it.cartridgeId }
        val sections = mutableListOf<GemDiscoverySection>()

        val topRated = rankRated(entries).take(perSectionLimit)
        if (topRated.isNotEmpty()) {
            sections += GemDiscoverySection(GemDiscoverySection.Kind.TOP_RATED, "Top Rated", topRated)
        }

        val recentActivity =
            activity.sortedWith(
                compareByDescending<GemActivityInput> { it.lastPlayedAt }.thenBy { it.cartridgeId },
            )
        val recentEntries = recentActivity.mapNotNull { byCartridge[it.cartridgeId] }.take(perSectionLimit)
        if (recentEntries.isNotEmpty()) {
            sections +=
                GemDiscoverySection(GemDiscoverySection.Kind.RECENTLY_PLAYED, "Recently Played", recentEntries)
        }

        val seed =
            recentActivity.firstNotNullOfOrNull { played ->
                byCartridge[played.cartridgeId]?.takeIf { it.classification != null }
            }
        if (seed != null) {
            val similar =
                rankRated(
                    entries.filter {
                        it.discIdentity != seed.discIdentity && it.classification == seed.classification
                    },
                ).take(perSectionLimit)
            if (similar.isNotEmpty()) {
                sections +=
                    GemDiscoverySection(
                        GemDiscoverySection.Kind.BECAUSE_YOU_PLAYED,
                        "Because You Played ${seed.title}",
                        similar,
                    )
            }
        }

        return GemDiscoverySurfaceModel(sections = sections, entries = entries)
    }
}
