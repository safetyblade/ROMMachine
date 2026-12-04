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

