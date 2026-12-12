package com.swordfish.lemuroid.app.gemrating

import java.security.MessageDigest

// B3-11: the record adapter for Roxy's RANK-03-FINAL consolidated evidence
// package (TRANCHE2-PROGRAMME, "ROXY — GEM-RANK-03 PRODUCTION RULINGS").
// It reads the package exactly as the GEM lane produces it —
// quality-evidence.csv, quality-overlay.json (existing schema),
// identity-crosswalk.csv, community-evidence.csv, conflict-register.csv,
// manifest.json, validation.json — verifies it, and produces the
// GemMergedProvenanceRecord inputs B3-09's five-gate filter consumes, with
// EVERY gate's fields populated per record:
//
//   Gate 01 (source permission): scoreSource + explicitlyApproved. A record
//     is CC0 only when its issuer is in the corrected issuer register AND
//     the package corroborates CC0 (the overlay record's license, or the
//     manifest source terms when no overlay ships). UVL maps to the UVL
//     source (quarantined), IGDB/MobyGames to theirs, and an issuer outside
//     the register arrives as OTHER with no approval — Gate 01 UNPROVEN.
//   Gate 02 (metric classification): metric + glyphKind. Numeric critic
//     rows are CRITIC. A row whose original score is a glyph (Gen4 star
//     "★…" or bomb "💣") is QUALITATIVE_VERDICT with the glyph kind, and
//     its numeric score is SUPPRESSED — a bomb glyph never becomes a
//     numeric zero, a star glyph is never surfaced as a score (Roxy R1).
//     A GameFAQs row found in the critic file is defensively classified
//     COMMUNITY so the filter excludes it at Gate 02.
//   Gate 03 (identity validation + propagation): validated (the row is
//     statement-backed provenance) and identityValidated (the release
//     exists, on this system, in the caller's release identity index —
//     the product's pinned catalogue; Roxy's Gate 03 rule is "releaseId
//     exists in the pinned baseline and systemId matches"). Scope follows
//     the corrective propagation ruling: aggregator evidence is
//     WORK_AGGREGATE; an individual publication whose statement is
//     platform-qualified (evidence basis "score-platform") is
//     PLATFORM_RELEASE issued for this system and this release (the
//     release is the edition unit, so issuedForEditionId is the
//     releaseId); a publication whose platform rests on game-platform
//     membership alone arrives as UNKNOWN_PLATFORM — held at Gate 03.
//     The overlay's exactReleaseVerified is carried in the provenance
//     sidecar for inspection; it is NOT what populates identityValidated
//     (the candidate overlay attests false for every record — identity is
//     validated by the catalogue join, never by upgrading the package's
//     own candidate labels).
//   Gate 04 (conflict resolution): withheld, joined from
//     conflict-register.csv on (releaseId, issuer, systemId): a key whose
//     statusFinal is still held withholds the record; resolved keys and
//     keys absent from the register carry no unresolved conflict.
//   Gate 05 (runtime selection): the numeric score100 exactly as recorded
//     (Jeuxvideo.com arrives already x5-normalised from /20 — Roxy R2;
//     the original score, denominator and method are retained per record
//     in the provenance sidecar), plus the register's boost facts in the
//     sidecar. The filter applies the weighting itself.
//
// UNPROVEN rule (binding): a field the package cannot populate arrives
// UNPROVEN, never defaulted to a pass — an unregistered issuer fails
// Gate 01, an unindexed release fails Gate 03, a missing statement fails
// validation. The filter then excludes the EVIDENCE; the game stays
// discoverable as UNRATED.
//
// Community evidence (Roxy R4) loads as its own inactive set of
// GemCommunityEvidence — a different type, never converted into critic
// records, never merged, no ranking weight. Crosswalk former ID schemes
// (Roxy R5: MobyGames former, Giant Bomb former) resolve as legacy
// ALIASES only — GemIdentityCrosswalk.canonicalReleaseIds never returns
// them as canonical.
//
// Integrity: loading is all-or-nothing. manifest.json is read first;
// every other file the adapter loads must be listed in it and match its
// recorded byte size and SHA-256; validation.json's packageVersion must
// equal the manifest version and none of its hard integrity checks may
// be false; a malformed row refuses the package. Any failure throws
// GemEvidencePackageException naming the file — a refused package loads
// NOTHING, never a partial subset. A caller may also pin the manifest's
// own SHA-256 (its checksum is published outside the package, per the
// GEM lane's manifest note).

/** A package file could not be verified or parsed; the package is refused whole. */
class GemEvidencePackageException(
    val fileName: String?,
    message: String,
) : Exception(message)

