package com.swordfish.lemuroid.app.shared.game

import java.util.Locale

/**
 * Low-overhead runtime gameplay performance probe for default-settings measurement
 * (owner roadmap v3.0 addendum: startup timing, frames skipped, frame-pacing gaps,
 * and input latency). Diagnostics-only; never degrades visual quality or alters gameplay.
 */
internal class GameplayPerformanceProbe(
    private val targetFrameBudgetMs: Long = DEFAULT_TARGET_FRAME_BUDGET_MS,
    private val skipThresholdMs: Long = DEFAULT_SKIP_THRESHOLD_MS,
) {
    data class Snapshot(
        val startupToFirstFrameMs: Long?,
        val framesObserved: Long,
        val framesSkipped: Long,
        val longestGapMs: Long,
        val averageFrameMs: Double?,
        val inputSamples: Long,
        val averageInputLatencyMs: Double?,
        val maxInputLatencyMs: Long,
    ) {
        fun summary(): String {
            val parts = mutableListOf<String>()
            startupToFirstFrameMs?.let { parts += "startup=${it}ms" }
            if (framesObserved > 0L) {
                val avg = averageFrameMs?.let { "%.1fms".format(Locale.US, it) } ?: "n/a"
                parts += "frames=$framesObserved skipped=$framesSkipped avg=$avg maxGap=${longestGapMs}ms"
            }
            if (inputSamples > 0L) {
                val avgIn = averageInputLatencyMs?.let { "%.1fms".format(Locale.US, it) } ?: "n/a"
                parts += "inputLat=$avgIn(max=${maxInputLatencyMs}ms,n=$inputSamples)"
            }
            return parts.joinToString(" | ")
        }
    }

    private val lock = Any()
    private var sessionCreatedAtMs: Long = 0L
    private var firstFrameAtMs: Long? = null
    private var lastFrameAtMs: Long = 0L
    private var framesObserved: Long = 0L
    private var framesSkipped: Long = 0L
    private var longestGapMs: Long = 0L
    private var totalFrameIntervalMs: Long = 0L
    private var frameIntervalsCount: Long = 0L
    private var inputSamples: Long = 0L
    private var totalInputLatencyMs: Long = 0L
    private var maxInputLatencyMs: Long = 0L

    fun markSessionCreated(elapsedRealtimeMs: Long) {
        synchronized(lock) {
            sessionCreatedAtMs = elapsedRealtimeMs
            firstFrameAtMs = null
            lastFrameAtMs = 0L
            framesObserved = 0L
            framesSkipped = 0L
            longestGapMs = 0L
            totalFrameIntervalMs = 0L
            frameIntervalsCount = 0L
            inputSamples = 0L
            totalInputLatencyMs = 0L
            maxInputLatencyMs = 0L
        }
    }

    fun onPause() {
        synchronized(lock) {
            // Do not count background pause time as skipped gameplay frames.
            lastFrameAtMs = 0L
        }
    }

    fun recordCoreFrame(elapsedRealtimeMs: Long) {
        synchronized(lock) {
            if (firstFrameAtMs == null && sessionCreatedAtMs > 0L && elapsedRealtimeMs >= sessionCreatedAtMs) {
                firstFrameAtMs = elapsedRealtimeMs - sessionCreatedAtMs
            }
            framesObserved++
            val prev = lastFrameAtMs
            if (prev > 0L && elapsedRealtimeMs >= prev) {
                val gap = elapsedRealtimeMs - prev
                totalFrameIntervalMs += gap
                frameIntervalsCount++
                if (gap > longestGapMs) longestGapMs = gap
                if (gap > skipThresholdMs) {
                    val missed = ((gap - targetFrameBudgetMs) / targetFrameBudgetMs).coerceAtLeast(1L)
                    framesSkipped += missed
                }
            }
            lastFrameAtMs = elapsedRealtimeMs
        }
    }

    fun recordInputDispatchLatency(latencyMs: Long) {
        if (latencyMs < 0L || latencyMs > 5_000L) return
        synchronized(lock) {
            inputSamples++
            totalInputLatencyMs += latencyMs
            if (latencyMs > maxInputLatencyMs) maxInputLatencyMs = latencyMs
        }
    }

    fun snapshot(): Snapshot =
        synchronized(lock) {
            Snapshot(
                startupToFirstFrameMs = firstFrameAtMs,
                framesObserved = framesObserved,
                framesSkipped = framesSkipped,
                longestGapMs = longestGapMs,
                averageFrameMs =
                    if (frameIntervalsCount > 0L) {
                        totalFrameIntervalMs.toDouble() / frameIntervalsCount.toDouble()
                    } else {
                        null
                    },
                inputSamples = inputSamples,
                averageInputLatencyMs =
                    if (inputSamples > 0L) {
                        totalInputLatencyMs.toDouble() / inputSamples.toDouble()
                    } else {
                        null
                    },
                maxInputLatencyMs = maxInputLatencyMs,
            )
        }

    companion object {
        const val DEFAULT_TARGET_FRAME_BUDGET_MS = 17L
        const val DEFAULT_SKIP_THRESHOLD_MS = 25L
    }
}
