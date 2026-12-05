package com.swordfish.lemuroid.app.gemrating

/**
 * PREP-06 foundation: GEM merge + completeness rules that preserve the invariants already
 * established in #417 — personal ratings stay under player control, source provenance is
 * never dropped, and identity is keyed by disc identity, never by cartridge UUID.
 * This lane deliberately performs no ratings acquisition (GEM-RANK-03 runs separately).
 */

enum class RatingSource { PERSONAL, CRITIC_OVERLAY, REDUMP_METADATA }

data class GemRatingRecord(
    val discIdentity: String,
    val personalRating: Int?,
    val criticRating: Double?,
    val provenance: Set<RatingSource>,
    val classification: String?,
)

object GemProvenanceMerge {
    /**
     * Merge an incoming overlay record into the stored record for the same disc identity.
     * The overlay may add critic data and provenance; it may never overwrite a personal
     * rating or a classification the player/data layer already holds.
     */
    fun merge(
        stored: GemRatingRecord,
        incoming: GemRatingRecord,
    ): GemRatingRecord {
        require(stored.discIdentity == incoming.discIdentity) { "Disc identity mismatch" }
        return GemRatingRecord(
            discIdentity = stored.discIdentity,
            personalRating = stored.personalRating ?: incoming.personalRating,
            criticRating = incoming.criticRating ?: stored.criticRating,
            provenance = stored.provenance + incoming.provenance,
            classification = stored.classification ?: incoming.classification,
        )
    }

    /** Catalogue completeness: fraction of records carrying each evidence kind, 0.0–1.0. */
    fun completeness(records: List<GemRatingRecord>): Map<RatingSource, Double> {
        if (records.isEmpty()) return RatingSource.entries.associateWith { 0.0 }
        return RatingSource.entries.associateWith { source ->
            records.count { source in it.provenance }.toDouble() / records.size
        }
    }

    fun unclassified(records: List<GemRatingRecord>): List<GemRatingRecord> =
        records.filter { it.classification == null }
}
