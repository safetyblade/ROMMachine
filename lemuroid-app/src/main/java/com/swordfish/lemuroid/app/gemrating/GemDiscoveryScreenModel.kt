package com.swordfish.lemuroid.app.gemrating

/*
 * B3-05g: pure row-presentation core for the GEM Discovery screen, over the
 * B2-12 [GemDiscoverySurfaceModel]. The licensing gate lives in the service
 * ([GemDiscoveryEligibility]); this core renders EXACTLY what the model
 * holds and invents nothing:
 *
 *  - an entry with no eligible score renders "Unrated" — never a synthesised
 *    number, never the raw source score;
 *  - UVL identity metadata renders as a metadata badge only ("UVL identity
 *    match") and never carries a score;
 *  - an eligible score renders as recorded.
 *
 * Recommendation provenance (Roxy): every section labels its basis — Top
 * Rated is measured evidence (validated, production-eligible scores),
 * Recently Played is the player's own activity, Because You Played is
 * inferred from that activity. The basis label is part of the model so no
 * renderer can present a recommendation without it.
 */

/** One discovery row, fully labelled. */
data class GemDiscoveryRowModel(
    val title: String,
    val systemLabel: String,
    val scoreLabel: String,
    val classificationLabel: String?,
    val badgeLabel: String?,
)

data class GemDiscoverySectionModel(
    val heading: String,
    val basisLabel: String,
    val rows: List<GemDiscoveryRowModel>,
)

data class GemDiscoveryScreenModel(
    val sections: List<GemDiscoverySectionModel>,
    val isEmpty: Boolean,
    val emptyText: String?,
    val firstUseNote: String?,
)

object GemDiscoveryScreenPresentation {
    const val UNRATED_LABEL = "Unrated"
    const val UVL_BADGE_LABEL = "UVL identity match"
    const val EMPTY_TEXT = "Nothing to discover yet — play some games and check back."

    /** The score exactly as the service recorded it, or Unrated. No other outcome exists. */
    fun scoreLabel(entry: GemDiscoveryEntry): String = entry.eligibleScore?.toString() ?: UNRATED_LABEL

    /** UVL identity metadata is a badge only; it never attaches a score to the row. */
    fun badgeLabel(entry: GemDiscoveryEntry): String? = if (entry.uvlIdentityMetadata != null) UVL_BADGE_LABEL else null

    fun row(entry: GemDiscoveryEntry): GemDiscoveryRowModel =
        GemDiscoveryRowModel(
            title = entry.title,
            systemLabel = entry.systemId,
            scoreLabel = scoreLabel(entry),
            classificationLabel = entry.classification,
            badgeLabel = badgeLabel(entry),
        )

    /** The provenance basis of a section, stated in user terms. */
    fun basisLabel(kind: GemDiscoverySection.Kind): String =
        when (kind) {
            GemDiscoverySection.Kind.TOP_RATED -> "Based on measured evidence: validated ratings"
            GemDiscoverySection.Kind.RECENTLY_PLAYED -> "Based on your own play activity"
            GemDiscoverySection.Kind.BECAUSE_YOU_PLAYED -> "Inferred from what you played"
        }

    fun screenModel(
        model: GemDiscoverySurfaceModel,
        firstUseNoteDismissed: Boolean = false,
    ): GemDiscoveryScreenModel {
        val sections =
            model.sections.map { section ->
                GemDiscoverySectionModel(
                    heading = section.heading,
                    basisLabel = basisLabel(section.kind),
                    rows = section.entries.map(::row),
                )
            }
        return GemDiscoveryScreenModel(
            sections = sections,
            isEmpty = sections.isEmpty(),
            emptyText = if (sections.isEmpty()) EMPTY_TEXT else null,
            firstUseNote =
                if (firstUseNoteDismissed || sections.isEmpty()) {
                    null
                } else {
                    "Discovery only shows ratings that passed the production eligibility gate; " +
                        "everything else is shown as Unrated."
                },
        )
    }
}
