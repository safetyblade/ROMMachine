package com.swordfish.lemuroid.app.shared.game.pc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcJourneyProgressTest {
    // Shandalar (Korath), the PREP-05 primary owner acceptance title: the
    // journey shape is the full PcJourney step order over its folder bundle.
    private val shandalarFiles = listOf("Shandalar.exe", "CARDS.DAT", "SOUND/INTRO.WAV", "SAVE/GAME1.SAV")

    private fun shandalarState(steps: List<PcJourneyStep>) =
        PcJourneyProgressState(
            cartridgeId = "shandalar",
            completedSteps = steps,
            workingDirectory = "pc/shandalar",
            selectedExecutable = "Shandalar.exe",
            expectedFiles = shandalarFiles,
        )

    private class MemoryStorage : PcJourneyProgressStorage {
        val values = mutableMapOf<String, String>()

        override fun read(cartridgeId: String): String? = values[cartridgeId]

        override fun write(
            cartridgeId: String,
            encoded: String,
        ) {
            values[cartridgeId] = encoded
        }

        override fun remove(cartridgeId: String) {
            values.remove(cartridgeId)
        }
    }

    @Test
    fun progressReportsCurrentStepAndNextActionInUserTerms() {
        val progress =
            PcJourneyProgress.from(
                shandalarState(listOf(PcJourneyStep.CONTENT_SELECTED, PcJourneyStep.CARTRIDGE_CREATED)),
            )
        assertEquals(PcJourneyStep.RUNTIME_PROVISIONED, progress.currentStep)
        assertEquals("Set up the Windows runtime", progress.nextAction)
    }

    @Test
    fun codecRoundTripsTheShandalarJourneyShape() {
        val state = shandalarState(PcJourneyStep.entries.take(6))
        assertEquals(state, PcJourneyProgressCodec.decode(PcJourneyProgressCodec.encode(state)))
    }

    @Test
    fun codecRejectsCorruptAndOutOfOrderStates() {
        assertNull(PcJourneyProgressCodec.decode("not a journey"))
        assertNull(PcJourneyProgressCodec.decode("PCJOURNEY_V1\ncartridge\tshandalar\nsteps\tRESUMED"))
    }

    @Test
    fun repositorySurvivesReloadThroughStorage() {
        val repository = PcJourneyProgressRepository(MemoryStorage())
        val state = shandalarState(PcJourneyStep.entries.take(5))
        repository.save(state)
        assertEquals(state, repository.load("shandalar"))
        repository.clear("shandalar")
        assertNull(repository.load("shandalar"))
    }

    @Test
    fun resumeCheckPassesWhenBundleMatchesRecordedState() {
        val state = shandalarState(PcJourneyStep.entries.take(6))
        val check = PcJourneyResumeChecker.check(state, PcBundleListing(shandalarFiles.toSet()))
        assertEquals(PcResumeKind.RESUME, check.kind)
        assertEquals(PcJourneyStep.COLD_REOPENED, check.resumeFromStep)
        assertTrue(check.missingPaths.isEmpty())
    }

    @Test
    fun resumeCheckReportsRecoveryNamingMissingFilesAndKeepsProgress() {
        val state = shandalarState(PcJourneyStep.entries.take(6))
        val present = shandalarFiles - "SAVE/GAME1.SAV"
        val check = PcJourneyResumeChecker.check(state, PcBundleListing(present.toSet()))
        assertEquals(PcResumeKind.RECOVERY, check.kind)
        assertEquals(listOf("SAVE/GAME1.SAV"), check.missingPaths)
        assertTrue(check.message.contains("SAVE/GAME1.SAV"))
        // The check is pure: the recorded state is untouched by a failed check.
        assertEquals(PcJourneyStep.entries.take(6), state.completedSteps)
    }

    @Test
    fun resumeCheckBeforeCartridgeCreationDoesNotDemandBundleFiles() {
        val state = shandalarState(listOf(PcJourneyStep.CONTENT_SELECTED))
        val check = PcJourneyResumeChecker.check(state, PcBundleListing(emptySet()))
        assertEquals(PcResumeKind.RESUME, check.kind)
        assertEquals(PcJourneyStep.CARTRIDGE_CREATED, check.resumeFromStep)
    }

    @Test
    fun resumeCheckWithNoRecordedProgressIsNotStarted() {
        val check = PcJourneyResumeChecker.check(null, PcBundleListing(emptySet()))
        assertEquals(PcResumeKind.NOT_STARTED, check.kind)
        assertEquals(PcJourneyStep.CONTENT_SELECTED, check.resumeFromStep)
    }

    @Test
    fun completedShandalarJourneyReportsComplete() {
        val progress = PcJourneyProgress.from(shandalarState(PcJourneyStep.entries))
        assertTrue(progress.isComplete)
        assertNull(progress.currentStep)
        assertEquals("Journey complete", progress.nextAction)
    }
}
