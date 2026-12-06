package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest

/**
 * B3-11: the RANK-03-FINAL record adapter. Fixtures are a miniature package
 * built from Roxy's ruling examples (Gen4 numeric % and glyphs, Jeuxvideo
 * /20 under the R2 x5 rule, a GameFAQs community row, a held and a resolved
 * conflict key, a PC review, a remake-edition review) — never production
 * data. The fixture manifest carries real SHA-256 checksums of the fixture
 * contents, so the verification path is exercised honestly.
 */
class GemEvidencePackageTest {
    private val knownReleases =
        setOf(
            "TS:fix-gen4" to "md",
            "TS:fix-gen4-star" to "snes",
            "TS:fix-gen4-bomb" to "gb",
            "TS:fix-jv" to "ps2",
            "TS:fix-jv-gp" to "ps2",
            "TS:fix-agg" to "ps2",
            "TS:fix-held" to "ps3",
            "TS:fix-resolved" to "ps3",
            "TS:fix-pc" to "pc",
            "TS:fix-remake" to "ps2",
            "TS:fix-blog" to "ps2",
            "TS:fix-uvl" to "ps2",
            "TS:fix-nostmt" to "ps2",
        )

    private val identityIndex =
        GemReleaseIdentityIndex { releaseId, systemId ->
            (releaseId to systemId) in knownReleases
        }

    private fun load(files: Map<String, ByteArray>): GemEvidenceLoadResult =
        GemEvidencePackageAdapter.load(GemEvidencePackageSource { name -> files[name] }, identityIndex)

    private fun GemEvidenceLoadResult.adapted(releaseId: String): GemAdaptedEvidence =
        evidence.single { it.record.discIdentity == releaseId }

    private fun GemMergedProvenanceRecord.firstFailureGate(): GemEligibilityGate? =
        GemDiscoveryEligibility.evaluate(this).firstFailure?.gate

    @Test
    fun loadsFixturePackageWhole() {
        val result = load(fixturePackage())
        assertEquals("fixture-1", result.packageVersion)
        assertEquals(14, result.evidence.size)
        assertEquals(14, result.records.size)
        assertEquals(1, result.community.size)
    }

    @Test
    fun gate01FieldsPopulatedForRegisteredCc0Issuer() {
        val gen4 = load(fixturePackage()).adapted("TS:fix-gen4")
        assertEquals(GemScoreSource.WIKIDATA_CC0, gen4.record.scoreSource)
        assertTrue(gen4.record.explicitlyApproved)
        assertTrue(GemDiscoveryEligibility.isScoreEligible(gen4.record))
        assertEquals(93.0, gen4.record.score!!, 0.0)
    }

    @Test
    fun gate01UnprovenForUnregisteredIssuer() {
        val blog = load(fixturePackage()).adapted("TS:fix-blog").record
        assertEquals(GemScoreSource.OTHER, blog.scoreSource)
        assertFalse(blog.explicitlyApproved)
        assertEquals(GemEligibilityGate.SOURCE_PERMISSION, blog.firstFailureGate())
    }

    @Test
    fun gate01UvlRowIsQuarantined() {
        val uvl = load(fixturePackage()).adapted("TS:fix-uvl").record
        assertEquals(GemScoreSource.UVL, uvl.scoreSource)
        assertEquals(GemEligibilityGate.SOURCE_PERMISSION, uvl.firstFailureGate())
    }

    @Test
    fun gate02GlyphRowsAreQualitativeWithSuppressedScores() {
        val result = load(fixturePackage())
        val star = result.adapted("TS:fix-gen4-star").record
        assertEquals(GemEvidenceMetric.QUALITATIVE_VERDICT, star.metric)
        assertEquals(GemGlyphKind.STAR, star.glyphKind)
        assertNull(star.score)
        assertEquals(GemEligibilityGate.METRIC_CLASSIFICATION, star.firstFailureGate())
        val bomb = result.adapted("TS:fix-gen4-bomb").record
        assertEquals(GemGlyphKind.BOMB, bomb.glyphKind)
        // The fixture bomb row carries score100 "0": the adapter suppresses
        // it — a bomb glyph is never a numeric zero (Roxy R1).
        assertNull(bomb.score)
        assertNull(GemDiscoveryEligibility.project(bomb).eligibleScore)
        assertEquals(GemEligibilityGate.METRIC_CLASSIFICATION, bomb.firstFailureGate())
    }

