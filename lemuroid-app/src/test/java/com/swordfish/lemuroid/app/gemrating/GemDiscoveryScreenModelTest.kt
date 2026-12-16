package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GemDiscoveryScreenModelTest {
    private fun record(
        title: String,
        score: Double?,
        source: GemScoreSource?,
        validated: Boolean = true,
        withheld: Boolean = false,
        uvlIdentity: String? = null,
        classification: String? = null,
    ) = GemMergedProvenanceRecord(
        discIdentity = "disc-$title",
        cartridgeId = "cart-$title",
        title = title,
        systemId = "psx",
        score = score,
        scoreSource = source,
        validated = validated,
        withheld = withheld,
        classification = classification,
        completeness = 0.9,
        uvlIdentity = uvlIdentity,
    )

    @Test
    fun eligibleScoreRendersAsRecorded() {
        val model = GemDiscoverySurface.build(listOf(record("Alpha", 8.5, GemScoreSource.WIKIDATA_CC0)), emptyList())
        val row =
            GemDiscoveryScreenPresentation
                .screenModel(model)
                .sections
                .single()
                .rows
                .single()
        assertEquals("8.5", row.scoreLabel)
        assertNull(row.badgeLabel)
    }

    @Test
    fun uvlOnlyRecordRendersUnratedWithBadgeAndNoScore() {
        val model =
            GemDiscoverySurface.build(
                listOf(record("Beta", 9.9, GemScoreSource.UVL, uvlIdentity = "uvl-123")),
                listOf(GemActivityInput("cart-Beta", "Beta", 1, 1000L, 500L, false)),
            )
        val recent =
            GemDiscoveryScreenPresentation
                .screenModel(model)
                .sections
                .first { it.heading == "Recently Played" }
        val row = recent.rows.single()
        assertEquals("Unrated", row.scoreLabel)
        assertEquals("UVL identity match", row.badgeLabel)
    }

    @Test
    fun ineligibleSourcesNeverRenderAScore() {
        val igdb = GemDiscoveryEligibility.project(record("Gamma", 7.0, GemScoreSource.IGDB))
        assertEquals("Unrated", GemDiscoveryScreenPresentation.scoreLabel(igdb))
        val withheld =
            GemDiscoveryEligibility.project(
                record("Delta", 7.0, GemScoreSource.WIKIDATA_CC0, withheld = true),
            )
        assertEquals("Unrated", GemDiscoveryScreenPresentation.scoreLabel(withheld))
        val unvalidated =
            GemDiscoveryEligibility.project(
                record("Epsilon", 7.0, GemScoreSource.WIKIDATA_CC0, validated = false),
            )
        assertEquals("Unrated", GemDiscoveryScreenPresentation.scoreLabel(unvalidated))
    }

    @Test
    fun sectionsKeepModelOrderAndCarryBasisLabels() {
        val model =
            GemDiscoverySurface.build(
                listOf(
                    record("Alpha", 8.5, GemScoreSource.WIKIDATA_CC0, classification = "RPG"),
                    record("Beta", 8.0, GemScoreSource.PERMITTED_CROSSWALK, classification = "RPG"),
                ),
                listOf(GemActivityInput("cart-Alpha", "Alpha", 3, 9000L, 700L, false)),
            )
        val screen = GemDiscoveryScreenPresentation.screenModel(model)
        assertEquals(
            listOf("Top Rated", "Recently Played", "Because You Played Alpha"),
            screen.sections.map { it.heading },
        )
        assertTrue(screen.sections[0].basisLabel.contains("measured evidence"))
        assertTrue(screen.sections[1].basisLabel.contains("your own play activity"))
        assertTrue(screen.sections[2].basisLabel.contains("Inferred"))
    }

    @Test
    fun emptyModelShowsTheTruthfulEmptyState() {
        val screen = GemDiscoveryScreenPresentation.screenModel(GemDiscoverySurface.build(emptyList(), emptyList()))
        assertTrue(screen.isEmpty)
        assertEquals(GemDiscoveryScreenPresentation.EMPTY_TEXT, screen.emptyText)
        assertNull(screen.firstUseNote)
    }
}
