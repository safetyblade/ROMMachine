package com.swordfish.lemuroid.app.gemrating

// B2-12 GEM Discovery, aligned by B3-09 to Roxy's GEM-RANK-03 production
// rulings (5 Dec 2026): the eligibility filter is a five-gate contract applied
// at the EVIDENCE-RECORD level, in order —
//   Gate 01 source permission (CC0 or explicitly approved);
//   Gate 02 metric classification (critic / community / qualitative verdict);
//   Gate 03 identity validation (work, release, platform, edition);
//   Gate 04 conflict resolution (no unresolved contradictory evidence);
//   Gate 05 runtime selection (existing quality weighting + player
//     preference rules).
// Every gate returns its own verdict with a presentable reason, so a surface
// (B3-05g renders this service's decisions) can show exactly which gate
// excluded a record and why. A failed gate excludes the EVIDENCE, never the
// game: a game whose evidence all fails is UNRATED and remains discoverable.
// This file is a pure projection: it never mutates setup, preferences or any
// stored record, and it never invents a rating.
//
// Propagation (Roxy's corrective ruling): game-platform membership alone does
// NOT transfer an individual publication's review across platforms. A review
// issued for one platform does not apply to another platform's release; a
// magazine review whose platform is unknown is HELD at Gate 03; a review of a
// remake (or any specific edition) applies to that edition only. Aggregates
// keep work-level treatment, at reduced weighting in Gate 05.
//
// Metric classification consequences (Gate 02): community evidence (e.g.
// GameFAQs) is a separate dataset — it never enters critic aggregates and
// carries no ranking weight. Qualitative verdicts are qualitative only: a
// bomb glyph is never a numeric zero, and star glyphs are held — never
// surfaced as scores.
//
// Figures terminology (Roxy's controlling figures): 3,816 usable priors after
// runtime selection; 2,257 withheld score LINKS (not conflicts).
//
// Preserved from the shipped B2-12 filter: UVL scores are quarantined
// (identity/matching metadata only, never a score, rank or aggregate input);
// IGDB and MobyGames scores are excluded without permission; withheld records
// are excluded until resolved; no score is synthesised, estimated, borrowed
// or picked as the highest across sources. GEM-RANK-03A (CC0 Wikidata
// reconciliation, Roxy's lane) records arrive as source WIKIDATA_CC0 and pass
// Gate 01 as CC0 the moment they land.

/** Where a merged record's score came from, in Roxy's production-boundary terms. */
enum class GemScoreSource {
    /** Validated CC0 Wikidata-derived data (GEM-RANK-03A). CC0 at Gate 01 once validated. */
    WIKIDATA_CC0,

    /** A crosswalk source whose licence permits product use. Approved at Gate 01 once validated. */
    PERMITTED_CROSSWALK,

    /** A validated classification-derived signal (GEM-CLASS-01). Approved at Gate 01 once validated. */
    VALIDATED_CLASSIFICATION,

    /** UVL: quarantined. Identity/matching metadata only (GEM-RANK-03B); scores NEVER eligible. */
    UVL,

    /** IGDB: no permission. Scores are never product-eligible unless explicitly approved. */
    IGDB,

    /** MobyGames: no permission. Scores are never product-eligible unless explicitly approved. */
    MOBYGAMES,

    /** Anything else: eligible at Gate 01 only when explicitly approved (e.g. an approved issuer). */
    OTHER,
}

/** Gate 02 metric classification: what kind of evidence a record carries. */
enum class GemEvidenceMetric {
    /** A critic publication's numeric score. The only metric that feeds critic aggregates/ranking. */
    CRITIC,

    /** Community evidence (e.g. GameFAQs). Separate dataset; never in critic aggregates, no weight. */
    COMMUNITY,

    /** A qualitative verdict (e.g. a glyph). Qualitative only; never converted to a numeric score. */
    QUALITATIVE_VERDICT,
}

/** The glyph a qualitative record carries, where the source expresses verdicts as glyphs. */
enum class GemGlyphKind {
    /** Star glyphs are HELD at Gate 02: never surfaced as scores (Roxy R1, Gen4). */
    STAR,

    /** Bomb glyphs are qualitative-only verdicts: never a numeric zero (Roxy R1, Gen4). */
    BOMB,
}

/**
 * The scope an evidence record was issued at — decides Gate 03 propagation.
 * An individual publication's review is platform- or edition-scoped and does
 * not travel; only aggregates hold work-level scope.
 */
enum class GemEvidenceScope {
    /** A publication's review of a specific platform release. That platform only. */
    PLATFORM_RELEASE,

