package com.swordfish.lemuroid.app.gemrating

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GemActivityBackupTest {
    @Test
    fun samePlayerRestoreKeepsExistingReceiptsAndDoesNotReplayEarnedNotifications() {
        val source = sandbox("export")
        val target = sandbox("restore")
        val cartridge = "78bb531a-8ef3-4390-9713-3e6dfb7852e1"
        val session = "92e3f54f-555f-4584-9652-1821dbaa9e45"
        GemActivityStats(source).record(PLAYER, cartridge, "ps2", session, GemPlayInterval.Interval(100, 1100))
        val milestone = GemMilestones.Progress("console.ps2.debut", "First Contact", "Play", 1, 1)
        GemAchievementLedger(source, PLAYER).reconcile(listOf(milestone))
        val bytes = GemProfileBackup.captureActivity(source, PLAYER)

        assertTrue(runCatching { GemProfileBackup.readActivity(bytes, cartridge) }.isFailure)
        assertTrue(runCatching { GemProfileBackup.readActivity(bytes.copyOfRange(1, bytes.size), PLAYER) }.isFailure)
        val archive = GemProfileBackup.readActivity(bytes, PLAYER)
        assertEquals(1, GemProfileBackup.restoreActivity(target, PLAYER, archive))
        assertEquals(0, GemProfileBackup.restoreActivity(target, PLAYER, archive))
        assertEquals(1000L, GemActivityStats(target).receipts(PLAYER).single().millis)
        val ledger = GemAchievementLedger(target, PLAYER).snapshot()
        assertEquals(setOf(milestone.id), ledger.earned.keys)
        assertEquals(setOf(milestone.id), ledger.notified)
    }

    @Test
    fun restoredReceiptsCannotClaimLocalHardwareEvidence() {
        val target = sandbox("local-attribution")
        val receipt =
            GemActivityStats.Receipt(
                session = "92e3f54f-555f-4584-9652-1821dbaa9e45",
                cartridge = "78bb531a-8ef3-4390-9713-3e6dfb7852e1",
                system = "wiiu",
                millis = 1000L,
                end = 1100L,
                lastPlayed = 1200L,
                localEngine = "Cemu",
                localVersion = "fixture",
                localBuild = GemActivityStats.currentLocalBuild(),
            )
        assertEquals(1, GemActivityStats(target).restoreMissing(PLAYER, listOf(receipt)))
        val restored = GemActivityStats(target).receipts(PLAYER).single()
        assertEquals("wiiu", restored.system)
        assertNull(restored.localEngine)
        assertNull(restored.localVersion)
        assertNull(restored.localBuild)
    }

    private fun sandbox(name: String): Context {
        val application = ApplicationProvider.getApplicationContext<Context>()
        return object : ContextWrapper(application) {
            override fun getNoBackupFilesDir(): File = File(application.noBackupFilesDir, name).apply { mkdirs() }
        }
    }

    companion object {
        private const val PLAYER = "2893dd48-9a0b-4eb3-966c-c94b723263f6"
    }
}
