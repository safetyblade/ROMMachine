package com.swordfish.lemuroid.app.shared.cartvault

/*
 * B3-08: service-layer recognition & entitlement evidence model for
 * CARTVAULT, implementing Elliot's evidence-ladder ruling over B2-08.
 *
 * Recognition and entitlement are INDEPENDENT dimensions, and each is
 * presented as a ladder of observed evidence, lowest rung first:
 *
 *  1. FILE_EXISTS — a file is present in the volume;
 *  2. PARSED_METADATA — its metadata parsed as valid;
 *  3. IDENTITY_MATCH — the parsed identity matches the content identity;
 *  4. STORAGE_BINDING — a verified binding to virtual storage exists;
 *  5. ENGINE_REGISTRATION — an engine has observed/registered the content;
 *  6. ENTITLEMENT_VALIDATION — legitimate entitlement was validated, where
 *     the platform supports it;
 *  7. GUEST_BEHAVIOUR — the guest actually behaved (booted/played).
 *
 * Binding presentation rules:
 *  - a trial stays labelled a trial: content is presented as a full game
 *    ONLY when the entitlement claim is FULL *and* the ENTITLEMENT_VALIDATION
 *    rung was observed. Anything else — an unverified claim, a claim with no
 *    validation rung, engine registration or guest behaviour alone — renders
 *    as a trial. Boot-alone never establishes entitlement.
 *  - recognised content never implies full-game access: recognition is
 *    decided by the identity rungs alone and says nothing about entitlement.
 *  - evidence is only as good as its freshness: evidence older than the
 *    caller's staleness bound does not establish CURRENT recognition.
 *  - access is per-profile: another profile's content never becomes
 *    accessible, however strong its evidence is.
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
        // Full-game presentation needs BOTH the claim and the validation rung.
        // Engine registration or guest behaviour alone never establishes it.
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