    /** A review of one specific edition (e.g. a remake). That edition only. */
    EDITION,

    /** Aggregate evidence about the work as a whole. Work-level; reduced weighting at Gate 05. */
    WORK_AGGREGATE,

    /** The platform the review covers is unknown (e.g. a magazine review). HELD at Gate 03. */
    UNKNOWN_PLATFORM,
}

/** The five eligibility gates, in contract order. */
enum class GemEligibilityGate {
    SOURCE_PERMISSION,
    METRIC_CLASSIFICATION,
    IDENTITY_VALIDATION,
    CONFLICT_RESOLUTION,
    RUNTIME_SELECTION,
}

/**
 * One gate's verdict on one record. [reason] is presentable: surfaces show it
 * verbatim as the explanation for an exclusion (or the basis for a pass).
 */
data class GemGateVerdict(
    val gate: GemEligibilityGate,
    val passed: Boolean,
    val reason: String,
)

/**
 * The full eligibility decision for one evidence record: every gate's verdict
 * in contract order (each independently inspectable), the score Gate 05
 * selected for runtime (null when any gate failed — the evidence is excluded,
 * the game is not), and the ranking weight Gate 05 applied.
 */
data class GemEligibilityDecision(
    val verdicts: List<GemGateVerdict>,
    val eligibleScore: Double?,
    val rankingWeight: Double,
) {
    val isEligible: Boolean get() = eligibleScore != null

    /** The first gate that excluded this record, or null when it is eligible. */
    val firstFailure: GemGateVerdict? get() = verdicts.firstOrNull { !it.passed }

    fun verdict(gate: GemEligibilityGate): GemGateVerdict = verdicts.first { it.gate == gate }
}

/**
 * One merged provenance record as discovery consumes it: the score a source
 * contributed, the provenance of that score, and the GEM-RANK-03C state.
 * [uvlIdentity] is UVL identity/matching metadata (GEM-RANK-03B); it may pass
 * through to surfaces flagged as metadata only and never carries a score.
 *
 * B3-09 alignment fields (all defaulted, so records built the B2-12 way keep
 * their shipped behaviour): [metric] classifies the evidence for Gate 02;
 * [glyphKind] marks glyph verdicts; [explicitlyApproved] is Gate 01's
 * explicit-approval signal for sources outside the built-in CC0/approved set;
 * [identityValidated] is Gate 03's identity check (work, release, platform,
 * edition) alongside the shipped [validated] flag; [scope],
 * [issuedForPlatformId] and [issuedForEditionId] state what the evidence was
 * issued for, and [editionId] states which edition this record's game is, so
 * Gate 03 can refuse cross-platform and cross-edition propagation.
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
    val metric: GemEvidenceMetric = GemEvidenceMetric.CRITIC,
    val glyphKind: GemGlyphKind? = null,
    val explicitlyApproved: Boolean = false,
    val identityValidated: Boolean = true,
    val scope: GemEvidenceScope = GemEvidenceScope.PLATFORM_RELEASE,
    val issuedForPlatformId: String? = null,
    val issuedForEditionId: String? = null,
    val editionId: String? = null,
)

/**
 * A game as a discovery surface may show it. [eligibleScore] is the ONLY score
 * a surface may display or rank by; null means UNRATED. [rankingWeight] is the
 * Gate 05 weight applied to that score for ranking (work-level aggregates are
 * weighted down). [gateVerdicts] and [exclusionReason] carry the service's
 * decision so a surface can present WHY a game is unrated. [uvlIdentityMetadata]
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
    val rankingWeight: Double = 1.0,
    val gateVerdicts: List<GemGateVerdict> = emptyList(),
    val exclusionReason: String? = null,
) {
    val isRated: Boolean get() = eligibleScore != null

    /** The score as ranking sees it: the eligible score at its Gate 05 weight. Null when unrated. */
    val weightedScore: Double? get() = eligibleScore?.let { it * rankingWeight }
}

/** Roxy's five-gate eligibility contract, enforced for every surface. */
object GemDiscoveryEligibility {
    /** Gate 05 weight for work-level aggregate evidence (Roxy: aggregates at reduced weighting). */
    const val WORK_AGGREGATE_RANKING_WEIGHT: Double = 0.5

    private val cc0Sources = setOf(GemScoreSource.WIKIDATA_CC0)

    private val approvedSources =
        setOf(
            GemScoreSource.WIKIDATA_CC0,
            GemScoreSource.PERMITTED_CROSSWALK,
            GemScoreSource.VALIDATED_CLASSIFICATION,
        )

