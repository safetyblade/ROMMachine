package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GemDiscoverySurfaceTest {
    private fun record(
        id: String,
        score: Double?,
        source: GemScoreSource?,
        validated: Boolean = true,
        withheld: Boolean = false,
        classification: String? = null,
        completeness: Double = 0.5,
        cartridgeId: String? = "cart-$id",
        uvlIdentity: String? = null,
        metric: GemEvidenceMetric = GemEvidenceMetric.CRITIC,
        glyphKind: GemGlyphKind? = null,
        explicitlyApproved: Boolean = false,
        identityValidated: Boolean = true,
        scope: GemEvidenceScope = GemEvidenceScope.PLATFORM_RELEASE,
        issuedForPlatformId: String? = null,
        issuedForEditionId: String? = null,
        editionId: String? = null,
        systemId: String = "ps2",
    ) = GemMergedProvenanceRecord(
        discIdentity = id,
        cartridgeId = cartridgeId,
        title = "Game $id",
        systemId = systemId,
        score = score,
        scoreSource = source,
        validated = validated,
        withheld = withheld,
        classification = classification,
        completeness = completeness,
        uvlIdentity = uvlIdentity,
        metric = metric,
        glyphKind = glyphKind,
        explicitlyApproved = explicitlyApproved,
        identityValidated = identityValidated,
        scope = scope,
        issuedForPlatformId = issuedForPlatformId,
        issuedForEditionId = issuedForEditionId,
        editionId = editionId,
    )

    private fun GemMergedProvenanceRecord.decision() = GemDiscoveryEligibility.evaluate(this)

    private fun GemMergedProvenanceRecord.failsAt(gate: GemEligibilityGate) =
        !GemDiscoveryEligibility.evaluate(this).verdict(gate).passed

    @Test
    fun validatedWikidataScoreIsEligible() {
        val entry =
            GemDiscoveryEligibility.project(record("a", 8.5, GemScoreSource.WIKIDATA_CC0))
        assertTrue(entry.isRated)
        assertEquals(8.5, entry.eligibleScore!!, 0.0)
    }

    @Test
    fun uvlScoreIsExcludedButIdentityMetadataPassesThrough() {
        val entry =
            GemDiscoveryEligibility.project(
                record("a", 9.9, GemScoreSource.UVL, uvlIdentity = "uvl:12345"),
            )
        assertFalse(entry.isRated)
        assertNull(entry.eligibleScore)
        assertEquals("uvl:12345", entry.uvlIdentityMetadata)
    }

    @Test
    fun igdbAndMobyGamesScoresAreExcluded() {
        assertFalse(
            GemDiscoveryEligibility.isScoreEligible(record("a", 9.0, GemScoreSource.IGDB)),
        )
        assertFalse(
            GemDiscoveryEligibility.isScoreEligible(record("b", 9.0, GemScoreSource.MOBYGAMES)),
        )
    }

    @Test
    fun withheldConflictedRecordIsExcludedUntilResolved() {
        assertFalse(
            GemDiscoveryEligibility.isScoreEligible(
                record("a", 9.0, GemScoreSource.WIKIDATA_CC0, withheld = true),
            ),
        )
    }

    @Test
    fun unvalidatedRecordIsExcluded() {
        assertFalse(
            GemDiscoveryEligibility.isScoreEligible(
                record("a", 9.0, GemScoreSource.PERMITTED_CROSSWALK, validated = false),
            ),
        )
    }

    @Test
    fun gameWithNoEligibleScoreIsUnratedNeverSynthesised() {
        val surface =
            GemDiscoverySurface.build(
                listOf(record("a", null, null), record("b", 7.0, GemScoreSource.UVL)),
                emptyList(),
            )
        assertTrue(surface.entries.all { !it.isRated })
        assertTrue(surface.sections.none { it.kind == GemDiscoverySection.Kind.TOP_RATED })
    }

    @Test
    fun rankingIsDeterministicByScoreCompletenessThenTitle() {
        val records =
            listOf(
                record("b", 8.0, GemScoreSource.WIKIDATA_CC0, completeness = 0.9),
                record("a", 8.0, GemScoreSource.WIKIDATA_CC0, completeness = 0.9),
                record("c", 8.0, GemScoreSource.WIKIDATA_CC0, completeness = 0.4),
                record("d", 9.0, GemScoreSource.WIKIDATA_CC0, completeness = 0.1),
            )
        val ranked = GemDiscoverySurface.rankRated(records.map { GemDiscoveryEligibility.project(it) })
        assertEquals(listOf("d", "a", "b", "c"), ranked.map { it.discIdentity })
        val again = GemDiscoverySurface.rankRated(records.reversed().map { GemDiscoveryEligibility.project(it) })
        assertEquals(ranked.map { it.discIdentity }, again.map { it.discIdentity })
    }

    @Test
    fun sectionsBuildFromEligibleScoresActivityAndSharedClassification() {
        val records =
            listOf(
                record("seed", 6.0, GemScoreSource.WIKIDATA_CC0, classification = "RPG"),
                record("peer", 9.0, GemScoreSource.WIKIDATA_CC0, classification = "RPG"),
                record("other", 9.5, GemScoreSource.WIKIDATA_CC0, classification = "Racing"),
            )
        val activity =
            listOf(GemActivityInput("cart-seed", "Game seed", 3, 60_000L, 500L, false))
        val surface = GemDiscoverySurface.build(records, activity)
        val kinds = surface.sections.map { it.kind }
        assertEquals(
            listOf(
                GemDiscoverySection.Kind.TOP_RATED,
                GemDiscoverySection.Kind.RECENTLY_PLAYED,
                GemDiscoverySection.Kind.BECAUSE_YOU_PLAYED,
            ),
            kinds,
        )
        val because = surface.sections.last()
        assertEquals("Because You Played Game seed", because.heading)
        assertEquals(listOf("peer"), because.entries.map { it.discIdentity })
    }

    // B3-09: Roxy's five-gate contract — one negative test per gate, plus the
    // propagation and metric-classification consequences.

    @Test
    fun gate01FailsForUnapprovedSourceAndNamesTheGate() {
        val rec = record("a", 9.0, GemScoreSource.OTHER)
        assertTrue(rec.failsAt(GemEligibilityGate.SOURCE_PERMISSION))
        assertFalse(rec.decision().isEligible)
        val entry = GemDiscoveryEligibility.project(rec)
        assertFalse(entry.isRated)
        assertTrue(entry.exclusionReason!!.contains("SOURCE_PERMISSION"))
        assertEquals(5, entry.gateVerdicts.size)
    }

    @Test
    fun gate01PassesForExplicitlyApprovedIssuer() {
        val rec = record("a", 88.0, GemScoreSource.OTHER, explicitlyApproved = true)
        assertTrue(rec.decision().verdict(GemEligibilityGate.SOURCE_PERMISSION).passed)
        assertTrue(rec.decision().isEligible)
    }

    @Test
    fun gate01QuarantinesUvlEvenWhenFlaggedApproved() {
        val rec = record("a", 9.9, GemScoreSource.UVL, explicitlyApproved = true, uvlIdentity = "uvl:1")
        assertTrue(rec.failsAt(GemEligibilityGate.SOURCE_PERMISSION))
        assertFalse(rec.decision().isEligible)
    }

    @Test
    fun gate02ExcludesCommunityEvidenceFromCriticRanking() {
        val community =
            record("faq", 9.5, GemScoreSource.PERMITTED_CROSSWALK, metric = GemEvidenceMetric.COMMUNITY)
        assertTrue(community.failsAt(GemEligibilityGate.METRIC_CLASSIFICATION))
        val critic = record("critic", 7.0, GemScoreSource.WIKIDATA_CC0)
        val surface = GemDiscoverySurface.build(listOf(community, critic), emptyList())
        val topRated = surface.sections.single { it.kind == GemDiscoverySection.Kind.TOP_RATED }
        assertEquals(listOf("critic"), topRated.entries.map { it.discIdentity })
        val communityEntry = surface.entries.single { it.discIdentity == "faq" }
        assertFalse(communityEntry.isRated)
        assertTrue(communityEntry.exclusionReason!!.contains("METRIC_CLASSIFICATION"))
    }

    @Test
    fun gate02BombGlyphIsQualitativeOnlyNeverNumericZero() {
        val bomb =
            record(
                "a",
                0.0,
                GemScoreSource.OTHER,
                explicitlyApproved = true,
                metric = GemEvidenceMetric.QUALITATIVE_VERDICT,
                glyphKind = GemGlyphKind.BOMB,
            )
        assertTrue(bomb.failsAt(GemEligibilityGate.METRIC_CLASSIFICATION))
        val entry = GemDiscoveryEligibility.project(bomb)
        assertNull(entry.eligibleScore)
        assertFalse(entry.isRated)
    }

    @Test
    fun gate02StarGlyphIsHeldNotSurfacedAsScore() {
        val star =
            record(
                "a",
                4.0,
                GemScoreSource.OTHER,
                explicitlyApproved = true,
                metric = GemEvidenceMetric.QUALITATIVE_VERDICT,
                glyphKind = GemGlyphKind.STAR,
            )
        assertTrue(star.failsAt(GemEligibilityGate.METRIC_CLASSIFICATION))
        assertNull(GemDiscoveryEligibility.project(star).eligibleScore)
    }

    @Test
    fun gate03RefusesCrossPlatformPropagation() {
        val pcReviewOnConsole =
            record("a", 9.0, GemScoreSource.PERMITTED_CROSSWALK, issuedForPlatformId = "pc", systemId = "ps2")
        assertTrue(pcReviewOnConsole.failsAt(GemEligibilityGate.IDENTITY_VALIDATION))
        assertFalse(pcReviewOnConsole.decision().isEligible)
        val samePlatform =
            record("a", 9.0, GemScoreSource.PERMITTED_CROSSWALK, issuedForPlatformId = "ps2", systemId = "ps2")
        assertTrue(samePlatform.decision().isEligible)
    }

    @Test
    fun gate03HoldsUnknownPlatformMagazineReview() {
        val magazine =
            record("a", 9.0, GemScoreSource.PERMITTED_CROSSWALK, scope = GemEvidenceScope.UNKNOWN_PLATFORM)
        assertTrue(magazine.failsAt(GemEligibilityGate.IDENTITY_VALIDATION))
        assertFalse(magazine.decision().isEligible)
    }

    @Test
    fun gate03ScopesRemakeReviewToThatEditionOnly() {
        val remakeOnOriginal =
            record(
                "a",
                9.0,
                GemScoreSource.PERMITTED_CROSSWALK,
                scope = GemEvidenceScope.EDITION,
                issuedForEditionId = "remake-2024",
                editionId = "original-1998",
            )
        assertTrue(remakeOnOriginal.failsAt(GemEligibilityGate.IDENTITY_VALIDATION))
        val remakeOnRemake =
            record(
                "a",
                9.0,
                GemScoreSource.PERMITTED_CROSSWALK,
                scope = GemEvidenceScope.EDITION,
                issuedForEditionId = "remake-2024",
                editionId = "remake-2024",
            )
        assertTrue(remakeOnRemake.decision().isEligible)
    }

    @Test
    fun gate03FailsWhenIdentityNotValidated() {
        val rec = record("a", 9.0, GemScoreSource.WIKIDATA_CC0, identityValidated = false)
        assertTrue(rec.failsAt(GemEligibilityGate.IDENTITY_VALIDATION))
        assertFalse(rec.decision().isEligible)
    }

    @Test
    fun gate04FailsForWithheldScoreLink() {
        val rec = record("a", 9.0, GemScoreSource.WIKIDATA_CC0, withheld = true)
        assertTrue(rec.failsAt(GemEligibilityGate.CONFLICT_RESOLUTION))
        assertEquals(
            GemEligibilityGate.CONFLICT_RESOLUTION,
            rec.decision().firstFailure!!.gate,
        )
    }

    @Test
    fun gate05FailsWhenNoScoreExistsToSelect() {
        val rec = record("a", null, GemScoreSource.WIKIDATA_CC0)
        assertTrue(rec.failsAt(GemEligibilityGate.RUNTIME_SELECTION))
        assertFalse(rec.decision().isEligible)
    }

    @Test
    fun workAggregateKeepsWorkLevelTreatmentAtReducedWeighting() {
        val aggregate =
            record(
                "agg",
                9.0,
                GemScoreSource.WIKIDATA_CC0,
                scope = GemEvidenceScope.WORK_AGGREGATE,
                issuedForPlatformId = "pc",
                systemId = "ps2",
            )
        val decision = aggregate.decision()
        assertTrue(decision.isEligible)
        assertEquals(GemDiscoveryEligibility.WORK_AGGREGATE_RANKING_WEIGHT, decision.rankingWeight, 0.0)
        val platformReview = record("plat", 6.0, GemScoreSource.WIKIDATA_CC0, completeness = 0.9)
        val ranked =
            GemDiscoverySurface.rankRated(
                listOf(aggregate, platformReview).map { GemDiscoveryEligibility.project(it) },
            )
        // 9.0 at weight 0.5 ranks as 4.5, below the platform review's 6.0 at full weight.
        assertEquals(listOf("plat", "agg"), ranked.map { it.discIdentity })
    }

    @Test
    fun failedGateExcludesEvidenceNeverTheGame() {
        val held = record("held", 9.9, GemScoreSource.UVL, uvlIdentity = "uvl:9")
        val surface = GemDiscoverySurface.build(listOf(held), emptyList())
        assertEquals(1, surface.entries.size)
        assertFalse(surface.entries.single().isRated)
        assertTrue(
            surface.entries
                .single()
                .exclusionReason!!
                .contains("SOURCE_PERMISSION"),
        )
    }

    @Test
    fun recentlyPlayedIncludesUnratedGames() {
        val records = listOf(record("a", 9.9, GemScoreSource.IGDB))
        val activity = listOf(GemActivityInput("cart-a", "Game a", 1, 1_000L, 10L, true))
        val surface = GemDiscoverySurface.build(records, activity)
        val recent = surface.sections.single { it.kind == GemDiscoverySection.Kind.RECENTLY_PLAYED }
        assertEquals(1, recent.entries.size)
        assertFalse(recent.entries.single().isRated)
    }
}
