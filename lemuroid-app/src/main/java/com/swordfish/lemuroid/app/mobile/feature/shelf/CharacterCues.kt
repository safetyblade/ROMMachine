package com.swordfish.lemuroid.app.mobile.feature.shelf

// Stable bits travel in the personal identity recipe, never in game or achievement data.
internal enum class CartEvent(val label: String) {
    HELLO("Greeting"),
    PROFILE("Open Profile"),
    OUTFIT("Change outfit"),
    COLLECTION("Open collection"),
    INSTALL("Installation"),
    PATCH("Patch complete"),
    ACHIEVEMENT("Achievement"),
    CLEAN("Cleanup"),
    RETURN("Return from game"),
    DEMO("Demonstrate personality"),
    LAUNCH("Launch game"),
    APPLIED("Apply design"),
}

// A pose is horizontal travel, rise, bank in degrees and arm lift. Hold repeated keys intentionally.
internal class PoseTrack(vararg keys: Int) {
    private val values = keys

    init {
        require(keys.size >= 8 && keys.size % 4 == 0)
    }

    fun sample(
        phase: Float,
        channel: Int,
    ): Float {
        val position = phase.coerceIn(0f, .99999f) * (values.size / 4 - 1)
        val k = position.toInt()
        val f = position - k
        val eased = f * f * (3f - 2f * f)
        val start = k * 4 + channel
        return values[start] + (values[start + 4] - values[start]) * eased
    }
}

internal object CharacterCues {
    // One complete phrase, then a personality-specific rest. Both use the shared Studio clock.
    private val phrases =
        intArrayOf(
            3200, 3000, 2100, 4900, 2000, 2750, 4400, 0, 3250, 3600, 2450, 2300, 4200, 5100, 1900, 4100, 2550, 3050,
        )
    private val rests =
        intArrayOf(
            3000, 3500, 1700, 5200, 2200, 2400, 600, 0, 4100, 2800, 3300, 3800, 2500, 1300, 1400, 2900, 3700, 1800,
        )

    fun phrase(character: Int) = phrases[character].coerceAtLeast(1)

    fun idlePhase(
        character: Int,
        time: Float,
    ): Float {
        val duration = phrase(character)
        return (time % (duration + rests[character]) / duration).coerceAtMost(1f)
    }

    fun posture(
        character: Int,
        phase: Float,
    ): Float {
        val arc = kotlin.math.sin(phase * 3.141593f)
        return when (character) {
            5 -> if (phase in 0.24f..0.72f) .055f else 0f
            8 -> arc * .09f
            9, 12 -> -arc * .045f
            10 -> kotlin.math.sin(phase * 6.283185f) * .08f
            11, 14 -> kotlin.math.sin(phase * (if (character == 11) 2 else 6) * 3.141593f) * .075f
            13, 15 -> -arc * .03f
            else -> 0f
        }
    }

    private fun pose(vararg frames: Int) = PoseTrack(0, 0, 0, 0, *frames, 0, 0, 0, 0)

    private val wave = pose(0, 2, -4, 80, 0, 2, -4, 110, 0, 2, -4, 65, 0, 2, -4, 105)
    private val cheer = pose(0, -2, 0, 10, 0, 6, -3, 108, 0, 4, 3, 100, 0, 4, 0, 100)
    private val steps = pose(-2, 0, 0, 0, -2, 0, 0, 0, -2, 2, 0, 75, -2, 2, 0, 75, 2, 2, 0, 75, 2, 0, 0, 0)
    val personalities =
        mapOf(
            1 to pose(0, 1, -3, 8, 0, -1, 2, 12),
            2 to pose(-2, 3, -6, 44, 1, -1, 3, 0, 3, 4, 8, 68),
            3 to pose(0, -2, -3, 0, 0, -2, -3, 0, 0, 1, 0, 0),
            4 to pose(-3, 0, -4, 20, -3, 3, 0, 35, 3, 3, 0, 35, 3, 0, 4, 20),
            5 to steps,
            6 to pose(-3, 3, -3, 14, 0, 5, 0, 18, 3, 2, 3, 14),
            8 to pose(0, 2, -3, 0, 0, 2, -3, 0, 1, 2, -4, 55, 1, 2, -4, 55, 0, 2, 0, 0),
            9 to pose(-2, 0, -8, 0, -2, 0, -8, 0, 3, 1, 10, 18, 3, 1, 10, 18, 2, 3, 3, 42),
            10 to pose(0, -3, 0, 0, -4, -3, -10, 0, -4, -3, -10, 0, 3, 3, 9, 56, 0, -1, 0, 0),
            11 to cheer,
            12 to pose(-3, 1, -5, 68, -3, 1, -5, 68, 0, 2, 0, 64, 3, 1, 5, 57, 3, 1, 5, 57),
            13 to pose(-2, 1, -5, 5, 0, 4, -6, 18, 1, 4, -6, 18, 3, 2, 1, 10),
            14 to pose(-3, 4, -8, 62, 0, -1, 0, 0, 3, 4, 8, 80, 0, -1, 0, 0, 0, 5, -4, 95),
            15 to pose(-2, 1, -4, 15, 0, 2, 2, 44, 2, 1, 5, 26, 1, -2, 6, 2),
            16 to wave,
            17 to pose(-3, -2, -6, 5, 0, 4, -3, 50, 3, 3, 5, 65, 3, -1, 6, 15),
        )

