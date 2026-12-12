package com.swordfish.lemuroid.app.shared.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeSaveManagerTest {
    private val hash = "a".repeat(64)

    private fun backup(
        id: String,
        cartridgeId: String,
        createdAt: Long,
        verified: Boolean = true,
    ) = BackupRecord(id, cartridgeId, createdAt, BackupOrigin.MANUAL_CAPTURE, null, 100L, hash, verified)

    @Test
    fun libraryGroupsBackupsPerCartridgeNewestFirst() {
        val library =
            SafeSaveLibrary.build(
                listOf(backup("b-1", "cart-a", 100L), backup("b-2", "cart-a", 300L)),
                emptyList(),
            )
        assertEquals(listOf("b-2", "b-1"), library.backupsFor("cart-a").map { it.backupId })
        assertEquals(200L, library.cartridges.single().totalBytes)
    }

    @Test
    fun restorePlanStartsWithMandatorySafetyBackup() {
        val library = SafeSaveLibrary.build(listOf(backup("b-1", "cart-a", 100L)), emptyList())
        val result = RestorePlanner().plan(library, "b-1")
        assertTrue(result is RestorePlanResult.Planned)
        val plan = (result as RestorePlanResult.Planned).plan
        assertEquals(RestoreStep.SAFETY_BACKUP_CURRENT_STATE, plan.steps.first())
        assertEquals("cart-a", plan.targetCartridgeId)
    }

    @Test
    fun unverifiedBackupIsRefusedWithReason() {
        val library = SafeSaveLibrary.build(listOf(backup("b-1", "cart-a", 100L, verified = false)), emptyList())
        val result = RestorePlanner().plan(library, "b-1")
        assertTrue(result is RestorePlanResult.Refused)
        assertTrue((result as RestorePlanResult.Refused).reason.contains("not recorded as verified"))
    }

    @Test
    fun rollbackAvailabilityFollowsTheLiveIndex() {
        val import =
            ImportHistoryRecord("imp-1", "cart-a", "save.srm", "fmt", SaveImportStage.COMMITTED, 400L, "b-1")
        val withBackup = SafeSaveLibrary.build(listOf(backup("b-1", "cart-a", 100L)), listOf(import))
        assertTrue(withBackup.importHistory().single().rollbackAvailable)
        val withoutBackup = SafeSaveLibrary.build(emptyList(), listOf(import))
        assertFalse(withoutBackup.importHistory().single().rollbackAvailable)
    }
}
