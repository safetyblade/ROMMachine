package com.swordfish.lemuroid.app.shared.cartvault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionEvidenceLadderTest {
    private val now = 100_000L
    private val staleAfter = 10_000L

    private fun evidence(
        rungs: Set<EvidenceRung>,
        claim: EntitlementClaim = EntitlementClaim.NONE,
        atMillis: Long = now,
        owner: String = "profile-1",
    ) = ContentEvidence("content-1", owner, rungs, claim, atMillis)

    @Test
    fun trialMislabelling_unverifiedEntitlementRendersAsTrialNeverFull() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(
                    rungs =
                        setOf(
                            EvidenceRung.FILE_EXISTS,
                            EvidenceRung.PARSED_METADATA,
                            EvidenceRung.IDENTITY_MATCH,
                            EvidenceRung.STORAGE_BINDING,
                        ),
                    claim = EntitlementClaim.FULL,
                ),
                now,
                staleAfter,
            )
        assertTrue(presentation.recognised)
        assertFalse(presentation.isFullGame)
        assertEquals(RecognitionEvidenceLadder.TRIAL_UNVERIFIED_LABEL, presentation.entitlementLabel)
    }

    @Test
    fun crossProfileAccess_otherProfilesContentIsNotAccessible() {
        val other = evidence(setOf(EvidenceRung.IDENTITY_MATCH), owner = "profile-2")
        assertFalse(RecognitionEvidenceLadder.accessibleTo(other, "profile-1"))
        assertTrue(RecognitionEvidenceLadder.accessibleTo(other, "profile-2"))
    }

    @Test
    fun staleEvidence_doesNotEstablishCurrentRecognition() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(setOf(EvidenceRung.IDENTITY_MATCH), atMillis = now - staleAfter - 1),
                now,
                staleAfter,
            )
        assertFalse(presentation.recognised)
        assertEquals(RecognitionEvidenceLadder.STALE_LABEL, presentation.recognitionLabel)
    }

    @Test
    fun bootAlone_doesNotEstablishEntitlement() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(
                    rungs =
                        setOf(
                            EvidenceRung.FILE_EXISTS,
                            EvidenceRung.ENGINE_REGISTRATION,
                            EvidenceRung.GUEST_BEHAVIOUR,
                        ),
                    claim = EntitlementClaim.FULL,
                ),
                now,
                staleAfter,
            )
        assertFalse(presentation.isFullGame)
        assertEquals(RecognitionEvidenceLadder.TRIAL_UNVERIFIED_LABEL, presentation.entitlementLabel)
    }

    @Test
    fun validatedFullClaimIsTheOnlyFullGamePresentation() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(
                    rungs = setOf(EvidenceRung.IDENTITY_MATCH, EvidenceRung.ENTITLEMENT_VALIDATION),
                    claim = EntitlementClaim.FULL,
                ),
                now,
                staleAfter,
            )
        assertTrue(presentation.isFullGame)
        assertEquals(RecognitionEvidenceLadder.FULL_LABEL, presentation.entitlementLabel)
    }

    @Test
    fun trialClaimStaysLabelledTrialEvenWithValidation() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(
                    rungs = setOf(EvidenceRung.IDENTITY_MATCH, EvidenceRung.ENTITLEMENT_VALIDATION),
                    claim = EntitlementClaim.TRIAL,
                ),
                now,
                staleAfter,
            )
        assertFalse(presentation.isFullGame)
        assertEquals(RecognitionEvidenceLadder.TRIAL_LABEL, presentation.entitlementLabel)
        assertTrue(presentation.recognised)
    }

    @Test
    fun recognitionNeverImpliesEntitlement() {
        val presentation =
            RecognitionEvidenceLadder.present(
                evidence(setOf(EvidenceRung.IDENTITY_MATCH, EvidenceRung.STORAGE_BINDING)),
                now,
                staleAfter,
            )
        assertTrue(presentation.recognised)
        assertFalse(presentation.isFullGame)
        assertEquals(EvidenceRung.STORAGE_BINDING, presentation.highestRung)
    }
}
