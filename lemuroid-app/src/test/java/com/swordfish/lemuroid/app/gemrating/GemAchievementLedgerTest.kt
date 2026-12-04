package com.swordfish.lemuroid.app.gemrating

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GemAchievementLedgerTest {
    @Test
    fun earnedIdsSurviveLowerProgressAndPlayerIsolation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val owner = UUID.randomUUID().toString()
        val ledger = GemAchievementLedger(app, owner)
        val first = GemMilestones.evaluate(1, 1, 1, 60_000)
        val earned = ledger.reconcile(first)
        assertTrue("first_session" in earned.earned)
        val reopened = GemAchievementLedger(app, owner)
        assertEquals(earned.earned, reopened.reconcile(GemMilestones.evaluate(0, 0, 0, 0)).earned)
        assertTrue(GemAchievementLedger(app, UUID.randomUUID().toString()).snapshot().earned.isEmpty())
        reopened.markNotified(setOf("first_session", "not-earned"))
        assertEquals(setOf("first_session"), reopened.snapshot().notified)
    }

    @Test
    fun disablingNotificationsDoesNotLoseUnlocksOrReplaySeenBatch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val ledger = GemAchievementLedger(app, UUID.randomUUID().toString())
        ledger.preferences(notifications = false, reducedMotion = true)
        val earned = ledger.reconcile(GemMilestones.evaluate(1, 1, 1, 60_000))
        assertEquals(earned.earned.keys, earned.notified)
        ledger.preferences(notifications = true, reducedMotion = true)
        assertEquals(earned.earned.keys, ledger.snapshot().notified)
        assertTrue(ledger.snapshot().reducedMotion)
    }

    @Test
    fun shortIntervalsCannotQualifyASessionOrConsoleDebut() {
        val cartridge = UUID.randomUUID().toString()
        val row =
            GemActivityStats.Receipt(
                UUID.randomUUID().toString(),
                cartridge,
                "ps2",
                59_999L,
                59_999L,
                1_800_000_000_000L,
            )
        val evidence = GemMilestones.fromReceipts(listOf(row), 0, 0, setOf("ps2"), ZoneId.of("UTC"))
        assertEquals(0, evidence.sessions)
        assertEquals(0, evidence.games)
        assertEquals(59_999L, evidence.millis)
        val milestones = GemMilestones.evaluate(evidence)
        assertFalse(milestones.first { it.id == "console.ps2.debut" }.unlocked)
    }
}
