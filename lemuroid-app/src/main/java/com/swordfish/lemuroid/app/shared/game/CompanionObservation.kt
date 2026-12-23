package com.swordfish.lemuroid.app.shared.game

import android.os.SystemClock

/** Last WebView in this game process. No browser, queries or game data are retained. */
internal class CompanionObservation(
    private val provider: String,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val heap: () -> Long = { Runtime.getRuntime().run { totalMemory() - freeMemory() } },
) {
    private val started = clock()
    private val baseline = heap()
    private var readyMs: Long? = null
    private var disposedMs: Long? = null
    private var finalHeap: Long? = null

    fun ready() {
        if (readyMs == null && disposedMs == null) readyMs = clock() - started
    }

    fun disposed() {
        if (disposedMs != null) return
        disposedMs = clock() - started
        finalHeap = heap()
    }

    fun describe(): String =
        "provider=$provider bridgeReadyMs=${readyMs ?: "unobserved"} disposedMs=${disposedMs ?: "open"} " +
            "processJavaHeapDeltaBytes=${(finalHeap ?: heap()) - baseline} (includes game, excludes renderer)"

    companion object {
        var latest: CompanionObservation? = null
    }
}