    /** Evaluates all five gates, in contract order, each on its own criteria. */
    fun evaluate(record: GemMergedProvenanceRecord): GemEligibilityDecision {
        val verdicts =
            listOf(
                gate01SourcePermission(record),
                gate02MetricClassification(record),
                gate03IdentityValidation(record),
                gate04ConflictResolution(record),
                gate05RuntimeSelection(record),
            )
        val eligible = verdicts.all { it.passed }
        return GemEligibilityDecision(
            verdicts = verdicts,
            eligibleScore = if (eligible) record.score else null,
            rankingWeight = rankingWeight(record),
        )
    }

    /**
     * Gate 01 — source permission: CC0 or explicitly approved. UVL is
     * quarantined absolutely (identity metadata only). IGDB and MobyGames
     * hold no permission; any other source passes only on explicit approval.
     */
    private fun gate01SourcePermission(record: GemMergedProvenanceRecord): GemGateVerdict {
        val gate = GemEligibilityGate.SOURCE_PERMISSION
        return when {
            record.scoreSource == GemScoreSource.UVL ->
                GemGateVerdict(
                    gate,
                    false,
                    "UVL is quarantined: identity metadata only, scores are never product-eligible",
                )
            record.scoreSource in cc0Sources ->
                GemGateVerdict(gate, true, "CC0 source (Wikidata, GEM-RANK-03A)")
            record.scoreSource in approvedSources ->
                GemGateVerdict(gate, true, "Explicitly approved source")
            record.explicitlyApproved ->
                GemGateVerdict(gate, true, "Explicitly approved issuer")
            record.scoreSource == GemScoreSource.IGDB || record.scoreSource == GemScoreSource.MOBYGAMES ->
                GemGateVerdict(gate, false, "No source permission (IGDB/MobyGames are excluded without permission)")
            else ->
                GemGateVerdict(gate, false, "Source is neither CC0 nor explicitly approved")
        }
    }

    /**
     * Gate 02 — metric classification. Only critic evidence can feed critic
     * aggregates and ranking. Community evidence stays a separate dataset.
     * Qualitative verdicts are qualitative only: bomb glyphs are never a
     * numeric zero, and star glyphs are held — never surfaced as scores.
     */
    private fun gate02MetricClassification(record: GemMergedProvenanceRecord): GemGateVerdict {
        val gate = GemEligibilityGate.METRIC_CLASSIFICATION
        return when {
            record.glyphKind == GemGlyphKind.STAR ->
                GemGateVerdict(gate, false, "Star glyph held: not surfaced as a score")
            record.glyphKind == GemGlyphKind.BOMB ->
                GemGateVerdict(gate, false, "Qualitative verdict (bomb glyph): qualitative only, never a numeric zero")
            record.metric == GemEvidenceMetric.COMMUNITY ->
                GemGateVerdict(
                    gate,
                    false,
                    "Community evidence: separate dataset, never enters critic aggregates or ranking weight",
                )
            record.metric == GemEvidenceMetric.QUALITATIVE_VERDICT ->
                GemGateVerdict(gate, false, "Qualitative verdict: qualitative only, never converted to a numeric score")
            else ->
                GemGateVerdict(gate, true, "Critic evidence")
        }
    }

    /**
     * Gate 03 — identity validation (work, release, platform, edition) plus
     * Roxy's propagation rules: an individual publication's review does not
     * propagate across platforms on game-platform membership alone; a review
     * whose platform is unknown is held; an edition-scoped review applies to
     * that edition only. Work-level aggregates are exempt from the platform
     * and edition scope checks (Gate 05 weights them down instead).
     */
    private fun gate03IdentityValidation(record: GemMergedProvenanceRecord): GemGateVerdict {
        val gate = GemEligibilityGate.IDENTITY_VALIDATION
        return when {
            !record.validated || !record.identityValidated ->
                GemGateVerdict(gate, false, "Identity not validated (work, release, platform, edition)")
            record.scope == GemEvidenceScope.UNKNOWN_PLATFORM ->
                GemGateVerdict(gate, false, "Held: the platform this review covers is unknown")
            record.scope != GemEvidenceScope.WORK_AGGREGATE &&
                record.issuedForPlatformId != null &&
                record.issuedForPlatformId != record.systemId ->
                GemGateVerdict(
                    gate,
                    false,
                    "Cross-platform propagation refused: review issued for ${record.issuedForPlatformId}, " +
                        "this record is ${record.systemId}",
                )
            record.scope != GemEvidenceScope.WORK_AGGREGATE &&
                record.issuedForEditionId != null &&
                record.issuedForEditionId != record.editionId ->
                GemGateVerdict(
                    gate,
                    false,
                    "Edition-scoped evidence: review covers edition ${record.issuedForEditionId}, " +
                        "this record is edition ${record.editionId ?: "unknown"}",
                )
            else ->
                GemGateVerdict(gate, true, "Identity validated at ${record.scope.name.lowercase()} scope")
        }
    }