    @Test
    fun gate03PlatformQualifiedPublicationIsScopedToItsRelease() {
        val jv = load(fixturePackage()).adapted("TS:fix-jv").record
        assertEquals(GemEvidenceScope.PLATFORM_RELEASE, jv.scope)
        assertEquals("ps2", jv.issuedForPlatformId)
        assertEquals("TS:fix-jv", jv.issuedForEditionId)
        assertEquals("TS:fix-jv", jv.editionId)
        assertTrue(jv.identityValidated)
        assertTrue(GemDiscoveryEligibility.isScoreEligible(jv))
    }

    @Test
    fun gate03GamePlatformOnlyPublicationIsHeld() {
        val held = load(fixturePackage()).adapted("TS:fix-jv-gp").record
        assertEquals(GemEvidenceScope.UNKNOWN_PLATFORM, held.scope)
        assertEquals(GemEligibilityGate.IDENTITY_VALIDATION, held.firstFailureGate())
    }

    @Test
    fun gate03AggregatorIsWorkAggregateAtReducedWeight() {
        val aggregate = load(fixturePackage()).adapted("TS:fix-agg").record
        assertEquals(GemEvidenceScope.WORK_AGGREGATE, aggregate.scope)
        val decision = GemDiscoveryEligibility.evaluate(aggregate)
        assertTrue(decision.isEligible)
        assertEquals(GemDiscoveryEligibility.WORK_AGGREGATE_RANKING_WEIGHT, decision.rankingWeight, 0.0)
    }

    @Test
    fun gate03UnindexedReleaseArrivesUnproven() {
        val unknown = load(fixturePackage()).adapted("TS:fix-unknown").record
        assertFalse(unknown.identityValidated)
        assertEquals(GemEligibilityGate.IDENTITY_VALIDATION, unknown.firstFailureGate())
    }

    @Test
    fun gate03MissingStatementFailsValidation() {
        val noStatement = load(fixturePackage()).adapted("TS:fix-nostmt").record
        assertFalse(noStatement.validated)
        assertEquals(GemEligibilityGate.IDENTITY_VALIDATION, noStatement.firstFailureGate())
    }

    @Test
    fun gate04HeldConflictKeyWithholdsAndResolvedDoesNot() {
        val result = load(fixturePackage())
        val held = result.adapted("TS:fix-held").record
        assertTrue(held.withheld)
        assertEquals(GemEligibilityGate.CONFLICT_RESOLUTION, held.firstFailureGate())
        val resolved = result.adapted("TS:fix-resolved").record
        assertFalse(resolved.withheld)
        assertTrue(GemDiscoveryEligibility.isScoreEligible(resolved))
    }

    @Test
    fun provenanceRetainsOriginalScoreDenominatorAndMethod() {
        val result = load(fixturePackage())
        val jv = result.adapted("TS:fix-jv").provenance
        assertEquals("15/20", jv.scoreOriginal)
        assertEquals(20, jv.scoreDenominator)
        assertEquals("x5_from_/20", jv.normalisationMethod)
        assertEquals(75.0, result.adapted("TS:fix-jv").record.score!!, 0.0)
        val gen4 = result.adapted("TS:fix-gen4").provenance
        assertEquals("93%", gen4.scoreOriginal)
        assertEquals(100, gen4.scoreDenominator)
        assertEquals("percent_as_recorded", gen4.normalisationMethod)
        // The candidate overlay attests exactReleaseVerified=false; the
        // sidecar keeps that visible instead of upgrading it.
        assertEquals(false, gen4.overlayExactReleaseVerified)
    }