/** Byte source for package files, so the adapter stays free of Android asset APIs. */
fun interface GemEvidencePackageSource {
    /** The file's bytes, or null when the package does not contain it. */
    fun read(fileName: String): ByteArray?
}

/**
 * The pinned release identity the Gate 03 join runs against (in the product,
 * the bundled GEM catalogue). Roxy's Gate 03 rule: the releaseId exists in
 * the pinned baseline AND the systemId matches the baseline record.
 */
fun interface GemReleaseIdentityIndex {
    fun isKnownRelease(
        releaseId: String,
        systemId: String,
    ): Boolean

    companion object {
        /** An index that knows nothing: every record arrives Gate 03 UNPROVEN. */
        val NONE: GemReleaseIdentityIndex = GemReleaseIdentityIndex { _, _ -> false }
    }
}

/** How the corrected issuer register classifies an evidence issuer (Roxy's Gate 01 rule). */
enum class GemIssuerClass {
    CRITIC_AGGREGATOR,
    INDIVIDUAL_PUBLICATION,
}

/**
 * Per-record provenance the filter record has no fields for, retained so a
 * surface can show exactly where a score came from (Roxy R2: the original
 * score, denominator and normalisation method are retained per record).
 * [overlayExactReleaseVerified] is the package overlay's own attestation —
 * false throughout the candidate package; identity validation comes from
 * the catalogue join, not from this label.
 */
data class GemEvidenceProvenance(
    val recordKey: String,
    val issuer: String,
    val issuerClass: GemIssuerClass?,
    val scoreOriginal: String,
    val scoreDenominator: Int?,
    val normalisationMethod: String,
    val statementUrl: String?,
    val origin: String,
    val confidence: String,
    val tier: Int?,
    val packageMaxBoostPct: Double?,
    val boostEligible: Boolean,
    val reviewCount: Int?,
    val overlayScope: String?,
    val overlayConfidence: String?,
    val overlayExactReleaseVerified: Boolean?,
)

/** One adapted evidence row: the filter record plus its provenance sidecar. */
data class GemAdaptedEvidence(
    val record: GemMergedProvenanceRecord,
    val provenance: GemEvidenceProvenance,
)

/**
 * One community-evidence row (Roxy R4): a user-rating aggregate in its own
 * inactive dataset. This type is deliberately NOT a
 * GemMergedProvenanceRecord — it cannot enter critic aggregates or ranking.
 */
data class GemCommunityEvidence(
    val issuer: String,
    val gameQid: String?,
    val gameTitle: String,
    val scoreValue: Double?,
    val scoreDenominator: Int?,
    val verbalBand: String?,
    val reviewCount: Int?,
    val releaseIds: List<String>,
    val matchStatus: String?,
)

/** One attributed identity triple from identity-crosswalk.csv (never collapsed). */
data class GemCrosswalkEntry(
    val gameQid: String,
    val property: String,
    val propertyLabel: String?,
    val database: String,
    val value: String,
    val legacyAlias: Boolean,
    val releaseIds: List<String>,
    val associationEvidence: String?,
)

/**
 * The identity crosswalk, indexed by (database, value). Former ID schemes
 * (Roxy R5) are legacy aliases: they resolve, flagged as aliases, and are
 * never returned as canonical identity.
 */
class GemIdentityCrosswalk(
    val entries: List<GemCrosswalkEntry>,
) {
    private val byKey: Map<Pair<String, String>, List<GemCrosswalkEntry>> =
        entries.groupBy { it.database to it.value }

    /** Every triple recorded for this database id, legacy aliases included and flagged. */
    fun lookup(
        database: String,
        value: String,
    ): List<GemCrosswalkEntry> = byKey[database to value].orEmpty()

    /** Release ids attested by CURRENT (non-legacy) triples only — the canonical resolution. */
    fun canonicalReleaseIds(
        database: String,
        value: String,
    ): List<String> =
        lookup(database, value)
            .filter { !it.legacyAlias }
            .flatMap { it.releaseIds }
            .distinct()

    /** Release ids attested only by legacy-alias triples — resolvable, never canonical. */
    fun aliasReleaseIds(
        database: String,
        value: String,
    ): List<String> =
        lookup(database, value)
            .filter { it.legacyAlias }
            .flatMap { it.releaseIds }
            .distinct()
}

/** The verified package, adapted: critic evidence, its provenance, community set, crosswalk. */
data class GemEvidenceLoadResult(
    val packageVersion: String,
    val evidence: List<GemAdaptedEvidence>,
    val community: List<GemCommunityEvidence>,
    val crosswalk: GemIdentityCrosswalk,
) {
    /** The filter inputs, in package order. */
    val records: List<GemMergedProvenanceRecord> get() = evidence.map { it.record }
}

