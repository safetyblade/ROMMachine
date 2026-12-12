package com.swordfish.lemuroid.app.shared.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartridgeManagementScreenModelTest {
    @Test
    fun readOnlyCardExplainsDeleteNeedsWriteAccess() {
        val core = WriteUpgradeCardCore(WriteUpgradeLauncher { true })
        val model = core.model()
        assertEquals(SafWriteAccessState.READ_ONLY, model.state)
        assertTrue(model.canBrowse)
        assertTrue(model.canLaunch)
        assertFalse(model.canDelete)
        assertTrue(model.showOffer)
        assertFalse(model.showUpgrade)
    }

    @Test
    fun grantedUpgradeEnablesDelete() {
        val core = WriteUpgradeCardCore(WriteUpgradeLauncher { true })
        assertTrue(core.offer())
        assertTrue(core.model().showUpgrade)
        assertTrue(core.attempt())
        val model = core.model()
        assertEquals(SafWriteAccessState.WRITE_GRANTED, model.state)
        assertTrue(model.canDelete)
        assertFalse(model.showOffer)
    }

    @Test
    fun declinedUpgradeKeepsBrowsingAndLaunching() {
        val core = WriteUpgradeCardCore(WriteUpgradeLauncher { false })
        core.offer()
        assertTrue(core.decline())
        val model = core.model()
        assertEquals(SafWriteAccessState.UPGRADE_DECLINED, model.state)
        assertTrue(model.canBrowse)
        assertTrue(model.canLaunch)
        assertFalse(model.canDelete)
        assertTrue(model.showOffer)
    }

    @Test
    fun unspecifiedProgressHandlingCannotConfirm() {
        val form = DeletePlanFormCore("cart-1")
        val model = form.model()
        assertFalse(model.canConfirm)
        assertEquals(DeleteFlowOrchestrator.UNSPECIFIED_REFUSAL, model.refusalReason)
        form.setProgressHandling(ProgressHandling.KEEP_PROGRESS)
        assertTrue(form.model().canConfirm)
        assertNull(form.model().refusalReason)
    }

    @Test
    fun groupedMediaRefusalIsVerbatimAndBlocksConfirm() {
        val form = DeletePlanFormCore("cart-1")
        form.setProgressHandling(ProgressHandling.DELETE_PROGRESS)
        form.setGroupedMedia(true)
        val model = form.model()
        assertFalse(model.canConfirm)
        assertEquals("Grouped media cannot be removed safely", model.refusalReason)
        assertEquals(DeleteFlowOrchestrator.GROUPED_REFUSAL, model.refusalReason)
    }

    @Test
    fun cleanupSectionListsItemsAndFlagsRetryable() {
        val report =
            CleanupFailureReport.from(
                cartridgeId = "cart-1",
                cleanupFailures = listOf("saves", "identity"),
                nonRetryableTypes = setOf("identity"),
            )
        val model = CleanupFailureSection.model(report)
        assertTrue(model.visible)
        assertEquals(report.summaryMessage(), model.summary)
        assertEquals(listOf("saves", "identity"), model.rows.map { it.recordType })
        assertTrue(model.rows.first { it.recordType == "saves" }.retryable)
        assertFalse(model.rows.first { it.recordType == "identity" }.retryable)
        assertFalse(CleanupFailureSection.model(CleanupFailureReport("cart-1", emptyList())).visible)
    }
}
