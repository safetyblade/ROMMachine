package com.swordfish.lemuroid.app.shared.game.ps3

/** Only initialization milestones count. A live swapchain, vblank or host loop can run forever without a PPU. */
internal class Ps3StartupWatch {
    private var previousTime: Long? = null
    private var previousStep = ""
    private var previousWork = ""
    private var captured = false
    private var idle = 0L
    private var elapsed = 0L

    data class Observation(
        val idleMs: Long,
        val stepMs: Long,
        val capture: Boolean,
        val offerRecovery: Boolean,
    )

    fun suspendClock() {
        previousTime = null
    }

    fun continueWaiting() {
        suspendClock()
        idle = 0
        captured = false
    }

    fun observe(
        nowMs: Long,
        step: String,
        work: String,
        active: Boolean,
    ): Observation {
        val delta = if (active) (nowMs - (previousTime ?: nowMs)).coerceAtLeast(0) else 0
        previousTime = nowMs.takeIf { active }
        elapsed = if (step == previousStep) elapsed + delta else 0
        if (previousStep != step || previousWork != work) {
            previousStep = step
            previousWork = work
            idle = 0
            captured = false
        } else {
            idle += delta
        }
        val capture = active && !captured && idle >= 60_000
        if (capture) captured = true
        return Observation(idle, elapsed, capture, active && idle >= 120_000)
    }
}
