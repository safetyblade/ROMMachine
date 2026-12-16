package com.swordfish.lemuroid.app.shared.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFoundationModelsTest {
    private val destructiveRequest =
        ConfirmationRequest(
            title = "Delete backup?",
            body = "This removes the backup copy.",
            confirmLabel = "Delete",
            destructive = true,
        )

    @Test
    fun destructiveOperationCannotRunWithoutConfirmation() {
        val noRequest =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-1", destructive = true, dataPreservedOnFailure = true),
            )
        assertEquals(OperationState.Idle, noRequest)

        val awaiting =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(
                    opId = "op-1",
                    destructive = true,
                    dataPreservedOnFailure = true,
                    confirmationRequest = destructiveRequest,
                ),
            )
        assertTrue(awaiting is OperationState.AwaitingConfirmation)

        val running = OperationMachine.transition(awaiting, OperationEvent.Confirm)
        assertTrue(running is OperationState.Running)
        assertEquals("op-1", (running as OperationState.Running).opId)
    }

    @Test
    fun nonDestructiveOperationRunsDirectly() {
        val running =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-2", destructive = false, dataPreservedOnFailure = false),
            )
        assertTrue(running is OperationState.Running)
    }

    @Test
    fun completeAfterCancelIsRefused() {
        val running =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-3", destructive = false, dataPreservedOnFailure = true),
            )
        val cancelled = OperationMachine.transition(running, OperationEvent.Cancel)
        assertEquals(OperationState.Cancelled("op-3"), cancelled)
        assertEquals(cancelled, OperationMachine.transition(cancelled, OperationEvent.Complete("receipt-3")))
    }

    @Test
    fun completeAfterInterruptIsRefusedAndBlankReceiptIsRefused() {
        val running =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-4", destructive = false, dataPreservedOnFailure = true),
            )
        val interrupted = OperationMachine.transition(running, OperationEvent.Interrupt(InterruptCause.PROCESS_LOST))
        assertTrue(interrupted is OperationState.Interrupted)
        assertEquals(interrupted, OperationMachine.transition(interrupted, OperationEvent.Complete("receipt-4")))
        assertEquals(running, OperationMachine.transition(running, OperationEvent.Complete("")))
    }

    @Test
    fun insufficientStorageInterruptionCarriesRecoveryHintAndPreservationContract() {
        val running =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-5", destructive = false, dataPreservedOnFailure = true),
            )
        val interrupted =
            OperationMachine.transition(running, OperationEvent.Interrupt(InterruptCause.INSUFFICIENT_STORAGE))
                as OperationState.Interrupted
        assertEquals(InterruptCause.INSUFFICIENT_STORAGE, interrupted.cause)
        assertTrue(interrupted.dataPreserved)
        assertEquals(OperationMachine.FREE_SPACE_RECOVERY_HINT, interrupted.recoveryHint)

        val failed =
            OperationMachine.transition(running, OperationEvent.Fail("disk error")) as OperationState.Failed
        assertTrue(failed.dataPreserved)
        assertEquals("disk error", failed.message)
    }

    @Test
    fun succeededRequiresReceiptFromOperation() {
        val running =
            OperationMachine.transition(
                OperationState.Idle,
                OperationEvent.Begin(opId = "op-6", destructive = false, dataPreservedOnFailure = true),
            )
        val succeeded = OperationMachine.transition(running, OperationEvent.Complete("receipt-6"))
        assertEquals(OperationState.Succeeded("op-6", "receipt-6"), succeeded)
    }

    @Test
    fun backAtFlowRootReturnsToShelf() {
        assertEquals(
            BackResolution.ReturnToShelf,
            resolveBack(current = Destination.GEM, isFlowRoot = true, hasUnsavedDraft = false),
        )
        assertEquals(
            BackResolution.PopToParent,
            resolveBack(current = Destination.GEM, isFlowRoot = false, hasUnsavedDraft = false),
        )
        assertEquals(
            BackResolution.ExitFlow(Destination.SHELF),
            resolveBack(current = Destination.SHELF, isFlowRoot = true, hasUnsavedDraft = false),
        )
    }

    @Test
    fun backWithUnsavedDraftRequiresConfirmationAndPreservesDraft() {
        val resolution = resolveBack(current = Destination.CARTLINK, isFlowRoot = false, hasUnsavedDraft = true)
        assertTrue(resolution is BackResolution.ConfirmBeforeLeaving)
        assertTrue((resolution as BackResolution.ConfirmBeforeLeaving).draftPreserved)
    }

    @Test
    fun firstUseNotesShowOnceAndSurviveRecreation() {
        var stored: String? = null
        val notes = FirstUseNotes(loadText = { stored }, saveText = { stored = it })
        assertTrue(notes.shouldShow("welcome"))
        notes.markShown("welcome")
        assertFalse(notes.shouldShow("welcome"))

        val recreated = FirstUseNotes(loadText = { stored }, saveText = { stored = it })
        assertFalse(recreated.shouldShow("welcome"))
        assertTrue(recreated.shouldShow("other-note"))
    }

    @Test
    fun corruptFirstUseCodecRecoversToEmptySet() {
        assertEquals(emptySet<String>(), FirstUseNotesCodec.decode("bad id with spaces!!\n@@@"))
        assertEquals(emptySet<String>(), FirstUseNotesCodec.decode(null))
        val notes = FirstUseNotes(loadText = { "corrupt!!" }, saveText = {})
        assertTrue(notes.shouldShow("welcome"))
    }

    @Test
    fun provenanceLabelsAreTruthful() {
        assertEquals("Your choice", RecommendationBasis.PLAYER_CHOICE.displayLabel)
        assertEquals("Measured on this device", RecommendationBasis.MEASURED_EVIDENCE.displayLabel)
        assertEquals("CARTDECK default", RecommendationBasis.CURATED_DEFAULT.displayLabel)
        assertEquals("Suggested", RecommendationBasis.INFERRED.displayLabel)
    }

    @Test
    fun screenStateCoversAllFiveStates() {
        val states: List<ScreenState<String>> =
            listOf(
                ScreenState.Loading,
                ScreenState.Empty("Nothing here yet"),
                ScreenState.Error("Something failed", supportAvailable = true),
                ScreenState.Unavailable("Locked by profile policy"),
                ScreenState.Content("ready"),
            )
        assertEquals(5, states.size)
        assertEquals("ready", (states.last() as ScreenState.Content).value)
        assertTrue((states[2] as ScreenState.Error).supportAvailable)
    }
}
