package com.swordfish.lemuroid.app.shared.setup

import kotlin.math.roundToInt

/**
 * Capability index v1: provisional resource headroom, not an FPS prediction or benchmark.
 * Reference targets are transparent product heuristics, not measured emulator requirements.
 * Mandatory engine compatibility is a separate gate. Unknown resources are never guessed.
 */
internal object DeviceFitScoring {
    const val MODEL = "Capability index v1"

    data class Target(
        val cores: Int,
        val ramGiB: Int,
    )

    data class Score(
        val value: Int,
        val target: Target,
    )

    private val light = Target(2, 2)
    private val standard = Target(4, 4)
    private val demanding = Target(8, 8)
    private val advanced = Target(8, 12)

    /** A fixed reference envelope makes the overall index comparable across catalogue changes. */
    fun overall(snapshot: DeviceCapabilitySnapshot): Score? = resourceScore(snapshot, advanced)

    fun console(
        report: DeviceFitReport,
        fit: SystemFit,
        now: Long,
    ): Score? {
        if (!report.isFresh(now) || fit.level == FitLevel.UNKNOWN) return null
        val target =
            when (DeviceFit.estimate(report, fit, now)) {
                DeviceFit.Estimate.COMFORTABLE -> light
                DeviceFit.Estimate.VARIABLE -> standard
                else -> if (fit.systemId in setOf("wiiu", "xbox360", "ps3", "switch")) advanced else demanding
            }
        if (fit.level == FitLevel.NOT_RECOMMENDED) return Score(0, target)
        if (fit.eligibleEngineIds.isEmpty()) return null
        return resourceScore(report.snapshot, target)
    }

    private fun resourceScore(
        snapshot: DeviceCapabilitySnapshot,
        target: Target,
    ): Score? {
        val cores = snapshot.processorCount?.takeIf { it > 0 } ?: return null
        val ram = snapshot.totalMemoryBytes?.takeIf { it > 0 } ?: return null
        val cpu = (cores.toDouble() / target.cores).coerceAtMost(1.0)
        val memory = (ram.toDouble() / (target.ramGiB * 1024.0 * 1024 * 1024)).coerceAtMost(1.0)
        // A resource bottleneck caps headroom; extra cores cannot compensate for missing memory.
        return Score((100 * minOf(cpu, memory)).roundToInt(), target)
    }
}
