package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import android.os.SystemClock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Main-thread sampler fed only by existing host progress polls. No new native callbacks. */
internal class GemNativeStatsTracker(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val interval = GemPlayInterval()
    private var lastSample: Long? = null
    private var previousSecondary: Long? = null
    private var write: Job? = null
    private var boundSession: String? = null

    fun reset() {
        interval.reset()
        lastSample = null
        previousSecondary = null
    }

    fun sample(
        count: Long,
        active: Boolean,
        secondary: Long? = null,
    ) {
        if (!active || count <= 0 || (secondary != null && secondary <= 0)) {
            reset()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val last = lastSample
        if (last != null && now - last in 0..9_999L) return
        lastSample = now
        val secondaryAdvanced = secondary == null || previousSecondary?.let { secondary > it } == true
        previousSecondary = secondary
        val measured = interval.sample(now, count, true)
        if (measured == null || !secondaryAdvanced || write?.isActive == true) return
        val expected = boundSession ?: GameSessionCheckpoint(app).current()?.getProperty("session") ?: return
        boundSession = expected
        write =
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val record = GameSessionCheckpoint(app).current() ?: return@runCatching
                    if (record.getProperty("session") != expected) return@runCatching
                    val player = record.getProperty("statsPlayer") ?: return@runCatching
                    val cartridge = record.getProperty("cartridgeId") ?: return@runCatching
                    val system = record.getProperty("system") ?: return@runCatching
                    GemActivityStats(app).record(
                        player, cartridge, system, expected, measured, record.getProperty("gemOrigin"),
                    )
                }
            }
    }
}