object GemEvidencePackageAdapter {
    const val MANIFEST_FILE: String = "manifest.json"
    const val VALIDATION_FILE: String = "validation.json"
    const val QUALITY_EVIDENCE_FILE: String = "quality-evidence.csv"
    const val QUALITY_OVERLAY_FILE: String = "quality-overlay.json"
    const val COMMUNITY_EVIDENCE_FILE: String = "community-evidence.csv"
    const val CONFLICT_REGISTER_FILE: String = "conflict-register.csv"
    const val IDENTITY_CROSSWALK_FILE: String = "identity-crosswalk.csv"

    /** The corrected issuer register (Roxy's Gate 01 rule): approved issuers by class. */
    val ISSUER_REGISTER: Map<String, GemIssuerClass> =
        mapOf(
            "Kritikanstvo" to GemIssuerClass.CRITIC_AGGREGATOR,
            "OpenCritic" to GemIssuerClass.CRITIC_AGGREGATOR,
            "CriticDB" to GemIssuerClass.CRITIC_AGGREGATOR,
            "Metacritic" to GemIssuerClass.CRITIC_AGGREGATOR,
            "GameRankings" to GemIssuerClass.CRITIC_AGGREGATOR,
            "Gen4" to GemIssuerClass.INDIVIDUAL_PUBLICATION,
            "Jeuxvideo.com" to GemIssuerClass.INDIVIDUAL_PUBLICATION,
            "Nintendo Life" to GemIssuerClass.INDIVIDUAL_PUBLICATION,
            "Canard PC" to GemIssuerClass.INDIVIDUAL_PUBLICATION,
        )

    /** Issuers with a defined weighting in the register (Roxy's parity set, Gate 05). */
    private val boostParityIssuers = setOf("Metacritic", "OpenCritic", "CriticDB", "Kritikanstvo")

    /** validation.json checks whose falsity refuses the package outright. */
    private val hardValidationChecks =
        listOf(
            "allReleaseIdsInBaseline",
            "allScoresWithin0to100",
            "noDuplicateReleaseIssuerSystemKeys",
            "noGameFAQsInCriticEvidence",
            "noUVLDataInPackage",
        )

    /**
     * Loads and adapts a whole package, or refuses it whole.
     *
     * [identityIndex] is the Gate 03 join target; the default knows nothing,
     * so a caller that supplies no index gets every record Gate 03 UNPROVEN.
     * [expectedManifestSha256], when given, pins manifest.json itself (its
     * checksum is published outside the package).
     */
    fun load(
        source: GemEvidencePackageSource,
        identityIndex: GemReleaseIdentityIndex = GemReleaseIdentityIndex.NONE,
        expectedManifestSha256: String? = null,
    ): GemEvidenceLoadResult {
        val manifestBytes =
            source.read(MANIFEST_FILE)
                ?: refuse(MANIFEST_FILE, "$MANIFEST_FILE: required package file is missing")
        if (expectedManifestSha256 != null && sha256Hex(manifestBytes) != expectedManifestSha256) {
            refuse(MANIFEST_FILE, "$MANIFEST_FILE: pinned checksum mismatch; the package is refused")
        }
        val manifest = parseManifest(manifestBytes)

        val validation = parseValidation(verifiedBytes(source, manifest, VALIDATION_FILE))
        if (validation.packageVersion != manifest.version) {
            refuse(
                VALIDATION_FILE,
                "$VALIDATION_FILE: packageVersion ${validation.packageVersion} does not match " +
                    "manifest version ${manifest.version}; the package is refused",
            )
        }
        for (check in hardValidationChecks) {
            if (validation.checks[check] == false) {
                refuse(VALIDATION_FILE, "$VALIDATION_FILE: package integrity check failed: $check")
            }
        }

        val overlay =
            if (manifest.files.containsKey(QUALITY_OVERLAY_FILE)) {
                parseOverlay(verifiedBytes(source, manifest, QUALITY_OVERLAY_FILE))
            } else {
                null
            }
        val heldKeys = parseConflictRegister(verifiedBytes(source, manifest, CONFLICT_REGISTER_FILE))
        val evidence =
            parseQualityEvidence(
                verifiedBytes(source, manifest, QUALITY_EVIDENCE_FILE),
                overlay = overlay,
                manifestTermsCc0 = manifest.sourceTermsCc0,
                heldKeys = heldKeys,
                identityIndex = identityIndex,
            )
        val community = parseCommunityEvidence(verifiedBytes(source, manifest, COMMUNITY_EVIDENCE_FILE))
        val crosswalk = parseCrosswalk(verifiedBytes(source, manifest, IDENTITY_CROSSWALK_FILE))
        return GemEvidenceLoadResult(
            packageVersion = manifest.version,
            evidence = evidence,
            community = community,
            crosswalk = crosswalk,
        )
    }

