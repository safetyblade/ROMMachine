package com.swordfish.lemuroid.app.shared.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeSavePresentationTest {
    private val hash = "a".repeat(64)

    private fun backup(
        id: String,
        cartridgeId: String,
        createdAt: Long,
        origin: BackupOrigin = BackupOrigin.MANUAL_CAPTURE,
        size: Long = 100L,
        verified: Boolean = true,
    ) = BackupRecord(id, cartridgeId, createdAt, origin, null, size, hash, verified)

    private fun plannedFlow(backupId: String = "b-1"): RestoreFlow {
        val library = SafeSaveLibrary.build(listOf(backup(backupId, "cart-a", 100L)), emptyList())
        val flow = RestoreFlow()
        flow.dispatch(RestoreFlowEvent.ChooseBackup(RestorePlanner().plan(library, backupId)))
        return flow
    }

    private fun awaitingFlow(): RestoreFlow {
        val flow = plannedFlow()
        flow.dispatch(RestoreFlowEvent.ConfirmPlan)
        return flow
    }

    @Test
    fun sizeFormattingBoundaries() {
        assertEquals("0 B", SafeSavePresentation.formatSize(0L))
        assertEquals("1023 B", SafeSavePresentation.formatSize(1023L))
        assertEquals("1.0 KB", SafeSavePresentation.formatSize(1024L))
        assertEquals("1.5 KB", SafeSavePresentation.formatSize(1536L))
        assertEquals("1.0 MB", SafeSavePresentation.formatSize(1024L * 1024L))
        // Rounds up out of KB range: promoted to MB, never printed as 1024.0 KB.
        assertEquals("1.0 MB", SafeSavePresentation.formatSize(1024L * 1024L - 1L))
    }

    @Test
    fun libraryRowsCarryCountsTotalsLatestAndOrigins() {
        val library =
            SafeSaveLibrary.build(
                listOf(
                    backup("b-1", "cart-a", 100L, BackupOrigin.IMPORT_SAFETY, size = 1024L),
                    backup("b-2", "cart-a", 300L, BackupOrigin.MANUAL_CAPTURE, size = 1024L),
                ),
                emptyList(),
            )
        val row = SafeSavePresentation.libraryRows(library).single()
        assertEquals(2, row.backupCount)
        assertEquals("2.0 KB", row.totalSizeLabel)
        assertEquals(300L, row.latestBackupAt)
        assertEquals(1, row.originCounts[BackupOrigin.IMPORT_SAFETY])
        assertEquals(0, row.originCounts[BackupOrigin.PRE_RESTORE])
        assertTrue(row.originsLabel.contains("Import safety: 1"))
    }

    @Test
    fun restorePlanStepOrderKeepsSafetyBackupFirst() {
        val flow = plannedFlow()
        val state = flow.state as RestoreFlowState.BackupChosen
        assertEquals(RestoreStep.SAFETY_BACKUP_CURRENT_STATE, state.plan.steps.first())
        assertEquals(
            listOf(
                RestoreStep.SAFETY_BACKUP_CURRENT_STATE,
                RestoreStep.VALIDATE_BACKUP,
                RestoreStep.APPLY_BACKUP,
                RestoreStep.VERIFY_RESTORED,
            ),
            state.plan.steps,
        )
    }

    @Test
    fun refusalPropagatesVerbatimIntoTheFlow() {
        val library = SafeSaveLibrary.build(listOf(backup("b-1", "cart-a", 100L, verified = false)), emptyList())
        val result = RestorePlanner().plan(library, "b-1")
        val flow = RestoreFlow()
        flow.dispatch(RestoreFlowEvent.ChooseBackup(result))
        val state = flow.state as RestoreFlowState.Refused
        assertEquals((result as RestorePlanResult.Refused).reason, state.reason)
    }

    @Test
    fun flowCannotCompleteWithoutAnAdapterResult() {
        val flow = awaitingFlow()
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        val state = flow.state as RestoreFlowState.AwaitingAdapter
        assertTrue(state.waitingForAdapter)
        assertTrue(state.safetyBackupCompleted)
        // Host step events can never mark the adapter-owned steps.
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.APPLY_BACKUP))
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VERIFY_RESTORED))
        assertTrue(flow.state is RestoreFlowState.AwaitingAdapter)
    }

    @Test
    fun hostStepsMustCompleteInPlanOrder() {
        val flow = awaitingFlow()
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        val state = flow.state as RestoreFlowState.AwaitingAdapter
        assertTrue(state.completedSteps.isEmpty())
    }

    @Test
    fun adapterSuccessIsTheOnlyRouteToRestored() {
        val flow = awaitingFlow()
        // An adapter result before the host steps finish is ignored.
        flow.dispatch(RestoreFlowEvent.AdapterApplied(success = true))
        assertTrue(flow.state is RestoreFlowState.AwaitingAdapter)
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        flow.dispatch(RestoreFlowEvent.AdapterApplied(success = true))
        val state = flow.state as RestoreFlowState.Restored
        assertEquals(state.plan.steps.toSet(), state.completedSteps)
    }

    @Test
    fun adapterFailureKeepsRollbackAvailableFromTheSafetyStep() {
        val flow = awaitingFlow()
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        flow.dispatch(RestoreFlowEvent.AdapterApplied(success = false, message = "write failed"))
        val state = flow.state as RestoreFlowState.ApplyFailed
        assertTrue(state.rollbackAvailable)
        assertEquals("write failed", state.adapterMessage)
    }

    @Test
    fun everyFlowStateHasAWayBack() {
        // Universal recovery: Cancel returns to Idle from every reachable state.
        val chosen = plannedFlow()
        chosen.dispatch(RestoreFlowEvent.Cancel)
        assertTrue(chosen.state is RestoreFlowState.Idle)

        val refused = RestoreFlow()
        refused.dispatch(RestoreFlowEvent.ChooseBackup(RestorePlanResult.Refused("nope")))
        refused.dispatch(RestoreFlowEvent.Cancel)
        assertTrue(refused.state is RestoreFlowState.Idle)

        val awaiting = awaitingFlow()
        awaiting.dispatch(RestoreFlowEvent.Cancel)
        assertTrue(awaiting.state is RestoreFlowState.Idle)

        val failed = awaitingFlow()
        failed.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))
        failed.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        failed.dispatch(RestoreFlowEvent.AdapterApplied(success = false))
        assertTrue(failed.state is RestoreFlowState.ApplyFailed)
        failed.dispatch(RestoreFlowEvent.Cancel)
        assertTrue(failed.state is RestoreFlowState.Idle)

        val restored = awaitingFlow()
        restored.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))
        restored.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))
        restored.dispatch(RestoreFlowEvent.AdapterApplied(success = true))
        assertTrue(restored.state is RestoreFlowState.Restored)
        restored.dispatch(RestoreFlowEvent.Cancel)
        assertTrue(restored.state is RestoreFlowState.Idle)
    }

    @Test
    fun rollbackBadgeFollowsLiveRollbackAvailability() {
        val import =
            ImportHistoryRecord("imp-1", "cart-a", "save.srm", "fmt", SaveImportStage.COMMITTED, 400L, "b-1")
        val withBackup = SafeSaveLibrary.build(listOf(backup("b-1", "cart-a", 100L)), listOf(import))
        val row = SafeSavePresentation.importHistoryRows(withBackup.importHistory()).single()
        assertTrue(row.showRollbackBadge)
        assertEquals("Imported", row.outcomeLabel)
        val withoutBackup = SafeSaveLibrary.build(emptyList(), listOf(import))
        assertFalse(SafeSavePresentation.importHistoryRows(withoutBackup.importHistory()).single().showRollbackBadge)
    }
}
