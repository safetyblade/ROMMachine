package com.swordfish.lemuroid.app.shared.game

/** A lack of host callbacks is evidence of a possible stall, never proof of guest freeze. */
internal class FrameProgressMonitor(private val thresholdMs: Long = 30_000L) {
    data class Sample(val count: Long, val lastAt: Long?, val status: String)

    private var count = 0L
    private var lastAt: Long? = null
    private var lastObservedCount = 0L
    private var activeSince: Long? = null

    @Synchronized
    fun callback(at: Long) {
        count++
        lastAt = at
    }

    @Synchronized
    fun sample(
        now: Long,
        resumed: Boolean,
        supported: Boolean,
    ): Sample {
        val status =
            when {
                !supported -> "NOT_SUPPORTED"
                !resumed -> {
                    activeSince = null
                    "PAUSED"
                }
                activeSince == null || count != lastObservedCount -> {
                    activeSince = now
                    if (count > 0) "CALLBACKS_OBSERVED" else "WAITING"
                }
                now - requireNotNull(activeSince) >= thresholdMs -> "NO_RECENT_CORE_CALLBACK"
                else -> "WAITING"
            }
        lastObservedCount = count
        return Sample(count, lastAt, status)
    }
}
