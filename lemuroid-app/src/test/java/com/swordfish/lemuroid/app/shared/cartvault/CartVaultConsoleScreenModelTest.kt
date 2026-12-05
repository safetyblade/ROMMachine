package com.swordfish.lemuroid.app.shared.cartvault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartVaultConsoleScreenModelTest {
    private val profile = "profile-1"

    private fun managerWithConsole(): CartVaultManager {
        val manager = CartVaultManager()
        manager.createConsole(profile, ConsoleIdentity("ps2", "pid-ps2", "PlayStation 2"), capacityBytes = null)
        manager.registerVolume(
            profile,
            StorageVolume("vol-1", "", VolumeKind.VIRTUAL_HDD, 4096, profile),
        )
        manager.assignVolume(profile, "vol-1", "ps2")
        return manager
    }

    @Test
    fun byteFormatLabels() {
        assertEquals("512 B", ByteFormat.format(512))
        assertEquals("1.5 KB", ByteFormat.format(1536))
        assertEquals("2.0 MB", ByteFormat.format(2L * 1024 * 1024))
    }

    @Test
    fun volumeFractionAndLabelComeFromManagerAccounting() {
        val manager = managerWithConsole()
        manager.installContent(
            profile,
            InstalledContent("game-1", "vol-1", ContentKind.GAME, "Korath", 1024, null),
        )
        val core = CartVaultConsoleScreenCore(manager)
        val console = core.model(profile).consoles.single()
        val bar = console.volumes.single()
        assertEquals(0.25, bar.fraction, 0.0001)
        assertTrue(bar.label.contains("1.0 KB of 4.0 KB used"))
        assertTrue(bar.label.contains("3.0 KB free"))
    }

    @Test
    fun recognitionLabelRequiresEvidence() {
        val manager = managerWithConsole()
        manager.installContent(
            profile,
            InstalledContent("game-1", "vol-1", ContentKind.GAME, "No Evidence", 100, null),
        )
        manager.installContent(
            profile,
            InstalledContent("game-2", "vol-1", ContentKind.GAME, "Evidenced", 100, null),
            evidence = RecognitionEvidence("game-2", "manual", "id-2", 1L),
        )
        val contents =
            CartVaultConsoleScreenCore(manager)
                .model(profile)
                .consoles
                .single()
                .contents
        assertEquals("Unverified", contents.first { it.contentId == "game-1" }.recognitionLabel)
        assertEquals("Recognised", contents.first { it.contentId == "game-2" }.recognitionLabel)
    }

    @Test
    fun archiveWithActiveSessionRefusalSurfacesVerbatim() {
        val manager = managerWithConsole()
        manager.setActiveSession(profile, "ps2", "session-9")
        val core = CartVaultConsoleScreenCore(manager)
        core.archiveConsole(profile, "ps2")
        assertEquals("Console ps2 has an active session (session-9)", core.model(profile).lastResultText)
    }

    @Test
    fun successfulOperationsLeaveNoResultText() {
        val core = CartVaultConsoleScreenCore(managerWithConsole())
        core.renameConsole(profile, "ps2", "PS2 Slim")
        assertNull(core.model(profile).lastResultText)
        assertEquals(
            "PS2 Slim",
            core
                .model(profile)
                .consoles
                .single()
                .displayName,
        )
    }

    // Elliot Ruling 1 — mandatory negative tests for the evidence ladder.

    private fun coreWithEvidence(evidence: ContentEvidence): CartVaultConsoleScreenCore {
        val manager = managerWithConsole()
        manager.installContent(
            profile,
            InstalledContent(evidence.contentId, "vol-1", ContentKind.GAME, "Ladder Game", 100, null),
        )
        return CartVaultConsoleScreenCore(
            manager = manager,
            evidence = mapOf(evidence.contentId to evidence),
            nowMillis = 100_000L,
            staleAfterMillis = 10_000L,
        )
    }

    @Test
    fun negative_trialMislabelling_unverifiedEntitlementRendersAsTrialNeverFull() {
        val core =
            coreWithEvidence(
                ContentEvidence(
                    contentId = "game-1",
                    ownerProfileId = profile,
                    observedRungs = setOf(EvidenceRung.IDENTITY_MATCH, EvidenceRung.STORAGE_BINDING),
                    entitlementClaim = EntitlementClaim.FULL,
                    evidenceAtMillis = 100_000L,
                ),
            )
        val row =
            core
                .model(profile)
                .consoles
                .single()
                .contents
                .single()
        assertEquals("Recognised", row.recognitionLabel)
        assertEquals(RecognitionEvidenceLadder.TRIAL_UNVERIFIED_LABEL, row.entitlementLabel)
    }

    @Test
    fun negative_crossProfileAccess_otherProfilesEvidenceIsNotUsed() {
        val core =
            coreWithEvidence(
                ContentEvidence(
                    contentId = "game-1",
                    ownerProfileId = "someone-else",
                    observedRungs =
                        setOf(EvidenceRung.IDENTITY_MATCH, EvidenceRung.ENTITLEMENT_VALIDATION),
                    entitlementClaim = EntitlementClaim.FULL,
                    evidenceAtMillis = 100_000L,
                ),
            )
        val row =
            core
                .model(profile)
                .consoles
                .single()
                .contents
                .single()
        // The other profile's evidence is ignored: B2-08 fallback, no entitlement shown.
        assertEquals("Unverified", row.recognitionLabel)
        assertNull(row.entitlementLabel)
        assertNull(row.evidenceRungLabel)
    }

    @Test
    fun negative_staleEvidence_doesNotEstablishCurrentRecognition() {
        val core =
            coreWithEvidence(
                ContentEvidence(
                    contentId = "game-1",
                    ownerProfileId = profile,
                    observedRungs = setOf(EvidenceRung.IDENTITY_MATCH),
                    entitlementClaim = EntitlementClaim.NONE,
                    evidenceAtMillis = 1L,
                ),
            )
        val row =
            core
                .model(profile)
                .consoles
                .single()
                .contents
                .single()
        assertEquals(RecognitionEvidenceLadder.STALE_LABEL, row.recognitionLabel)
    }

    @Test
    fun negative_bootAlone_doesNotEstablishEntitlement() {
        val core =
            coreWithEvidence(
                ContentEvidence(
                    contentId = "game-1",
                    ownerProfileId = profile,
                    observedRungs =
                        setOf(
                            EvidenceRung.FILE_EXISTS,
                            EvidenceRung.ENGINE_REGISTRATION,
                            EvidenceRung.GUEST_BEHAVIOUR,
                        ),
                    entitlementClaim = EntitlementClaim.FULL,
                    evidenceAtMillis = 100_000L,
                ),
            )
        val row =
            core
                .model(profile)
                .consoles
                .single()
                .contents
                .single()
        assertEquals(RecognitionEvidenceLadder.TRIAL_UNVERIFIED_LABEL, row.entitlementLabel)
    }

    @Test
    fun corruptStoreLoadShowsTheRecoveryBanner() {
        val backing = mutableMapOf("cartvault-manager-v1" to "garbage")
        val store = CartVaultStateStore(backing)
        val core = CartVaultConsoleScreenCore.fromStore(store)
        val model = core.model(profile)
        assertTrue(model.recoveredFromCorruption)
        assertEquals(CartVaultConsoleScreenCore.RECOVERY_BANNER, model.recoveryBanner)
        assertTrue(model.consoles.isEmpty())
    }
}
