package com.swordfish.lemuroid.app.shared.devicefit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSetupTest {
    @Test
    fun firstInstallJourneyCompletesInOrderAndApplies() {
        var draft = UnifiedSetupDraft.firstInstall(SetupEntry.RECOMMENDED, "rev-1")
        for (stage in UnifiedStage.journey) {
            draft = draft.complete(stage, mapOf("${stage.name}.done" to "yes"))
        }
        assertTrue(draft.isFinished)
        val applied = draft.apply("rev-1", authorised = true, completedAtMillis = 1000L)
        assertTrue(applied != null)
        assertEquals(SetupEntry.RECOMMENDED, applied!!.first.entry)
        assertEquals("yes", applied.second["WELCOME.done"])
    }

    @Test
    fun skipEntryProducesRecordWithNoChanges() {
        val record = UnifiedSetupDraft.skippedRecord(42L)
        assertEquals(SetupEntry.SKIP, record.entry)
        assertTrue(record.appliedKeys.isEmpty())
    }

    @Test
    fun optionalStagesSkippableAndResumable() {
        var draft = UnifiedSetupDraft.firstInstall(SetupEntry.CUSTOM)
        draft = draft.complete(UnifiedStage.WELCOME)
        draft = draft.skip(UnifiedStage.PROFILES)
        draft = draft.skip(UnifiedStage.DEVICE_FIT)
        assertEquals(UnifiedStage.SYSTEM_SELECTION, draft.resumeStage())
        // Resume after a simulated restart: codec round-trip preserves position.
        val restored = UnifiedSetupCodec.decodeDraft(UnifiedSetupCodec.encodeDraft(draft))
        assertEquals(draft, restored)
        assertEquals(UnifiedStage.SYSTEM_SELECTION, restored!!.resumeStage())
    }

    @Test
    fun nonSkippableStageCannotBeSkipped() {
        val draft = UnifiedSetupDraft.firstInstall(SetupEntry.CUSTOM)
        var threw = false
        try {
            draft.skip(UnifiedStage.WELCOME)
        } catch (expected: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun cancelDiscardsOnlyUncommittedChoices() {
        val committed = mapOf("VISUAL_PREFERENCES.preset" to "ORIGINAL")
        var draft = UnifiedSetupDraft.rerun(SetupEntry.CUSTOM, committed)
        draft = draft.complete(UnifiedStage.VISUAL_PREFERENCES, mapOf("VISUAL_PREFERENCES.preset" to "ENHANCED"))
        assertEquals(setOf("VISUAL_PREFERENCES.preset"), draft.changedKeys())
        assertEquals(committed, draft.cancel())
    }

    @Test
    fun rerunSetupPrepopulatesAndIsNotAFactoryReset() {
        val committed = mapOf("GAME_SOURCES.folder" to "granted", "PROFILES.active" to "manager")
        val draft = UnifiedSetupDraft.rerun(SetupEntry.CUSTOM, committed)
        assertEquals(committed, draft.choices)
        assertTrue(draft.changedKeys().isEmpty())
    }

    @Test
    fun applyRequiresReviewAuthorisationAndCurrentRevision() {
        var draft = UnifiedSetupDraft.firstInstall(SetupEntry.CUSTOM, "rev-1")
        draft = draft.complete(UnifiedStage.WELCOME)
        assertNull(draft.apply("rev-1", authorised = true, completedAtMillis = 1L))
        for (stage in UnifiedStage.journey) draft = draft.complete(stage)
        assertNull(draft.apply("rev-1", authorised = false, completedAtMillis = 1L))
        assertNull(draft.apply("rev-2", authorised = true, completedAtMillis = 1L))
        assertTrue(draft.apply("rev-1", authorised = true, completedAtMillis = 1L) != null)
    }

    @Test
    fun revisitSingleStageKeepsOtherStages() {
        var draft = UnifiedSetupDraft.firstInstall(SetupEntry.CUSTOM)
        draft = draft.complete(UnifiedStage.WELCOME).complete(UnifiedStage.PROFILES)
        val revisited = draft.revisit(UnifiedStage.PROFILES)
        assertEquals(UnifiedStage.PROFILES, revisited.currentStage)
        assertEquals(draft.completedStages, revisited.completedStages)
    }

    @Test
    fun corruptCodecInputDecodesToNull() {
        assertNull(UnifiedSetupCodec.decodeDraft("not a draft"))
        assertNull(UnifiedSetupCodec.decodeDraft(null))
        assertNull(UnifiedSetupCodec.decodeRecord("v=99\nentry=SKIP\nat=1"))
    }

    @Test
    fun recordCodecRoundTrips() {
        val record = SetupRecord(123L, SetupEntry.CUSTOM, setOf("a.b", "c|d"))
        assertEquals(record, UnifiedSetupCodec.decodeRecord(UnifiedSetupCodec.encodeRecord(record)))
    }

    @Test
    fun reviewDraftMarksOnlyChangedStages() {
        var draft =
            UnifiedSetupDraft.rerun(
                SetupEntry.CUSTOM,
                mapOf("VISUAL_PREFERENCES.preset" to "ORIGINAL"),
                "rev-1",
            )
        draft =
            draft
                .complete(UnifiedStage.VISUAL_PREFERENCES, mapOf("VISUAL_PREFERENCES.preset" to "ENHANCED"))
                .skip(UnifiedStage.BIOS_FIRMWARE)
        val review = draft.toReviewDraft()
        assertEquals(setOf(SetupStage.VISUALS), review.changedStages())
        assertTrue(review.reviewable("rev-1", authorised = true))
    }
}