    // ------------------------------------------------------------------
    // Package verification
    // ------------------------------------------------------------------

    private data class ManifestFile(
        val sha256: String,
        val bytes: Long,
    )

    private data class Manifest(
        val version: String,
        val files: Map<String, ManifestFile>,
        val sourceTermsCc0: Boolean,
    )

    private data class Validation(
        val packageVersion: String,
        val checks: Map<String, Boolean>,
    )

    private data class OverlayRecord(
        val license: String?,
        val scope: String?,
        val confidence: String?,
        val exactReleaseVerified: Boolean?,
    )

    private fun refuse(
        fileName: String?,
        message: String,
    ): Nothing = throw GemEvidencePackageException(fileName, message)

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Reads a package file and verifies it against the manifest before any parsing happens. */
    private fun verifiedBytes(
        source: GemEvidencePackageSource,
        manifest: Manifest,
        fileName: String,
    ): ByteArray {
        val bytes =
            source.read(fileName)
                ?: refuse(fileName, "$fileName: required package file is missing")
        val entry =
            manifest.files[fileName]
                ?: refuse(
                    fileName,
                    "$fileName: not listed in $MANIFEST_FILE; its integrity cannot be verified",
                )
        if (bytes.size.toLong() != entry.bytes) {
            refuse(
                fileName,
                "$fileName: byte size ${bytes.size} does not match $MANIFEST_FILE (${entry.bytes}); " +
                    "the package is refused",
            )
        }
        if (sha256Hex(bytes) != entry.sha256) {
            refuse(fileName, "$fileName: SHA-256 does not match $MANIFEST_FILE; the package is refused")
        }
        return bytes
    }

    private fun parseManifest(bytes: ByteArray): Manifest {
        val root = JsonParser(bytes.decodeToString(), MANIFEST_FILE).parse().asObject(MANIFEST_FILE, "root")
        val version =
            root.string("version")
                ?: refuse(MANIFEST_FILE, "$MANIFEST_FILE: no version field; the package is refused")
        val filesNode =
            root.obj("files")
                ?: refuse(MANIFEST_FILE, "$MANIFEST_FILE: no files table; the package is refused")
        val files =
            filesNode.fields.mapValues { (name, node) ->
                val entry = node.asObject(MANIFEST_FILE, "files.$name")
                ManifestFile(
                    sha256 =
                        entry.string("sha256")
                            ?: refuse(MANIFEST_FILE, "$MANIFEST_FILE: files.$name has no sha256"),
                    bytes =
                        entry.number("bytes")?.toLong()
                            ?: refuse(MANIFEST_FILE, "$MANIFEST_FILE: files.$name has no byte size"),
                )
            }
        val termsCc0 =
            root.obj("sourceTerms")?.string("primary")?.contains("CC0") == true
        return Manifest(version = version, files = files, sourceTermsCc0 = termsCc0)
    }

    private fun parseValidation(bytes: ByteArray): Validation {
        val root = JsonParser(bytes.decodeToString(), VALIDATION_FILE).parse().asObject(VALIDATION_FILE, "root")
        val version =
            root.string("packageVersion")
                ?: refuse(VALIDATION_FILE, "$VALIDATION_FILE: no packageVersion field; the package is refused")
        val checksNode =
            root.obj("checks")
                ?: refuse(VALIDATION_FILE, "$VALIDATION_FILE: no checks table; the package is refused")
        val checks =
            checksNode.fields
                .mapNotNull { (name, node) ->
                    (node as? JsonValue.Bool)?.let { name to it.value }
                }.toMap()
        return Validation(packageVersion = version, checks = checks)
    }

    /** The overlay is a corroborating companion, keyed by (releaseId, issuer, systemId). */
    private fun parseOverlay(bytes: ByteArray): Map<String, OverlayRecord> {
        val root =
            JsonParser(bytes.decodeToString(), QUALITY_OVERLAY_FILE)
                .parse()
                .asObject(QUALITY_OVERLAY_FILE, "root")
        val records =
            root.array("records")
                ?: refuse(QUALITY_OVERLAY_FILE, "$QUALITY_OVERLAY_FILE: no records array")
        return records.items.associate { item ->
            val record = item.asObject(QUALITY_OVERLAY_FILE, "records[]")
            val key =
                listOf(
                    record.string("releaseId").orEmpty(),
                    record.string("source").orEmpty(),
                    record.string("systemId").orEmpty(),
                ).joinToString("|")
            key to
                OverlayRecord(
                    license = record.string("license"),
                    scope = record.string("scope"),
                    confidence = record.string("confidence"),
                    exactReleaseVerified = record.boolean("exactReleaseVerified"),
                )
        }
    }