    @Test
    fun communityEvidenceLoadsSeparatelyAndNeverAsCriticRecord() {
        val result = load(fixturePackage())
        val community = result.community.single()
        assertEquals("GameFAQs", community.issuer)
        assertEquals(listOf("TS:fix-gen4"), community.releaseIds)
        assertEquals(4.20, community.scoreValue!!, 0.0)
        assertTrue(result.evidence.none { it.provenance.issuer == "GameFAQs" })
        assertTrue(result.records.none { it.metric == GemEvidenceMetric.COMMUNITY })
    }

    @Test
    fun crosswalkLegacySchemesAreAliasesNeverCanonical() {
        val crosswalk = load(fixturePackage()).crosswalk
        assertEquals(listOf("TS:fix-gen4"), crosswalk.canonicalReleaseIds("MobyGames", "152363"))
        assertTrue(crosswalk.canonicalReleaseIds("MobyGames (former scheme)", "fixture-blaster-old").isEmpty())
        assertEquals(
            listOf("TS:fix-gen4"),
            crosswalk.aliasReleaseIds("MobyGames (former scheme)", "fixture-blaster-old"),
        )
        assertEquals(
            listOf("TS:fix-gen4"),
            crosswalk.aliasReleaseIds("Giant Bomb (former scheme)", "3030-99999"),
        )
        assertTrue(crosswalk.lookup("Giant Bomb (former scheme)", "3030-99999").single().legacyAlias)
    }

    @Test
    fun crossPlatformMisapplicationIsRefusedByTheFilter() {
        val pcReview = load(fixturePackage()).adapted("TS:fix-pc").record
        assertTrue(GemDiscoveryEligibility.isScoreEligible(pcReview))
        val misapplied = pcReview.copy(systemId = "ps2")
        assertEquals(GemEligibilityGate.IDENTITY_VALIDATION, misapplied.firstFailureGate())
    }

    @Test
    fun remakeReviewAppliesToTheRemakeEditionOnly() {
        val remake = load(fixturePackage()).adapted("TS:fix-remake").record
        assertTrue(GemDiscoveryEligibility.isScoreEligible(remake))
        val onOriginal = remake.copy(editionId = "TS:fix-original")
        assertEquals(GemEligibilityGate.IDENTITY_VALIDATION, onOriginal.firstFailureGate())
    }

    @Test
    fun checksumMismatchRefusesTheWholePackage() {
        val files = fixturePackage().toMutableMap()
        val tampered = files.getValue("quality-evidence.csv").decodeToString().replace("93.0", "13.0")
        files["quality-evidence.csv"] = tampered.encodeToByteArray()
        val error = assertRefused { load(files) }
        assertEquals("quality-evidence.csv", error.fileName)
    }

    @Test
    fun validationVersionMismatchRefuses() {
        val files =
            fixturePackage(validation = validationJson(packageVersion = "fixture-2"))
        val error = assertRefused { load(files) }
        assertEquals("validation.json", error.fileName)
    }

    @Test
    fun failedHardValidationCheckRefuses() {
        val files =
            fixturePackage(validation = validationJson(checks = mapOf("noUVLDataInPackage" to false)))
        val error = assertRefused { load(files) }
        assertEquals("validation.json", error.fileName)
        assertTrue(error.message!!.contains("noUVLDataInPackage"))
    }

    @Test
    fun missingPackageFileRefuses() {
        val files = fixturePackage().toMutableMap()
        files.remove("conflict-register.csv")
        val error = assertRefused { load(files) }
        assertEquals("conflict-register.csv", error.fileName)
    }

    @Test
    fun manifestPinMismatchRefuses() {
        val files = fixturePackage()
        val error =
            assertRefused {
                GemEvidencePackageAdapter.load(
                    GemEvidencePackageSource { name -> files[name] },
                    identityIndex,
                    expectedManifestSha256 = "0".repeat(64),
                )
            }
        assertEquals("manifest.json", error.fileName)
    }

