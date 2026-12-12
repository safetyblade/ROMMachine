package com.swordfish.lemuroid.app.shared.setup

import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSetupScreenStateTest {
    /** In-memory text seam standing in for UnifiedSetupStore's SharedPreferences. */
    private class MemoryDraftStore {
        var text: String? = null
    }

    private fun coordinator(store: MemoryDraftStore): UnifiedSetupScreenState =
        UnifiedSetupScreenState(
            loadDraftText = { store.text },
            saveDraftText = { text -> store.text = text },
            clearDraftText = { store.text = null },
        )

    private fun coordinatorWithConsole(store: MemoryDraftStore): UnifiedSetupScreenState {
        val state = coordinator(store)
        state.toggleConsole("ps2", "PlayStation 2", "cartdeck-console-ps2")
        state.continueStep(nowEpochMs = 1L)
        state.setVolumeKinds("ps2", listOf(VolumeKind.VIRTUAL_HDD))
        state.continueStep(nowEpochMs = 1L)
        return state
    }

    @Test
    fun continueAdvancesThroughStepsInOrder() {
        val store = MemoryDraftStore()
        val state = coordinatorWithConsole(store)
        assertEquals(SetupStep.DEVICE_FIT, state.currentStep)
        state.acknowledgeDeviceFit()
        assertTrue(state.continueStep(nowEpochMs = 1L) is SetupOutcome.Advanced)
        assertEquals(SetupStep.SYSTEMS, state.currentStep)
        state.excludeSystem("ps3")
        assertTrue(state.continueStep(nowEpochMs = 1L) is SetupOutcome.Advanced)
        assertEquals(SetupStep.REVIEW, state.currentStep)
    }

    @Test
    fun rejectionKeepsStateAndExposesError() {
        val store = MemoryDraftStore()
        val state = coordinator(store)
        val outcome = state.continueStep(nowEpochMs = 1L)
        assertTrue(outcome is SetupOutcome.Rejected)
        assertEquals("Select at least one console", state.error)
        assertEquals(SetupStep.CONSOLES, state.currentStep)
        assertNull(store.text)
    }

    @Test
    fun storageRejectionWhenNoVolumeKindPicked() {
        val store = MemoryDraftStore()
        val state = coordinator(store)
        state.toggleConsole("ps2", "PlayStation 2", "cartdeck-console-ps2")
        state.continueStep(nowEpochMs = 1L)
        val outcome = state.continueStep(nowEpochMs = 1L)
        assertTrue(outcome is SetupOutcome.Rejected)
        assertEquals(SetupStep.STORAGE, state.currentStep)
        assertNotNull(state.error)
    }

    @Test
    fun draftPersistedOnAdvanceAndClearedOnFinish() {
        val store = MemoryDraftStore()
        val state = coordinatorWithConsole(store)
        assertNotNull(store.text)
        val persisted = UnifiedSetupCodec.decodeDraft(store.text)
        assertEquals(setOf(SetupStep.CONSOLES, SetupStep.STORAGE), persisted?.completedSteps)
        state.acknowledgeDeviceFit()
        state.continueStep(nowEpochMs = 1L)
        state.continueStep(nowEpochMs = 1L)
        val outcome = state.continueStep(nowEpochMs = 99L)
        assertTrue(outcome is SetupOutcome.Completed)
        assertEquals(99L, state.completedRecord?.completedAtEpochMs)
        assertNull(store.text)
    }

    @Test
    fun resumeFromPersistedDraftRestoresStepAndSelection() {
        val store = MemoryDraftStore()
        coordinatorWithConsole(store)
        val resumed = coordinator(store)
        assertTrue(resumed.resumedFromDraft)
        assertEquals(SetupStep.DEVICE_FIT, resumed.currentStep)
        assertEquals(listOf("ps2"), resumed.selectedConsoles.map { it.console.consoleId })
        assertEquals(
            listOf(VolumeKind.VIRTUAL_HDD),
            resumed.selectedConsoles.single().volumeKinds,
        )
    }

    @Test
    fun restartDiscardsDraftAndStartsFresh() {
        val store = MemoryDraftStore()
        val state = coordinatorWithConsole(store)
        state.restart()
        assertNull(store.text)
        assertFalse(state.persistedDraftExists())
        assertEquals(SetupStep.CONSOLES, state.currentStep)
        assertTrue(state.selectedConsoles.isEmpty())
        assertNull(state.error)
    }

    @Test
    fun repeatSetupUsesCompletedConsoleChoicesAndLiveExclusions() {
        val console =
            UnifiedSetupConsoleDefaults.choice(
                UnifiedSetupConsoleDefaults.option("ps2", "PlayStation 2"),
            ).copy(volumeKinds = listOf(VolumeKind.VIRTUAL_HDD))
        val record = SetupRecord(listOf(console), true, setOf("old"), 1L)
        val initial = setupInitialDraft(record, setOf("current"))
        val store = MemoryDraftStore()
        val state =
            UnifiedSetupScreenState(
                loadDraftText = { store.text },
                saveDraftText = { store.text = it },
                clearDraftText = { store.text = null },
                initialDraft = initial,
            )

        assertEquals(SetupStep.CONSOLES, state.currentStep)
        assertEquals(listOf(console), state.selectedConsoles)
        assertEquals(setOf("current"), state.excludedSystems)
        assertFalse(state.deviceFitAcknowledged)
        state.continueStep()
        state.continueStep()
        state.acknowledgeDeviceFit()
        state.continueStep()
        state.continueStep()
        state.continueStep(nowEpochMs = 2L)

        assertEquals(listOf(console), state.completedRecord?.consoles)
        assertEquals(setOf("current"), state.completedRecord?.excludedSystems)
    }

    @Test
    fun repeatSetupResumesDraftAndRestartReturnsToCurrentConfiguration() {
        val store = MemoryDraftStore()
        coordinatorWithConsole(store)
        val persisted = store.text
        val initial = setupInitialDraft(null, setOf("current"))
        val state =
            UnifiedSetupScreenState(
                loadDraftText = { store.text },
                saveDraftText = { store.text = it },
                clearDraftText = { store.text = null },
                initialDraft = initial,
            )

        assertTrue(state.resumedFromDraft)
        assertEquals(SetupStep.DEVICE_FIT, state.currentStep)
        assertEquals(persisted, store.text)
        state.restart()
        assertNull(store.text)
        assertEquals(SetupStep.CONSOLES, state.currentStep)
        assertEquals(setOf("current"), state.excludedSystems)
    }

    @Test
    fun incompleteEditsAndManualChoicesSurviveReopen() {
        val store = MemoryDraftStore()
        val initial = setupInitialDraft(null, emptySet(), baseRevision = "revision-1")

        fun open() =
            UnifiedSetupScreenState(
                loadDraftText = { store.text },
                saveDraftText = { store.text = it },
                clearDraftText = { store.text = null },
                initialDraft = initial,
            )

        val first = open()
        first.toggleConsole("ps2", "PS2", "cartdeck-console-ps2")
        assertEquals(SetupStep.CONSOLES, open().currentStep)
        assertTrue(open().isSelected("ps2"))
        first.continueStep()
        first.setVolumeKinds("ps2", listOf(VolumeKind.VIRTUAL_HDD))
        assertEquals(listOf(VolumeKind.VIRTUAL_HDD), open().selectedConsoles.single().volumeKinds)
        first.continueStep()
        first.setManualChoice("ps2", "play")
        val resumed = open()
        assertEquals(mapOf("ps2" to "play"), resumed.draft.manualChoices)
        resumed.setManualChoice("ps2", null)
        assertTrue(open().draft.manualChoices.isEmpty())
        resumed.continueStep()
        resumed.excludeSystem("ps3")
        assertEquals(setOf("ps3"), open().excludedSystems)
    }

    @Test
    fun changedRevisionRejectsCompletionAndRestartUsesLatestState() {
        val store = MemoryDraftStore()
        var current = setupInitialDraft(null, emptySet(), baseRevision = "revision-1")
        val state =
            UnifiedSetupScreenState(
                loadDraftText = { store.text },
                saveDraftText = { store.text = it },
                clearDraftText = { store.text = null },
                initialDraft = current,
                currentInitialDraft = { current },
            )
        state.toggleConsole("ps2", "PS2", "cartdeck-console-ps2")
        state.continueStep()
        state.setVolumeKinds("ps2", listOf(VolumeKind.VIRTUAL_HDD))
        repeat(3) { state.continueStep() }
        assertEquals(SetupStep.REVIEW, state.currentStep)
        current = setupInitialDraft(null, setOf("ps3"), baseRevision = "revision-2")
        assertTrue(state.continueStep() is SetupOutcome.Rejected)
        assertNotNull(store.text)
        assertNull(state.completedRecord)
        state.restart()
        assertEquals("revision-2", state.draft.baseRevision)
        assertEquals(setOf("ps3"), state.excludedSystems)
    }

    @Test
    fun launchGateDecisions() {
        assertEquals(SetupLaunchDecision.SkipSetup, setupLaunchDecision(recordExists = true, draftExists = false))
        assertEquals(SetupLaunchDecision.SkipSetup, setupLaunchDecision(recordExists = true, draftExists = true))
        assertEquals(
            SetupLaunchDecision.ShowSetup(resumeAvailable = true),
            setupLaunchDecision(recordExists = false, draftExists = true),
        )
        assertEquals(
            SetupLaunchDecision.ShowSetup(resumeAvailable = false),
            setupLaunchDecision(recordExists = false, draftExists = false),
        )
    }

    @Test
    fun cancelProducesNoRecordAndBlocksContinue() {
        val store = MemoryDraftStore()
        val state = coordinatorWithConsole(store)
        assertEquals(SetupOutcome.Cancelled, state.cancel())
        assertNull(state.completedRecord)
        assertEquals(SetupOutcome.Cancelled, state.continueStep(nowEpochMs = 1L))
    }

    @Test
    fun consoleDefaultsDeriveStablePersistentId() {
        val option = UnifiedSetupConsoleDefaults.option("ps2", "PlayStation 2")
        assertEquals("cartdeck-console-ps2", option.persistentId)
        assertEquals("cartdeck-console-ps2", UnifiedSetupConsoleDefaults.choice(option).console.persistentId)
    }
}
