package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GemQualityOverlayTest {
    private val release = GemCataloguePackage.Release("r", "psx", "Title", "s", "record", "Action")
    private val candidate =
        GemQualityOverlay.Candidate(
            "r",
            "Title",
            "psx",
            "http://www.wikidata.org/entity/statement/Q1-a",
            "http://www.wikidata.org/entity/Q1",
            "Metacritic",
            80.0,
            "platform-qualified",
        )

    @Test
    fun specificEvidenceWinsWithoutAveragingAndConflictsStayUnknown() {
        val broad = candidate.copy(score = 99.0, scope = "work-aggregate", source = "OpenCritic")
        val result = GemQualityOverlay.select(listOf(candidate, broad), listOf(release))
        assertEquals(80.0, result.getValue("r").score100, 0.0)
        assertTrue(result.getValue("r").platformQualified)
        assertTrue(GemQualityOverlay.select(listOf(candidate, candidate.copy(score = 81.0)), listOf(release)).isEmpty())
    }

    @Test
    fun positiveBoostIsBoundedAndFadesWithActualPreferenceEvidence() {
        val prior = GemRatingRecommender.QualityPrior(100.0, true)
        assertEquals(0.10, prior.boost(0), 0.00001)
        assertTrue(prior.boost(30) < 0.01)
        assertEquals(0.05, GemRatingRecommender.QualityPrior(100.0, false).boost(0), 0.00001)
        assertEquals(0.0, GemRatingRecommender.QualityPrior(10.0, false).boost(0), 0.0)
    }

    @Test
    fun starterNeverRecommendsIneligibleOrExcludedCandidates() {
        val base = GemRatingRecommender.Game("r", "Title", "psx", eligibility = GemRatingRecommender.Eligibility.GAME)
        val rows =
            listOf(
                base,
                base.copy(releaseId = "excluded"),
                base.copy(releaseId = "non", eligibility = GemRatingRecommender.Eligibility.EXCLUDED),
            )
        val picks = GemRatingRecommender.starter(rows, setOf("r", "non"))
        assertEquals(listOf("r"), picks.map { it.game.releaseId })
        assertFalse(picks.single().wildcard)
    }

    @Test
    fun extendedSourcesRemainWorkPriorsAndDoNotOverridePlatformSpecificEvidence() {
        val criticDb = candidate.copy(source = "CriticDB", score = 90.0, scope = "work-aggregate")
        val kritikanstvo = candidate.copy(source = "Kritikanstvo", score = 90.0, scope = "work-aggregate")
        val result = GemQualityOverlay.select(listOf(criticDb, kritikanstvo), listOf(release))
        assertEquals(90.0, result.getValue("r").score100, 0.0)
        assertFalse(result.getValue("r").platformQualified)
        val specific = GemQualityOverlay.select(listOf(criticDb, candidate), listOf(release))
        assertEquals(80.0, specific.getValue("r").score100, 0.0)
        val conflicting = kritikanstvo.copy(score = 91.0)
        assertTrue(GemQualityOverlay.select(listOf(criticDb, conflicting), listOf(release)).isEmpty())
    }
}