    private fun assertRefused(block: () -> Unit): GemEvidencePackageException {
        try {
            block()
        } catch (error: GemEvidencePackageException) {
            return error
        }
        fail("Expected GemEvidencePackageException")
        throw AssertionError("unreachable")
    }

    // ------------------------------------------------------------------
    // Fixture package: a miniature RANK-03-FINAL package whose manifest
    // carries real SHA-256 checksums of the fixture contents.
    // ------------------------------------------------------------------

    private fun fixturePackage(validation: String = validationJson()): Map<String, ByteArray> {
        val files =
            mutableMapOf(
                "quality-evidence.csv" to qualityEvidenceCsv().encodeToByteArray(),
                "quality-overlay.json" to qualityOverlayJson().encodeToByteArray(),
                "community-evidence.csv" to communityEvidenceCsv().encodeToByteArray(),
                "conflict-register.csv" to conflictRegisterCsv().encodeToByteArray(),
                "identity-crosswalk.csv" to identityCrosswalkCsv().encodeToByteArray(),
                "validation.json" to validation.encodeToByteArray(),
            )
        val entries =
            files.entries.joinToString(",") { (name, bytes) ->
                "\"$name\":{\"sha256\":\"${sha256Hex(bytes)}\",\"bytes\":${bytes.size}}"
            }
        val manifest =
            "{\"package\":\"GEM-RANK-03 fixture\",\"version\":\"fixture-1\"," +
                "\"sourceTerms\":{\"primary\":\"Wikidata structured data, CC0-1.0\"}," +
                "\"files\":{$entries}}"
        files["manifest.json"] = manifest.encodeToByteArray()
        return files
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun csvLine(
        header: List<String>,
        values: Map<String, String>,
    ): String = header.joinToString(",") { values[it].orEmpty() }

    private fun qualityEvidenceCsv(): String {
        val header =
            listOf(
                "releaseId",
                "systemId",
                "releaseTitle",
                "game",
                "gameTitle",
                "issuer",
                "scoreOriginal",
                "score100",
                "reviewCount",
                "tier",
                "evidence",
                "statement",
                "extendedSource",
                "matchedVia",
                "origin",
                "confidence",
                "provenanceNote",
                "restoredFlag",
                "restorationBasis",
                "restorationTier",
                "maxBoostPct",
            )

        fun row(values: Map<String, String>): String =
            csvLine(
                header,
                mapOf(
                    "game" to "http://www.wikidata.org/entity/Q900000",
                    "extendedSource" to "False",
                    "matchedVia" to "label",
                    "restoredFlag" to "no",
                ) + values,
            )

        fun statement(id: String) = "http://www.wikidata.org/entity/statement/$id"

        val rows =
            listOf(
                row(
                    mapOf(
                        "releaseId" to "TS:fix-gen4",
                        "systemId" to "md",
                        "releaseTitle" to "Fixture Blaster",
                        "gameTitle" to "Fixture Blaster",
                        "issuer" to "Gen4",
                        "scoreOriginal" to "93%",
                        "score100" to "93.0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900001-AAAA"),
                        "origin" to "03D-A_gen4",
                        "confidence" to "lower_bulk_import_unreferenced",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-gen4-star",
                        "systemId" to "snes",
                        "releaseTitle" to "Fixture Star",
                        "gameTitle" to "Fixture Star",
                        "issuer" to "Gen4",
                        "scoreOriginal" to "★★★★",
                        "score100" to "",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900002-AAAA"),
                        "origin" to "03D-A_gen4",
                        "confidence" to "lower_bulk_import_unreferenced",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-gen4-bomb",
                        "systemId" to "gb",
                        "releaseTitle" to "Fixture Bomb",
                        "gameTitle" to "Fixture Bomb",
                        "issuer" to "Gen4",
                        "scoreOriginal" to "💣",
                        "score100" to "0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900003-AAAA"),
                        "origin" to "03D-A_gen4",
                        "confidence" to "lower_bulk_import_unreferenced",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-jv",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Quinze",
                        "gameTitle" to "Fixture Quinze",
                        "issuer" to "Jeuxvideo.com",
                        "scoreOriginal" to "15/20",
                        "score100" to "75.0",
                        "tier" to "2",
                        "evidence" to "score-platform+extid",
                        "statement" to statement("Q900004-AAAA"),
                        "origin" to "03D-A_jeuxvideo_x5",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-jv-gp",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Vingt",
                        "gameTitle" to "Fixture Vingt",
                        "issuer" to "Jeuxvideo.com",
                        "scoreOriginal" to "10/20",
                        "score100" to "50.0",
                        "tier" to "2",
                        "evidence" to "game-platform",
                        "statement" to statement("Q900005-AAAA"),
                        "origin" to "03D-A_jeuxvideo_x5",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-agg",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Aggregate",
                        "gameTitle" to "Fixture Aggregate",
                        "issuer" to "Metacritic",
                        "scoreOriginal" to "88/100",
                        "score100" to "88.0",
                        "reviewCount" to "42",
                        "tier" to "2",
                        "evidence" to "game-platform+redump",
                        "statement" to statement("Q900006-AAAA"),
                        "origin" to "03A",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-held",
                        "systemId" to "ps3",
                        "releaseTitle" to "Fixture Held",
                        "gameTitle" to "Fixture Held",
                        "issuer" to "Kritikanstvo",
                        "scoreOriginal" to "66.0",
                        "score100" to "66.0",
                        "reviewCount" to "10",
                        "tier" to "2",
                        "evidence" to "game-platform+extid",
                        "statement" to statement("Q900007-AAAA"),
                        "origin" to "03D-RESTORE",
                        "confidence" to "standard",
                        "restoredFlag" to "yes",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-resolved",
                        "systemId" to "ps3",
                        "releaseTitle" to "Fixture Resolved",
                        "gameTitle" to "Fixture Resolved",
                        "issuer" to "Kritikanstvo",
                        "scoreOriginal" to "89.0",
                        "score100" to "89.0",
                        "reviewCount" to "10",
                        "tier" to "2",
                        "evidence" to "score-platform+extid",
                        "statement" to statement("Q900008-AAAA"),
                        "origin" to "03E_separation",
                        "confidence" to "candidate_statement_level_separation",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-pc",
                        "systemId" to "pc",
                        "releaseTitle" to "Fixture Port",
                        "gameTitle" to "Fixture Port",
                        "issuer" to "Jeuxvideo.com",
                        "scoreOriginal" to "18/20",
                        "score100" to "90.0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900009-AAAA"),
                        "origin" to "03D-A_jeuxvideo_x5",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-remake",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Remake",
                        "gameTitle" to "Fixture Remake",
                        "issuer" to "Gen4",
                        "scoreOriginal" to "91%",
                        "score100" to "91.0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900010-AAAA"),
                        "origin" to "03D-A_gen4",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-blog",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Blog",
                        "gameTitle" to "Fixture Blog",
                        "issuer" to "Some Blog",
                        "scoreOriginal" to "9/10",
                        "score100" to "90.0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900011-AAAA"),
                        "origin" to "03A",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-uvl",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Uvl",
                        "gameTitle" to "Fixture Uvl",
                        "issuer" to "UVL",
                        "scoreOriginal" to "95.0",
                        "score100" to "95.0",
                        "tier" to "2",
                        "evidence" to "score-platform",
                        "statement" to statement("Q900012-AAAA"),
                        "origin" to "03B",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-nostmt",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture No Statement",
                        "gameTitle" to "Fixture No Statement",
                        "issuer" to "OpenCritic",
                        "scoreOriginal" to "80/100",
                        "score100" to "80.0",
                        "reviewCount" to "5",
                        "tier" to "2",
                        "evidence" to "score-platform+extid",
                        "statement" to "",
                        "origin" to "03A",
                        "confidence" to "standard",
                    ),
                ),
                row(
                    mapOf(
                        "releaseId" to "TS:fix-unknown",
                        "systemId" to "ps2",
                        "releaseTitle" to "Fixture Unknown",
                        "gameTitle" to "Fixture Unknown",
                        "issuer" to "OpenCritic",
                        "scoreOriginal" to "70/100",
                        "score100" to "70.0",
                        "reviewCount" to "5",
                        "tier" to "2",
                        "evidence" to "score-platform+extid",
                        "statement" to statement("Q900014-AAAA"),
                        "origin" to "03A",
                        "confidence" to "standard",
                    ),
                ),
            )
        return (listOf(header.joinToString(",")) + rows).joinToString("\n") + "\n"
    }

    private fun conflictRegisterCsv(): String {
        val header =
            listOf(
                "releaseId",
                "issuer",
                "systemId",
                "rank02Values",
                "rank03aValues",
                "rank03aProposedValue",
                "status03A",
                "status03D",
                "appliedValue03D",
                "note03D",
                "statusFinal",
                "noteFinal",
            )
        val rows =
            listOf(
                csvLine(
                    header,
                    mapOf(
                        "releaseId" to "TS:fix-held",
                        "issuer" to "Kritikanstvo",
                        "systemId" to "ps3",
                        "rank02Values" to "66.0;71.0",
                        "rank03aValues" to "66.0;71.0",
                        "status03A" to "still_held_conflicting",
                        "status03D" to "new_conflict_in_03D_held",
                        "statusFinal" to "still_held_conflicting",
                        "noteFinal" to "held",
                    ),
                ),
                csvLine(
                    header,
                    mapOf(
                        "releaseId" to "TS:fix-resolved",
                        "issuer" to "Kritikanstvo",
                        "systemId" to "ps3",
                        "rank02Values" to "89.0",
                        "rank03aValues" to "89.0",
                        "status03A" to "still_held_conflicting",
                        "status03D" to "resolved_by_separation_03D",
                        "appliedValue03D" to "89.0",
                        "statusFinal" to "resolved_by_separation_03E",
                        "noteFinal" to "resolved",
                    ),
                ),
            )
        return (listOf(header.joinToString(",")) + rows).joinToString("\n") + "\n"
    }

    private fun communityEvidenceCsv(): String {
        val header =
            listOf(
                "metric",
                "issuer",
                "issuerQid",
                "attribution",
                "statement",
                "game",
                "gameQid",
                "gameTitle",
                "scoreOriginal",
                "scoreValue",
                "scoreDenominator",
                "verbalBand",
                "reviewCount",
                "scorePlatforms",
                "scorePlatformLabels",
                "scorePlatformSystems",
                "gamePlatforms",
                "gamePlatformLabels",
                "gamePlatformSystems",
                "platformEvidence",
                "scoreDates",
                "referenceDomains",
                "gamefaqsIdsP4769",
                "gemMatchStatus",
                "gemMatchedVia",
                "gemReleaseIds",
                "gemCandidateReleaseIds",
                "gemCandidateSystems",
                "gemAmbiguousSystems",
                "sweepRows",
            )
        val row =
            csvLine(
                header,
                mapOf(
                    "metric" to "community",
                    "issuer" to "GameFAQs",
                    "game" to "http://www.wikidata.org/entity/Q900001",
                    "gameQid" to "Q900001",
                    "gameTitle" to "Fixture Blaster",
                    "scoreOriginal" to "4.20/5",
                    "scoreValue" to "4.20",
                    "scoreDenominator" to "5",
                    "verbalBand" to "Great",
                    "reviewCount" to "128",
                    "gemMatchStatus" to "matched",
                    "gemReleaseIds" to "TS:fix-gen4",
                ),
            )
        val banner = "# COMMUNITY EVIDENCE — USER-RATING AGGREGATES — NOT CRITIC SCORES — INACTIVE"
        return "$banner\n${header.joinToString(",")}\n$row\n"
    }

    private fun identityCrosswalkCsv(): String {
        val header =
            listOf(
                "game",
                "qid",
                "gameLabel",
                "property",
                "propertyLabel",
                "database",
                "value",
                "formatterUrlPattern",
                "resolvedUrl",
                "gemReleaseIdsFrom03APriors",
                "providerNamespace",
                "legacyStatus",
                "gemAssociationEvidence",
            )

        fun row(values: Map<String, String>): String =
            csvLine(
                header,
                mapOf(
                    "game" to "http://www.wikidata.org/entity/Q900001",
                    "qid" to "Q900001",
                    "gameLabel" to "Fixture Blaster",
                    "gemReleaseIdsFrom03APriors" to "TS:fix-gen4",
                ) + values,
            )

        val rows =
            listOf(
                row(
                    mapOf(
                        "property" to "P11688",
                        "propertyLabel" to "MobyGames game ID",
                        "database" to "MobyGames",
                        "value" to "152363",
                        "providerNamespace" to "MobyGames",
                        "legacyStatus" to "current",
                        "gemAssociationEvidence" to "release-level match",
                    ),
                ),
                row(
                    mapOf(
                        "property" to "P1933",
                        "propertyLabel" to "MobyGames game ID (former scheme)",
                        "database" to "MobyGames (former scheme)",
                        "value" to "fixture-blaster-old",
                        "providerNamespace" to "MobyGames",
                        "legacyStatus" to "legacy_former_scheme",
                        "gemAssociationEvidence" to "work-level only",
                    ),
                ),
                row(
                    mapOf(
                        "property" to "P5247",
                        "propertyLabel" to "Giant Bomb ID (former scheme)",
                        "database" to "Giant Bomb (former scheme)",
                        "value" to "3030-99999",
                        "providerNamespace" to "Giant Bomb",
                        "legacyStatus" to "legacy_former_scheme",
                        "gemAssociationEvidence" to "work-level only",
                    ),
                ),
            )
        return (listOf(header.joinToString(",")) + rows).joinToString("\n") + "\n"
    }

    private fun qualityOverlayJson(): String {
        fun record(
            releaseId: String,
            source: String,
            systemId: String,
            scope: String,
            confidence: String,
        ): String =
            "{\"releaseId\":\"$releaseId\",\"source\":\"$source\",\"systemId\":\"$systemId\"," +
                "\"title\":\"Fixture\",\"license\":\"CC0-1.0\",\"scope\":\"$scope\"," +
                "\"confidence\":\"$confidence\",\"exactReleaseVerified\":false,\"externalIds\":{}}"

        val records =
            listOf(
                record("TS:fix-gen4", "Gen4", "md", "work-single-platform", "candidate_low_confidence"),
                record("TS:fix-jv", "Jeuxvideo.com", "ps2", "work-single-platform", "candidate_title"),
                record("TS:fix-agg", "Metacritic", "ps2", "work-aggregate", "candidate_membership"),
            ).joinToString(",")
        return "{\"schemaVersion\":1,\"version\":\"fixture-1\",\"records\":[$records]}"
    }

    private fun validationJson(
        packageVersion: String = "fixture-1",
        checks: Map<String, Boolean> = emptyMap(),
    ): String {
        val allChecks =
            mapOf(
                "allReleaseIdsInBaseline" to true,
                "allScoresWithin0to100" to true,
                "noDuplicateReleaseIssuerSystemKeys" to true,
                "noGameFAQsInCriticEvidence" to true,
                "noUVLDataInPackage" to true,
            ) + checks
        val checksJson = allChecks.entries.joinToString(",") { (name, value) -> "\"$name\":$value" }
        return "{\"packageVersion\":\"$packageVersion\",\"checks\":{$checksJson}}"
    }
}
