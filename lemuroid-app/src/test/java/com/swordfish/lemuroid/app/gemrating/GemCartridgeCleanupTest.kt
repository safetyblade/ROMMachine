package com.swordfish.lemuroid.app.gemrating

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GemCartridgeCleanupTest {
    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun activityReceiptsForDeletedCartridgeAreRemovedAcrossPlayers() {
        val stats = GemActivityStats(app)
        val player = UUID.randomUUID().toString()
        val otherPlayer = UUID.randomUUID().toString()
        val doomed = UUID.randomUUID().toString()
        val kept = UUID.randomUUID().toString()
        stats.record(player, doomed, "gba", UUID.randomUUID().toString(), GemPlayInterval.Interval(100, 1100))
        stats.record(player, kept, "gba", UUID.randomUUID().toString(), GemPlayInterval.Interval(100, 1100))
        stats.record(otherPlayer, doomed, "gba", UUID.randomUUID().toString(), GemPlayInterval.Interval(100, 1100))

        assertEquals(2, stats.removeCartridge(doomed))

        assertEquals(listOf(kept), stats.receipts(player).map { it.cartridge })
        assertTrue(stats.receipts(otherPlayer).isEmpty())
        assertEquals(0, stats.removeCartridge(doomed))
    }

    @Test
    fun achievementCompletionAndPersonalScoreAreRemovedButMilestonesStay() {
        val ledger = GemAchievementLedger(app, UUID.randomUUID().toString())
        val doomed = UUID.randomUUID().toString()
        val kept = UUID.randomUUID().toString()
        ledger.reconcile(GemMilestones.evaluate(1, 1, 1, 60_000))
        ledger.setCompleted(doomed, true)
        ledger.setCompleted(kept, true)
        ledger.personalRating(doomed, 7)
        ledger.personalRating(kept, 5)

        ledger.removeCartridge(doomed)

        val snapshot = ledger.snapshot()
        assertEquals(setOf(kept), snapshot.completed)
        assertEquals(mapOf(kept to 5), snapshot.personalScores.mapValues { it.value.score })
        assertTrue(snapshot.earned.isNotEmpty())
    }

    @Test
    fun ratingRecordIsDroppedEntirelyNotTombstoned() {
        val manager =
            GemRatingRepository.Session(
                "00000000-0000-4000-8000-000000000001",
                GemRatingRepository.Role.MANAGER,
            )
        val files = mutableMapOf<String, GemRatingRepository.Snapshot>()
        val storage =
            object : GemRatingRepository.Storage {
                override fun read(profileId: String) = files[profileId] ?: GemRatingRepository.Snapshot(profileId)

                override fun write(snapshot: GemRatingRepository.Snapshot) {
                    files[snapshot.profileId] = snapshot
                }
            }
        val repository = GemRatingRepository({ manager }, storage) { 123L }
        val doomed = "00000000-0000-4000-8000-000000000011"
        val kept = "00000000-0000-4000-8000-000000000012"
        repository.set(manager, doomed, 9)
        repository.set(manager, kept, 4)

        repository.remove(manager, doomed)

        val records = repository.snapshot(manager).records
        assertEquals(listOf(kept), records.map { it.cartridgeId })
        assertNull(repository.score(manager, doomed))
        repository.remove(manager, doomed)
        assertEquals(listOf(kept), repository.snapshot(manager).records.map { it.cartridgeId })
    }

    @Test
    fun localCorrectionsAreClearedForDeletedCartridge() {
        val corrections = GemLocalCorrections(app)
        val game =
            Game(
                fileName = "doomed.gba",
                fileUri = "content://test/doomed",
                title = "Doomed",
                systemId = "gba",
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0,
                cartridgeId = UUID.randomUUID().toString(),
            )
        assertTrue(corrections.saveCustom(game, "My title", "RPG"))
        assertEquals("My title", corrections.custom(game)?.title)

        assertTrue(corrections.clear(game))

        assertNull(corrections.custom(game))
        assertNull(corrections.read(game))
    }
}
