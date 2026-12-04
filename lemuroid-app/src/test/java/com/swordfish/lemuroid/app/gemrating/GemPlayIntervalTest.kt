package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GemPlayIntervalTest {
    @Test
    fun requiresContinuingForegroundCallbacks() {
        val tracker = GemPlayInterval()
        assertNull(tracker.sample(0, 0, true))
        assertNull(tracker.sample(10_000, 5, true))
        assertEquals(GemPlayInterval.Interval(10_000, 20_000), tracker.sample(20_000, 10, true))
        assertNull(tracker.sample(30_000, 10, true))
        assertNull(tracker.sample(60_000, 11, true))
        tracker.reset()
        assertNull(tracker.sample(61_000, 12, true))
        assertNull(tracker.sample(70_000, 13, false))
        assertNull(tracker.sample(80_000, 14, true))
    }

    @Test
    fun achievementProgressUsesMeasuredStatsOnly() {
        assertTrue(GemMilestones.evaluate(0, 0, 0, 0).none { it.unlocked })
        val progress = GemMilestones.evaluate(5, 10, 3, 3_600_000)
        assertEquals(39, progress.size)
        assertTrue(
            progress.filter {
                it.id in setOf("first_session", "five_games", "three_systems", "first_hour", "ten_sessions")
            }.all { it.unlocked },
        )
        assertFalse(progress.first { it.id == "recommendation_play" }.available)
        val console =
            GemMilestones.evaluate(
                GemMilestones.Evidence(
                    5,
                    10,
                    1,
                    3_600_000,
                    consoles = mapOf("ps2" to GemMilestones.Console(10, 5, 3_600_000)),
                ),
            )
        assertEquals(44, console.size)
        assertTrue(console.first { it.id == "console.ps2.games5" }.unlocked)
        assertFalse(console.first { it.id == "console.ps2.hours10" }.unlocked)
        assertFalse(GemMilestones.evaluate(1, 1, 1, 0).first { it.id == "first_hour" }.unlocked)
    }
}