    // ------------------------------------------------------------------
    // Component parsers
    // ------------------------------------------------------------------

    /** The set of (releaseId|issuer|systemId) keys the final register still holds. */
    private fun parseConflictRegister(bytes: ByteArray): Set<String> {
        val rows =
            parseCsv(
                bytes.decodeToString(),
                CONFLICT_REGISTER_FILE,
                requiredColumns = listOf("releaseId", "issuer", "systemId", "statusFinal"),
            )
        return rows
            .filter { it.getValue("statusFinal").startsWith("still_held") }
            .map { recordKey(it.getValue("releaseId"), it.getValue("issuer"), it.getValue("systemId")) }
            .toSet()
    }

    private fun parseQualityEvidence(
        bytes: ByteArray,
        overlay: Map<String, OverlayRecord>?,
        manifestTermsCc0: Boolean,
        heldKeys: Set<String>,
        identityIndex: GemReleaseIdentityIndex,
    ): List<GemAdaptedEvidence> {
        val rows =
            parseCsv(
                bytes.decodeToString(),
                QUALITY_EVIDENCE_FILE,
                requiredColumns =
                    listOf(
                        "releaseId",
                        "systemId",
                        "releaseTitle",
                        "gameTitle",
                        "issuer",
                        "scoreOriginal",
                        "score100",
                        "reviewCount",
                        "tier",
                        "evidence",
                        "statement",
                        "matchedVia",
                        "origin",
                        "confidence",
                        "maxBoostPct",
                    ),
            )
        val seen = mutableSetOf<String>()
        return rows.map { row ->
            val releaseId = row.getValue("releaseId")
            val systemId = row.getValue("systemId")
            val issuer = row.getValue("issuer")
            if (releaseId.isBlank() || systemId.isBlank() || issuer.isBlank()) {
                refuse(
                    QUALITY_EVIDENCE_FILE,
                    "$QUALITY_EVIDENCE_FILE: a row has a blank releaseId, systemId or issuer; " +
                        "the package is refused",
                )
            }
            val key = recordKey(releaseId, issuer, systemId)
            if (!seen.add(key)) {
                refuse(QUALITY_EVIDENCE_FILE, "$QUALITY_EVIDENCE_FILE: duplicate evidence key $key")
            }
            adaptEvidenceRow(row, key, overlay?.get(key), manifestTermsCc0, heldKeys, identityIndex)
        }
    }

