package com.swordfish.lemuroid.app.shared.cartvault

/*
 * B3-05d screen-core copy of the B3-08 service-layer evidence model
 * (RecognitionEvidenceLadder.kt on branch b3-08-recognition-evidence, same
 * B2-08 base). This screen's stack cannot include b3-08, so the identical
 * model shape lives here for the screen to consume; b3-08 holds the
 * service-layer version for integration, and the two must be reconciled
 * there — the rules below are Elliot's evidence-ladder ruling, verbatim in
 * behaviour:
 *
 * Recognition and entitlement are INDEPENDENT dimensions, presented as a
 * ladder: file exists → valid parsed metadata → matching content identity →
 * verified virtual storage binding → engine-observed registration →
 * legitimate entitlement validation where supported → actual guest
 * behaviour. A trial stays labelled a trial (full-game presentation needs
 * the FULL claim AND the entitlement-validation rung; boot-alone never
 * establishes entitlement), recognised content never implies full-game
 * access, stale evidence does not establish current recognition, and
 * another profile's content never becomes accessible.
 */

/** One rung of the evidence ladder, in order. */
enum class EvidenceRung {
    FILE_EXISTS,
    PARSED_METADATA,
    IDENTITY_MATCH,
    STORAGE_BINDING,
    ENGINE_REGISTRATION,
    ENTITLEMENT_VALIDATION,
    GUEST_BEHAVIOUR,
}

/** What entitlement is claimed for the content, before validation. */
enum class EntitlementClaim { NONE, TRIAL, FULL }

/** The evidence held for one installed content item, owned by one profile. */
data class ContentEvidence(
    val contentId: String,
    val ownerProfileId: String,
    val observedRungs: Set<EvidenceRung>,
    val entitlementClaim: EntitlementClaim,
    val evidenceAtMillis: Long,
)

/** How the evidence may be presented: recognition and entitlement, independently. */
data class EvidencePresentation(
    val highestRung: EvidenceRung?,
    val recognised: Boolean,
    val recognitionLabel: String,
    val entitlementLabel: String,
    val isFullGame: Boolean,
)

object RecognitionEvidenceLadder {
    const val STALE_LABEL = "Unverified — evidence is out of date"
    const val UNVERIFIED_LABEL = "Unverified"
    const val RECOGNISED_LABEL = "Recognised"
    const val TRIAL_LABEL = "Trial"
    const val TRIAL_UNVERIFIED_LABEL = "Trial — entitlement not verified"
    const val FULL_LABEL = "Full game"

    /** Access is ownership: another profile's content is never accessible to this profile. */
    fun accessibleTo(
        evidence: ContentEvidence,
        profileId: String,
    ): Boolean = evidence.ownerProfileId == profileId

    fun present(
        evidence: ContentEvidence,
        nowMillis: Long,
        staleAfterMillis: Long,
    ): EvidencePresentation {
        val highest = EvidenceRung.entries.lastOrNull { it in evidence.observedRungs }
        val fresh = nowMillis - evidence.evidenceAtMillis <= staleAfterMillis
        val recognised = fresh && EvidenceRung.IDENTITY_MATCH in evidence.observedRungs
        val recognitionLabel =
            when {
                recognised -> RECOGNISED_LABEL
                !fresh && evidence.observedRungs.isNotEmpty() -> STALE_LABEL
                else -> UNVERIFIED_LABEL
            }
        val validatedFull =
            evidence.entitlementClaim == EntitlementClaim.FULL &&
                EvidenceRung.ENTITLEMENT_VALIDATION in evidence.observedRungs
        val entitlementLabel =
            when {
                validatedFull -> FULL_LABEL
                evidence.entitlementClaim == EntitlementClaim.TRIAL -> TRIAL_LABEL
                else -> TRIAL_UNVERIFIED_LABEL
            }
        return EvidencePresentation(
            highestRung = highest,
            recognised = recognised,
            recognitionLabel = recognitionLabel,
            entitlementLabel = entitlementLabel,
            isFullGame = validatedFull,
        )
    }
}
