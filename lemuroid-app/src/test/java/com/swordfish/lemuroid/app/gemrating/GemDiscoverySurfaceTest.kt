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
    ) = GemMergedProvenanceRecord(
        discIdentity = id,
        cartridgeId = cartridgeId,
        title = "Game $id",
        systemId = "ps2",
        score = score,
        scoreSource = source,
        validated = validated,
        withheld = withheld,
        classification = classification,
        completeness = completeness,
        uvlIdentity = uvlIdentity,
    )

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
