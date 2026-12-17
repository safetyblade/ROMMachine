package com.swordfish.lemuroid.app.mobile.feature.main

import android.view.KeyEvent
import com.swordfish.libretrodroid.GLRetroView

/** Declarative input-only subset; no game hit, cancel, airborne or damage claim. */
internal data class CartlinkTrainerPlan(
    val edition: String,
    val steps: List<Step>,
) {
    data class Step(
        val directions: List<Int>,
        val motion: List<Int>,
        val action: String,
        val windowMs: Int,
        val gapMs: Int,
    )

    val actions: List<String> get() = steps.map { it.action }.distinct()
}

internal class CartlinkTrainerMatcher(
    private val plan: CartlinkTrainerPlan,
    private val bindings: Map<String, Int>,
    private val reverse: Boolean,
) {
    private var lastSequence: Long? = null
    private var epoch: Long? = null
    private var direction: Int? = null
    private var lastStepAt: Long? = null
    private val held = mutableSetOf<Int>()
    private val history = ArrayDeque<Pair<Int, Long>>()

    private fun clear() {
        direction = null
        lastStepAt = null
        held.clear()
        history.clear()
    }

    /** Null means no change. An integer is a new command-step index, not a confirmed game combo. */
    fun accept(
        event: CartlinkRuntimeInput.Event,
        current: Int,
    ): Int? {
        val previous = lastSequence
        val changed = epoch != null && epoch != event.epoch
        lastSequence = event.sequence
        epoch = event.epoch
        if (event.kind == "reset" || changed || (previous != null && event.sequence != previous + 1)) {
            clear()
            return if (current > 0) 0 else null
        }
        if (event.port != 0 || current !in plan.steps.indices) return null
        val step = plan.steps[current]
        val priorTime = lastStepAt
        if (current > 0 && (priorTime == null || event.atMs - priorTime > step.gapMs)) {
            clear()
            return 0
        }
        if (event.kind == "axis" && event.code == GLRetroView.MOTION_SOURCE_DPAD) {
            val x = event.x ?: return null
            val y = event.y ?: return null
            val horizontal =
                when {
                    x < -0.5f -> -1
                    x > 0.5f -> 1
                    else -> 0
                } * if (reverse) -1 else 1
            val vertical =
                when {
                    y < -0.5f -> 1
                    y > 0.5f -> -1
                    else -> 0
                }
            val next = 5 + horizontal + vertical * 3
            if (direction != next) {
                direction = next
                history.addLast(next to event.atMs)
                while (history.size > 16) history.removeFirst()
            }
            return null
        }
        if (event.kind != "button") return null
        if (event.down != true) {
            held.remove(event.code)
            return null
        }
        if (!held.add(event.code)) return null
        if (bindings[step.action] != event.code) return null
        val currentDirection = direction ?: return null
        if (currentDirection !in step.directions) return null
        if (step.motion.isNotEmpty()) {
            val recent = history.filter { event.atMs - it.second in 0..step.windowMs.toLong() }
            // Require a fresh exact suffix, never an unordered or stale motion.
            if (recent.takeLast(step.motion.size).map { it.first } != step.motion) return null
            if (priorTime != null && recent.takeLast(step.motion.size).first().second < priorTime) return null
        }
        lastStepAt = event.atMs
        history.clear()
        // A crouching starter can supply the fresh initial down direction of the next motion.
        history.addLast(currentDirection to event.atMs)
        return current + 1
    }

    fun nextRepetition() {
        lastStepAt = null
        history.clear()
    }

    companion object {
        fun bindable(code: Int): Boolean =
            code in KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE ||
                code in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16
    }
}
