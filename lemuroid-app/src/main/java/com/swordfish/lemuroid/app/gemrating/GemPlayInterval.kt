package com.swordfish.lemuroid.app.gemrating

/** Conservative foreground callback-backed intervals, not launch or wall-clock duration. */
internal class GemPlayInterval {
    data class Interval(val start: Long, val end: Long)

    private var previousTime: Long? = null
    private var previousCount = 0L

    fun reset() {
        previousTime = null
        previousCount = 0
    }

    fun sample(
        now: Long,
        count: Long,
        active: Boolean,
    ): Interval? {
        if (!active) {
            reset()
            return null
        }
        val previous = previousTime
        val before = previousCount
        previousTime = now
        previousCount = count
        return if (previous != null && before > 0 && count > before && now - previous in 1..15_000L) {
            Interval(previous, now)
        } else {
            null
        }
    }
}

internal object GemMilestones {
    data class Progress(val id: String, val title: String, val description: String, val value: Long, val target: Long) {
        val unlocked: Boolean get() = value >= target
    }

    fun evaluate(
        games: Int,
        sessions: Int,
        systems: Int,
        millis: Long,
    ): List<Progress> =
        listOf(
            Progress("first_session", "First steps", "Record your first gameplay session", sessions.toLong(), 1),
            Progress("five_games", "Collector in motion", "Play five different cartridges", games.toLong(), 5),
            Progress("three_systems", "Across generations", "Play on three different systems", systems.toLong(), 3),
            Progress("first_hour", "One more game", "Record 60 minutes of gameplay", millis / 60_000, 60),
            Progress("ten_sessions", "Back for more", "Record ten gameplay sessions", sessions.toLong(), 10),
        )
}
