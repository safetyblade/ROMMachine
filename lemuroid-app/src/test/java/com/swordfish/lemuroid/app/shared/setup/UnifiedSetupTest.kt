package com.swordfish.lemuroid.app.shared.setup

import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSetupTest {
    private fun choice(
        id: String,
        kinds: List<VolumeKind> = listOf(VolumeKind.VIRTUAL_HDD),
    ) = ConsoleSetupChoice(ConsoleIdentity(id, "persistent-$id", "Console $id"), kinds)

    private fun completedSession(): UnifiedSetupSession {
        val session = UnifiedSetupSession()
        session.completeConsoles(listOf(choice("ps2")))
        session.completeStorage()
        session.completeDeviceFit(acknowledged = true)
        session.completeSystems(setOf("ps3"))
        return session
    }

    @Test
    fun fullFlowCompletesInOrderAndProducesRecord() {
        val session = completedSession()
        val outcome = session.finish(nowEpochMs = 42L)
        assertTrue(outcome is SetupOutcome.Completed)
        val record = (outcome as SetupOutcome.Completed).record
        assertEquals(42L, record.completedAtEpochMs)
        assertEquals(listOf("ps2"), record.consoles.map { it.console.consoleId })
        assertEquals(setOf("ps3"), record.excludedSystems)
        assertTrue(record.deviceFitAcknowledged)
    }

    @Test
    fun emptyConsoleSelectionIsRejectedAndSessionUnchanged() {
        val session = UnifiedSetupSession()
        val outcome = session.completeConsoles(emptyList())
        assertTrue(outcome is SetupOutcome.Rejected)
        assertEquals(SetupStep.CONSOLES, session.draft().currentStep)
        assertTrue(session.draft().completedSteps.isEmpty())
    }

    @Test
    fun duplicateConsoleSelectionIsRejected() {
        val session = UnifiedSetupSession()
        val outcome = session.completeConsoles(listOf(choice("ps2"), choice("ps2")))
        assertTrue(outcome is SetupOutcome.Rejected)
    }

    @Test
    fun storageStepRequiresVolumeForEveryConsole() {
        val session = UnifiedSetupSession()
        session.completeConsoles(listOf(choice("ps2", kinds = emptyList())))
        assertTrue(session.completeStorage() is SetupOutcome.Rejected)
    }

    @Test
    fun stepsCannotBeSkipped() {
        val session = UnifiedSetupSession()
        assertTrue(session.completeStorage() is SetupOutcome.Rejected)
        assertTrue(session.completeDeviceFit(acknowledged = true) is SetupOutcome.Rejected)
        assertTrue(session.completeSystems(emptySet()) is SetupOutcome.Rejected)
    }

    @Test
    fun finishReportsMissingSteps() {
        val session = UnifiedSetupSession()
        session.completeConsoles(listOf(choice("ps2")))
        val outcome = session.finish(nowEpochMs = 1L)
        assertTrue(outcome is SetupOutcome.Incomplete)
        assertEquals(
            listOf(SetupStep.STORAGE, SetupStep.DEVICE_FIT, SetupStep.SYSTEMS),
            (outcome as SetupOutcome.Incomplete).missing,
        )
    }

    @Test
    fun cancelDiscardsTheSession() {
        val session = completedSession()
        assertEquals(SetupOutcome.Cancelled, session.cancel())
        assertEquals(SetupOutcome.Cancelled, session.finish(nowEpochMs = 1L))
    }

    @Test
    fun recordCodecRoundTrips() {
        val record =
            SetupRecord(
                consoles = listOf(choice("ps2"), choice("gc", listOf(VolumeKind.MEMORY_CARD, VolumeKind.VIRTUAL_NAND))),
                deviceFitAcknowledged = true,
                excludedSystems = setOf("ps3", "n3ds"),
                completedAtEpochMs = 123456789L,
            )
        assertEquals(record, UnifiedSetupCodec.decodeRecord(UnifiedSetupCodec.encodeRecord(record)))
    }

    @Test
    fun draftCodecRoundTrips() {
        val draft =
            SetupDraft(
                completedSteps = setOf(SetupStep.CONSOLES, SetupStep.STORAGE),
                consoles = listOf(choice("ps2")),
                deviceFitAcknowledged = false,
                excludedSystems = setOf("ps3"),
                currentStep = SetupStep.DEVICE_FIT,
            )
        assertEquals(draft, UnifiedSetupCodec.decodeDraft(UnifiedSetupCodec.encodeDraft(draft)))
    }

    @Test
    fun corruptPersistedStateDecodesToNullInsteadOfCrashing() {
        assertNull(UnifiedSetupCodec.decodeRecord("not a record"))
        assertNull(UnifiedSetupCodec.decodeRecord(null))
        assertNull(UnifiedSetupCodec.decodeDraft("version=v1\nkind=draft\ncurrentStep=NOPE"))
    }

    @Test
    fun codecSeparatorsInNamesSurviveRoundTrip() {
        val tricky = ConsoleSetupChoice(ConsoleIdentity("ps|2", "per=sistent", "A|B=C"), listOf(VolumeKind.VIRTUAL_HDD))
        val record = SetupRecord(listOf(tricky), false, emptySet(), 7L)
        assertEquals(record, UnifiedSetupCodec.decodeRecord(UnifiedSetupCodec.encodeRecord(record)))
    }
}