    private fun adaptEvidenceRow(
        row: Map<String, String>,
        key: String,
        overlay: OverlayRecord?,
        manifestTermsCc0: Boolean,
        heldKeys: Set<String>,
        identityIndex: GemReleaseIdentityIndex,
    ): GemAdaptedEvidence {
        val releaseId = row.getValue("releaseId")
        val systemId = row.getValue("systemId")
        val issuer = row.getValue("issuer")
        val scoreOriginal = row.getValue("scoreOriginal")
        val statement = row.getValue("statement")
        val evidenceTokens =
            row
                .getValue("evidence")
                .split("+")
                .map { it.trim() }
                .toSet()

        // Gate 02 first, because it decides whether a numeric score exists
        // at all: a glyph row's score is suppressed whatever score100 says.
        val glyphKind =
            when {
                scoreOriginal.contains("★") || scoreOriginal.contains("☆") -> GemGlyphKind.STAR
                scoreOriginal.contains("💣") -> GemGlyphKind.BOMB
                else -> null
            }
        val metric =
            when {
                glyphKind != null -> GemEvidenceMetric.QUALITATIVE_VERDICT
                issuer == "GameFAQs" -> GemEvidenceMetric.COMMUNITY
                else -> GemEvidenceMetric.CRITIC
            }
        val score =
            if (glyphKind != null) null else row.getValue("score100").trim().toDoubleOrNull()

        // Gate 01: register membership AND CC0 corroboration, or the named
        // unlicensed sources. Anything else arrives UNPROVEN.
        val issuerClass = ISSUER_REGISTER[issuer]
        val cc0Corroborated = overlay?.license == "CC0-1.0" || (overlay == null && manifestTermsCc0)
        val scoreSource: GemScoreSource
        val explicitlyApproved: Boolean
        when {
            issuer == "UVL" -> {
                scoreSource = GemScoreSource.UVL
                explicitlyApproved = false
            }
            issuer == "IGDB" -> {
                scoreSource = GemScoreSource.IGDB
                explicitlyApproved = false
            }
            issuer == "MobyGames" -> {
                scoreSource = GemScoreSource.MOBYGAMES
                explicitlyApproved = false
            }
            issuerClass != null && cc0Corroborated -> {
                scoreSource = GemScoreSource.WIKIDATA_CC0
                explicitlyApproved = true
            }
            else -> {
                scoreSource = GemScoreSource.OTHER
                explicitlyApproved = false
            }
        }

        // Gate 03: aggregator evidence is work-level; a publication's review
        // is platform/edition-scoped only when its own statement is
        // platform-qualified — game-platform membership alone is UNKNOWN.
        val scope: GemEvidenceScope
        var issuedForPlatformId: String? = null
        var issuedForEditionId: String? = null
        when {
            issuerClass == GemIssuerClass.CRITIC_AGGREGATOR -> scope = GemEvidenceScope.WORK_AGGREGATE
            "score-platform" in evidenceTokens -> {
                scope = GemEvidenceScope.PLATFORM_RELEASE
                issuedForPlatformId = systemId
                issuedForEditionId = releaseId
            }
            else -> scope = GemEvidenceScope.UNKNOWN_PLATFORM
        }

        val completenessFacets =
            listOf(
                score != null,
                statement.isNotBlank(),
                "extid" in evidenceTokens,
                "redump" in evidenceTokens,
                row.getValue("reviewCount").isNotBlank(),
            )

        val record =
            GemMergedProvenanceRecord(
                discIdentity = releaseId,
                cartridgeId = null,
                title = row.getValue("releaseTitle").ifBlank { row.getValue("gameTitle") },
                systemId = systemId,
                score = score,
                scoreSource = scoreSource,
                validated = statement.isNotBlank(),
                withheld = key in heldKeys,
                classification = null,
                completeness = completenessFacets.count { it }.toDouble() / completenessFacets.size,
                uvlIdentity = null,
                metric = metric,
                glyphKind = glyphKind,
                explicitlyApproved = explicitlyApproved,
                identityValidated = identityIndex.isKnownRelease(releaseId, systemId),
                scope = scope,
                issuedForPlatformId = issuedForPlatformId,
                issuedForEditionId = issuedForEditionId,
                editionId = releaseId,
            )
        val provenance =
            GemEvidenceProvenance(
                recordKey = key,
                issuer = issuer,
                issuerClass = issuerClass,
                scoreOriginal = scoreOriginal,
                scoreDenominator = parseScoreDenominator(scoreOriginal),
                normalisationMethod =
                    when {
                        row.getValue("origin").endsWith("_x5") -> "x5_from_/20"
                        scoreOriginal.trim().endsWith("%") -> "percent_as_recorded"
                        else -> "as_recorded"
                    },
                statementUrl = statement.ifBlank { null },
                origin = row.getValue("origin"),
                confidence = row.getValue("confidence"),
                tier = row.getValue("tier").trim().toIntOrNull(),
                packageMaxBoostPct = row.getValue("maxBoostPct").trim().toDoubleOrNull(),
                boostEligible = issuer in boostParityIssuers,
                reviewCount = row.getValue("reviewCount").trim().toIntOrNull(),
                overlayScope = overlay?.scope,
                overlayConfidence = overlay?.confidence,
                overlayExactReleaseVerified = overlay?.exactReleaseVerified,
            )
        return GemAdaptedEvidence(record = record, provenance = provenance)
    }

    /** The denominator retained from the original score form (Roxy R2): "15/20" -> 20, "93%" -> 100. */
    private fun parseScoreDenominator(scoreOriginal: String): Int? {
        val trimmed = scoreOriginal.trim()
        return when {
            trimmed.endsWith("%") -> 100
            "/" in trimmed -> trimmed.substringAfterLast("/").trim().toIntOrNull()
            else -> null
        }
    }