    /**
     * Gate 04 — conflict resolution: no unresolved contradictory evidence.
     * A withheld record (one of the withheld score links, GEM-RANK-03C) is
     * excluded until its conflict is resolved; resolution arrives per record.
     */
    private fun gate04ConflictResolution(record: GemMergedProvenanceRecord): GemGateVerdict {
        val gate = GemEligibilityGate.CONFLICT_RESOLUTION
        return if (record.withheld) {
            GemGateVerdict(gate, false, "Unresolved contradictory evidence: withheld score link (GEM-RANK-03C)")
        } else {
            GemGateVerdict(gate, true, "No unresolved contradictory evidence")
        }
    }

    /**
     * Gate 05 — runtime selection: the existing quality weighting (work-level
     * aggregates at reduced weight) plus player preference rules (selection is
     * a read-only projection; manual choice always wins, GEM-IQS-02). A record
     * is selected only when Gates 01–04 all passed and a numeric critic score
     * exists to select.
     */
    private fun gate05RuntimeSelection(record: GemMergedProvenanceRecord): GemGateVerdict {
        val gate = GemEligibilityGate.RUNTIME_SELECTION
        val earlier =
            listOf(
                gate01SourcePermission(record),
                gate02MetricClassification(record),
                gate03IdentityValidation(record),
                gate04ConflictResolution(record),
            )
        val firstFailure = earlier.firstOrNull { !it.passed }
        return when {
            firstFailure != null ->
                GemGateVerdict(gate, false, "Not selected for runtime: excluded at ${firstFailure.gate.name}")
            record.score == null ->
                GemGateVerdict(gate, false, "Not selected for runtime: no numeric score to select")
            record.scope == GemEvidenceScope.WORK_AGGREGATE ->
                GemGateVerdict(
                    gate,
                    true,
                    "Selected at reduced weighting ($WORK_AGGREGATE_RANKING_WEIGHT) as work-level aggregate evidence",
                )
            else ->
                GemGateVerdict(gate, true, "Selected for runtime at full weighting")
        }
    }

    private fun rankingWeight(record: GemMergedProvenanceRecord): Double =
        if (record.scope == GemEvidenceScope.WORK_AGGREGATE) WORK_AGGREGATE_RANKING_WEIGHT else 1.0

    /**
     * A record may contribute its score to a surfaced/ranked output ONLY when
     * all five gates pass. Kept from the shipped filter; now defined as the
     * conjunction of the five gate verdicts.
     */
    fun isScoreEligible(record: GemMergedProvenanceRecord): Boolean = evaluate(record).isEligible

    /**
     * Projects a merged record to a surface entry. An ineligible record's
     * score is dropped entirely — the game stays discoverable as UNRATED, and
     * the entry carries the gate verdicts and the first exclusion reason so a
     * surface can present the service's decision.
     */
    fun project(record: GemMergedProvenanceRecord): GemDiscoveryEntry {
        val decision = evaluate(record)
        return GemDiscoveryEntry(
            discIdentity = record.discIdentity,
            cartridgeId = record.cartridgeId,
            title = record.title,
            systemId = record.systemId,
            eligibleScore = decision.eligibleScore,
            classification = record.classification,
            completeness = record.completeness,
            uvlIdentityMetadata = record.uvlIdentity,
            rankingWeight = decision.rankingWeight,
            gateVerdicts = decision.verdicts,
            exclusionReason =
                decision.firstFailure?.let { "Excluded at ${it.gate.name}: ${it.reason}" },
        )
    }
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
     * Deterministic ranking over eligible data only: Gate 05 weighted score
     * first (unrated entries never rank in a scored list; work-level
     * aggregates rank at their reduced weight), then completeness, then
     * title, then disc identity as the final stable tie-break. No source is
     * ever preferred over another beyond the five gates — in particular there
     * is no highest-score selection across sources: each game carries the one
     * score its merged record holds, or is unrated.
     */
    fun rankRated(entries: List<GemDiscoveryEntry>): List<GemDiscoveryEntry> =
        entries.filter { it.isRated }.sortedWith(
            compareByDescending<GemDiscoveryEntry> { it.weightedScore }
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
