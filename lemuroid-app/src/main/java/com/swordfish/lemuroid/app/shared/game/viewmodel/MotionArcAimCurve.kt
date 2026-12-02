package com.swordfish.lemuroid.app.shared.game.viewmodel

import kotlin.math.sqrt

/** Relative IR velocity, not screen coordinates. Preserve heading and stop exactly at neutral. */
internal object MotionArcAimCurve {
    private const val DEADZONE = 0.15f

    fun shape(
        x: Float,
        y: Float,
        sensitivity: Int,
    ): Pair<Float, Float> = response(x, y, sensitivity, DEADZONE, 0f)

    /** Precision retains the old curve. Other touch presets engage earlier without increasing top speed. */
    fun shapeTouch(
        x: Float,
        y: Float,
        sensitivity: Int,
    ): Pair<Float, Float> =
        if (sensitivity <= 25) {
            shape(x, y, sensitivity)
        } else {
            response(x, y, sensitivity, 0.10f, 0.25f)
        }

    private fun response(
        x: Float,
        y: Float,
        sensitivity: Int,
        deadzone: Float,
        linearWeight: Float,
    ): Pair<Float, Float> {
        if (!x.isFinite() || !y.isFinite()) return 0f to 0f
        val magnitude = sqrt(x * x + y * y)
        if (magnitude <= deadzone) return 0f to 0f
        val travel = (magnitude.coerceAtMost(1f) - deadzone) / (1f - deadzone)
        val speed =
            (linearWeight * travel + (1f - linearWeight) * travel * travel) *
                (sensitivity.coerceIn(25, 100) / 100f)
        return (x / magnitude * speed) to (y / magnitude * speed)
    }
}