    private fun parseCommunityEvidence(bytes: ByteArray): List<GemCommunityEvidence> {
        val rows =
            parseCsv(
                bytes.decodeToString(),
                COMMUNITY_EVIDENCE_FILE,
                requiredColumns =
                    listOf(
                        "issuer",
                        "gameQid",
                        "gameTitle",
                        "scoreValue",
                        "scoreDenominator",
                        "verbalBand",
                        "reviewCount",
                        "gemReleaseIds",
                        "gemMatchStatus",
                    ),
            )
        return rows.map { row ->
            GemCommunityEvidence(
                issuer = row.getValue("issuer"),
                gameQid = row.getValue("gameQid").ifBlank { null },
                gameTitle = row.getValue("gameTitle"),
                scoreValue = row.getValue("scoreValue").trim().toDoubleOrNull(),
                scoreDenominator = row.getValue("scoreDenominator").trim().toIntOrNull(),
                verbalBand = row.getValue("verbalBand").ifBlank { null },
                reviewCount = row.getValue("reviewCount").trim().toIntOrNull(),
                releaseIds = splitIds(row.getValue("gemReleaseIds")),
                matchStatus = row.getValue("gemMatchStatus").ifBlank { null },
            )
        }
    }

    private fun parseCrosswalk(bytes: ByteArray): GemIdentityCrosswalk {
        val rows =
            parseCsv(
                bytes.decodeToString(),
                IDENTITY_CROSSWALK_FILE,
                requiredColumns =
                    listOf(
                        "qid",
                        "property",
                        "propertyLabel",
                        "database",
                        "value",
                        "legacyStatus",
                        "gemReleaseIdsFrom03APriors",
                        "gemAssociationEvidence",
                    ),
            )
        val entries =
            rows.map { row ->
                val database = row.getValue("database")
                GemCrosswalkEntry(
                    gameQid = row.getValue("qid"),
                    property = row.getValue("property"),
                    propertyLabel = row.getValue("propertyLabel").ifBlank { null },
                    database = database,
                    value = row.getValue("value"),
                    legacyAlias =
                        row.getValue("legacyStatus") == "legacy_former_scheme" ||
                            database.endsWith("(former scheme)"),
                    releaseIds = splitIds(row.getValue("gemReleaseIdsFrom03APriors")),
                    associationEvidence = row.getValue("gemAssociationEvidence").ifBlank { null },
                )
            }
        return GemIdentityCrosswalk(entries)
    }

    private fun recordKey(
        releaseId: String,
        issuer: String,
        systemId: String,
    ): String = "$releaseId|$issuer|$systemId"

    private fun splitIds(raw: String): List<String> = raw.split(";").map { it.trim() }.filter { it.isNotEmpty() }

    // ------------------------------------------------------------------
    // CSV (RFC 4180 shape: quoted fields, embedded commas/quotes/newlines)
    // ------------------------------------------------------------------

    /**
     * Parses a package CSV into header-keyed rows. Lines before the header
     * that start with '#' are package comment banners (community-evidence.csv
     * carries one) and are skipped; every data row must match the header's
     * arity and carry every required column, or the package is refused.
     */
    private fun parseCsv(
        text: String,
        fileName: String,
        requiredColumns: List<String>,
    ): List<Map<String, String>> {
        val rawRows = readCsvRows(text.removePrefix("\uFEFF"))
        val headerIndex =
            rawRows.indexOfFirst { row -> row.firstOrNull()?.startsWith("#") != true }
        if (headerIndex < 0) {
            refuse(fileName, "$fileName: no header row found; the package is refused")
        }
        val header = rawRows[headerIndex]
        for (column in requiredColumns) {
            if (column !in header) {
                refuse(fileName, "$fileName: required column $column is missing; the package is refused")
            }
        }
        return rawRows
            .drop(headerIndex + 1)
            .filter { row -> row.any { it.isNotBlank() } }
            .mapIndexed { index, row ->
                if (row.size != header.size) {
                    refuse(
                        fileName,
                        "$fileName: data row ${index + 1} has ${row.size} fields, expected ${header.size}; " +
                            "the package is refused",
                    )
                }
                header.zip(row).toMap()
            }
    }

    private fun readCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        fun endField() {
            row.add(field.toString())
            field.clear()
        }

        fun endRow() {
            endField()
            rows.add(row)
            row = mutableListOf()
        }

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes ->
                    when (c) {
                        '"' ->
                            if (i + 1 < text.length && text[i + 1] == '"') {
                                field.append('"')
                                i++
                            } else {
                                inQuotes = false
                            }
                        else -> field.append(c)
                    }
                c == '"' && field.isEmpty() -> inQuotes = true
                c == ',' -> endField()
                c == '\n' -> endRow()
                c == '\r' -> Unit
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            endRow()
        }
        return rows
    }
}

// ----------------------------------------------------------------------
// Minimal JSON reader for the package's manifest / validation / overlay
// companions — just the JSON data model, no Android APIs, so the adapter
// stays a pure core. Malformed input refuses the named file.
// ----------------------------------------------------------------------