    // Opposing arm, foot travel, head tilt and gaze. These keys complement the original torso tracks.
    private val accents =
        mapOf(
            1 to pose(15, 0, 2, -1, 0, 0, -2, 1),
            2 to pose(75, 3, -6, -3, 5, -3, 3, 2, 20, 3, 8, 3),
            3 to pose(0, 0, -5, 0, 4, 0, -5, 0, 0, 0, 1, 0),
            4 to pose(75, 3, 0, -3, 75, 0, 0, -3, 0, -3, 0, 3, 0, 0, 0, 3),
            5 to pose(65, 3, 0, -3, 65, 3, 0, -3, 0, 0, 0, 3, 0, 0, 0, 3, 65, -3, 0, 0),
            6 to pose(25, 0, 4, -2, 42, 1, 0, 0, 25, 0, -4, 2),
            8 to pose(35, 2, -4, 2, 35, 0, -4, 2, 10, 0, -4, 2, 10, 0, -4, 2),
            9 to pose(12, 0, -9, -4, 12, 0, -9, -4, 4, 1, 9, 4, 4, 1, 9, 4, 42, 0, 0, 0),
            10 to pose(0, 0, 0, 3, 85, 2, 9, 4, 85, 2, 9, 4, 0, -2, -9, -4, 0, 0, 0, 2),
            11 to pose(10, 0, 0, 0, 112, 3, -5, 0, 100, -3, 5, 0, 100, 0, 0, 0),
            12 to pose(92, 2, -3, -4, 92, 0, -3, -4, 80, 0, 0, 0, 12, -2, 4, 4, 12, 0, 4, 4),
            13 to pose(8, 0, -6, -2, 24, 0, -8, -1, 35, 0, -6, 0, 18, 0, -3, 1),
            14 to pose(0, 4, 6, 3, 80, -3, -4, -3, 0, 4, 6, 3, 80, -3, -4, -3, 110, 2, 0, 0),
            15 to pose(54, 1, 4, -2, 27, 0, 2, 0, 8, -1, -3, 2, 30, 1, 6, 0),
            16 to pose(18, 0, -3, 1, 30, 1, 3, -1, 18, 0, -3, 1, 30, 1, 3, -1),
            17 to pose(75, -4, 0, -3, 10, 3, -5, 2, 50, -3, 4, 3, 0, 3, 0, 3),
        )

    fun accent(
        personality: Int,
        phase: Float,
        channel: Int,
    ) = accents[personality]?.sample(phase, channel) ?: 0f

    val events =
        mapOf(
            CartEvent.HELLO to wave,
            CartEvent.PROFILE to pose(0, 1, 0, 12, 0, -2, 6, 24, 0, 1, 0, 10),
            CartEvent.OUTFIT to pose(-2, 2, -9, 25, 2, 2, 9, 38, 0, 2, 0, 20),
            CartEvent.COLLECTION to pose(-2, 0, -4, 0, 2, 2, 7, 55, 2, 2, 7, 55),
            CartEvent.INSTALL to pose(0, -2, 0, 0, 0, 5, 0, 95, 0, 2, 0, 50),
            CartEvent.PATCH to pose(-2, -1, -5, 45, 2, 2, 6, 78, 2, 2, 6, 78),
            CartEvent.ACHIEVEMENT to cheer,
            CartEvent.CLEAN to pose(-3, 0, -6, 30, 3, 0, 7, 60, 0, 1, 0, 12),
            CartEvent.LAUNCH to pose(0, -3, 6, 5, 2, 0, 8, 35, 4, 6, -8, 90),
            CartEvent.APPLIED to pose(-3, 0, -7, 12, 0, 3, 0, 90, 3, 0, 7, 12, 0, -1, 0, 0),
            CartEvent.RETURN to pose(1, 3, -5, 80, 1, 2, 2, 40, 0, 2, -2, 82),
        )
}
