package com.swordfish.lemuroid.app.shared.game.viewmodel

import kotlin.math.sqrt

/** Relative IR velocity, not screen coordinates. Preserve heading and stop exactly at neutral. */
internal object MotionArcAimCurve {
    private const val DEADZONE = 0.15f

    fun shape(
        x: Float,
        y: Float,
        sensitivity: Int,
    ): Pair<Float, Float> {
        if (!x.isFinite() || !y.isFinite()) return 0f to 0f
        val magnitude = sqrt(x * x + y * y)
        if (magnitude <= DEADZONE) return 0f to 0f
        val travel = (magnitude.coerceAtMost(1f) - DEADZONE) / (1f - DEADZONE)
        val speed = travel * travel * (sensitivity.coerceIn(25, 100) / 100f)
        return (x / magnitude * speed) to (y / magnitude * speed)
    }
}