private sealed interface JsonValue {
    data class Obj(
        val fields: Map<String, JsonValue>,
    ) : JsonValue {
        fun string(name: String): String? = (fields[name] as? Str)?.value

        fun number(name: String): Double? = (fields[name] as? Num)?.raw?.toDoubleOrNull()

        fun boolean(name: String): Boolean? = (fields[name] as? Bool)?.value

        fun obj(name: String): Obj? = fields[name] as? Obj

        fun array(name: String): Arr? = fields[name] as? Arr
    }

    data class Arr(
        val items: List<JsonValue>,
    ) : JsonValue

    data class Str(
        val value: String,
    ) : JsonValue

    data class Num(
        val raw: String,
    ) : JsonValue

    data class Bool(
        val value: Boolean,
    ) : JsonValue

    data object Null : JsonValue
}

private fun JsonValue.asObject(
    fileName: String,
    what: String,
): JsonValue.Obj =
    this as? JsonValue.Obj
        ?: throw GemEvidencePackageException(fileName, "$fileName: expected a JSON object at $what")

private class JsonParser(
    private val text: String,
    private val fileName: String,
) {
    private var pos = 0

    fun parse(): JsonValue {
        val value = readValue()
        skipWhitespace()
        if (pos != text.length) {
            fail("trailing content after the JSON value")
        }
        return value
    }

    private fun fail(detail: String): Nothing =
        throw GemEvidencePackageException(fileName, "$fileName: invalid JSON at offset $pos: $detail")

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) {
            pos++
        }
    }

    private fun peek(): Char {
        if (pos >= text.length) {
            fail("unexpected end of input")
        }
        return text[pos]
    }

    private fun readValue(): JsonValue {
        skipWhitespace()
        return when (peek()) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> JsonValue.Str(readString())
            't' -> readLiteral("true", JsonValue.Bool(true))
            'f' -> readLiteral("false", JsonValue.Bool(false))
            'n' -> readLiteral("null", JsonValue.Null)
            else -> readNumber()
        }
    }

    private fun readLiteral(
        literal: String,
        value: JsonValue,
    ): JsonValue {
        if (!text.regionMatches(pos, literal, 0, literal.length)) {
            fail("expected $literal")
        }
        pos += literal.length
        return value
    }

    private fun readObject(): JsonValue.Obj {
        pos++
        val fields = mutableMapOf<String, JsonValue>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return JsonValue.Obj(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') {
                fail("expected an object key")
            }
            val key = readString()
            skipWhitespace()
            if (peek() != ':') {
                fail("expected ':' after object key")
            }
            pos++
            fields[key] = readValue()
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return JsonValue.Obj(fields)
                }
                else -> fail("expected ',' or '}' in object")
            }
        }
    }

    private fun readArray(): JsonValue.Arr {
        pos++
        val items = mutableListOf<JsonValue>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return JsonValue.Arr(items)
        }
        while (true) {
            items.add(readValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return JsonValue.Arr(items)
                }
                else -> fail("expected ',' or ']' in array")
            }
        }
    }

    private fun readString(): String {
        pos++
        val builder = StringBuilder()
        while (true) {
            if (pos >= text.length) {
                fail("unterminated string")
            }
            when (val c = text[pos]) {
                '"' -> {
                    pos++
                    return builder.toString()
                }
                '\\' -> {
                    pos++
                    if (pos >= text.length) {
                        fail("unterminated escape")
                    }
                    when (val escaped = text[pos]) {
                        '"' -> builder.append('"')
                        '\\' -> builder.append('\\')
                        '/' -> builder.append('/')
                        'b' -> builder.append('\b')
                        'f' -> builder.append('\u000C')
                        'n' -> builder.append('\n')
                        'r' -> builder.append('\r')
                        't' -> builder.append('\t')
                        'u' -> {
                            if (pos + 4 >= text.length) {
                                fail("truncated unicode escape")
                            }
                            val hex = text.substring(pos + 1, pos + 5)
                            builder.append(hex.toIntOrNull(16)?.toChar() ?: fail("bad unicode escape"))
                            pos += 4
                        }
                        else -> fail("unsupported escape \\$escaped")
                    }
                    pos++
                }
                else -> {
                    builder.append(c)
                    pos++
                }
            }
        }
    }

    private fun readNumber(): JsonValue.Num {
        val start = pos
        while (pos < text.length && text[pos] in "-+0123456789.eE") {
            pos++
        }
        if (pos == start) {
            fail("expected a JSON value")
        }
        return JsonValue.Num(text.substring(start, pos))
    }
}
