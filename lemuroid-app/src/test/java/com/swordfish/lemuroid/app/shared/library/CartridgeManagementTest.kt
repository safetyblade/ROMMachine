package com.swordfish.lemuroid.app.shared.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CartridgeManagementTest {
    @Test
    fun upgradeGrantedEnablesDeleteOnlyAfterGrant() {
        val controller = SafWriteUpgradeController(attemptUpgrade = { true })
        assertEquals(SafWriteAccessState.READ_ONLY, controller.state)
        assertFalse(controller.canDelete)
        assertTrue(controller.offerUpgrade())
        assertTrue(controller.attemptUpgrade())
        assertEquals(SafWriteAccessState.WRITE_GRANTED, controller.state)
        assertTrue(controller.canDelete)
    }

    @Test
    fun declinedUpgradeKeepsBrowsingAndLaunching() {
        val controller = SafWriteUpgradeController(attemptUpgrade = { false })
        controller.offerUpgrade()
        assertFalse(controller.attemptUpgrade())
        assertEquals(SafWriteAccessState.UPGRADE_DECLINED, controller.state)
        assertTrue(controller.canBrowse)
        assertTrue(controller.canLaunch)
        assertFalse(controller.canDelete)
    }

    @Test
    fun unspecifiedProgressHandlingIsRefused() {
        val check = DeleteFlowOrchestrator.validate(DeletionPlan("cart-1"))
        assertTrue(check is DeletionPlanCheck.Refused)
        assertEquals(DeleteFlowOrchestrator.UNSPECIFIED_REFUSAL, (check as DeletionPlanCheck.Refused).reason)
    }

    @Test
    fun mediaOnlyPlanKeepsProgress() {
        val check =
            DeleteFlowOrchestrator.validate(DeletionPlan("cart-1", progressHandling = ProgressHandling.KEEP_PROGRESS))
        assertTrue(check is DeletionPlanCheck.Ready)
        val plan = (check as DeletionPlanCheck.Ready).plan
        assertFalse(plan.deleteProgress)
        assertTrue(plan.isMediaOnly)
    }

    @Test
    fun groupedMediaStaysRefused() {
        val check =
            DeleteFlowOrchestrator.validate(
                DeletionPlan("cart-1", groupedMedia = true, progressHandling = ProgressHandling.DELETE_PROGRESS),
            )
        assertTrue(check is DeletionPlanCheck.Refused)
        assertEquals(DeleteFlowOrchestrator.GROUPED_REFUSAL, (check as DeletionPlanCheck.Refused).reason)
    }

    @Test
    fun cleanupReportSplitsRetryableItems() {
        val report = CleanupFailureReport.from("cart-1", listOf("Save", "Cover"), nonRetryableTypes = setOf("Cover"))
        assertTrue(report.hasFailures)
        assertEquals(listOf("Save"), report.retryableItems.map { it.recordType })
        assertTrue(report.summaryMessage().contains("inert"))
    }

    @Test
    fun cleanDeleteReportsNoFailures() {
        val report = CleanupFailureReport.from("cart-1", emptyList())
        assertFalse(report.hasFailures)
        assertEquals("Game deleted", report.summaryMessage())
    }
}
