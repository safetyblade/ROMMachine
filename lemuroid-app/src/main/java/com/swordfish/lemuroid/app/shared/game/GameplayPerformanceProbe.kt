package com.swordfish.lemuroid.app.shared.game

import java.util.Locale

/**
 * Low-overhead runtime gameplay performance probe for default-settings measurement
 * (owner roadmap v3.0 addendum: startup timing, frames skipped, frame-pacing gaps,
 * and input latency).
 *
 * Frame gaps are assessed against the intended engine frame cadence (explicit 60Hz/50Hz/30fps
 * budget or inferred from steady observed cadence) so 30fps, 50Hz PAL, and variable-cadence
 * engines are never falsely flagged as skipping frames on normal pacing.
 * Diagnostics-only; never degrades visual quality or alters gameplay.
 */
internal class GameplayPerformanceProbe(
    private val explicitFrameBudgetMs: Long? = null,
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
        val effectiveFrameBudgetMs: Long = DEFAULT_60HZ_BUDGET_MS,
    ) {
        fun summary(): String {
            val parts = mutableListOf<String>()
            startupToFirstFrameMs?.let { parts += "startup=${it}ms" }
            if (framesObserved > 0L) {
                val avg = averageFrameMs?.let { "%.1fms".format(Locale.US, it) } ?: "n/a"
                parts +=
                    "frames=$framesObserved skipped=$framesSkipped avg=$avg " +
                    "maxGap=${longestGapMs}ms cadence=${effectiveFrameBudgetMs}ms"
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
    private val steadySamples = LongArray(CADENCE_WINDOW_SIZE)
    private var steadySampleCount = 0
    private var steadySampleIndex = 0
    private var effectiveBudgetMs: Long = explicitFrameBudgetMs?.coerceAtLeast(8L) ?: DEFAULT_60HZ_BUDGET_MS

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
            steadySampleCount = 0
            steadySampleIndex = 0
            effectiveBudgetMs = explicitFrameBudgetMs?.coerceAtLeast(8L) ?: DEFAULT_60HZ_BUDGET_MS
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

                if (explicitFrameBudgetMs == null && gap in MIN_STEADY_CADENCE_MS..MAX_STEADY_CADENCE_MS) {
                    steadySamples[steadySampleIndex] = gap
                    steadySampleIndex = (steadySampleIndex + 1) % CADENCE_WINDOW_SIZE
                    if (steadySampleCount < CADENCE_WINDOW_SIZE) steadySampleCount++
                    if (steadySampleCount >= 3) {
                        effectiveBudgetMs = inferCadenceBudgetMs()
                    }
                }

                val budget = effectiveBudgetMs
                val threshold = (budget * 3L) / 2L
                // Allow the brief cadence-warmup window (first 2 intervals) on auto-cadence sessions
                // to establish 50Hz/30fps pacing without falsely charging them as skips.
                val cadenceReady =
                    explicitFrameBudgetMs != null ||
                        steadySampleCount >= 3 ||
                        gap > MAX_STEADY_CADENCE_MS
                if (cadenceReady && gap > threshold) {
                    val missed = ((gap - budget) / budget).coerceAtLeast(1L)
                    framesSkipped += missed
                }
            }
            lastFrameAtMs = elapsedRealtimeMs
        }
    }

    private fun inferCadenceBudgetMs(): Long {
        val sorted = steadySamples.copyOf(steadySampleCount)
        sorted.sort()
        val median = sorted[sorted.size / 2]
        return when {
            median <= 18L -> DEFAULT_60HZ_BUDGET_MS
            median <= 23L -> PAL_50HZ_BUDGET_MS
            median <= 38L -> NATIVE_30FPS_BUDGET_MS
            else -> median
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
                effectiveFrameBudgetMs = effectiveBudgetMs,
            )
        }

    companion object {
        const val DEFAULT_60HZ_BUDGET_MS = 17L
        const val PAL_50HZ_BUDGET_MS = 20L
        const val NATIVE_30FPS_BUDGET_MS = 33L
        private const val MIN_STEADY_CADENCE_MS = 10L
        private const val MAX_STEADY_CADENCE_MS = 45L
        private const val CADENCE_WINDOW_SIZE = 15

        fun forTargetFps(fps: Double): GameplayPerformanceProbe {
            val budget = (1000.0 / fps.coerceIn(15.0, 120.0)).toLong().coerceAtLeast(8L)
            return GameplayPerformanceProbe(explicitFrameBudgetMs = budget)
        }
    }
}
