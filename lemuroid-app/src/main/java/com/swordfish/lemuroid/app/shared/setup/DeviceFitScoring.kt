package com.swordfish.lemuroid.app.shared.setup

import kotlin.math.roundToInt

/**
 * Reference-backed capability index v2. Published reference measurements are not
 * local measurements, minimum emulator requirements, or FPS forecasts.
 * Unmatched silicon retains the explicitly provisional resource index.
 */
internal object DeviceFitScoring {
    const val MODEL = "Capability index v2"

    data class Target(
        val cores: Int,
        val ramGiB: Int,
        val cpuReference: Int = 0,
        val gpuReference: Int = 0,
    )

    data class Score(
        val value: Int,
        val target: Target,
        val reference: String? = null,
        val ratio: Double = value / 100.0,
        val limiting: String = "",
        val evidence: String = "",
    )

    private data class Silicon(
        val name: String,
        val singleCore: Int,
        val graphics: Int,
    )

    // Conservative published Geekbench 6 single-core and Wild Life Extreme high anchors.
    // See docs/engineering/DECKFIT-CALIBRATION.md for source and scope.
    private val silicon =
        mapOf(
            "s5e8835" to Silicon("Exynos 1380 reference", 1027, 811),
            "exynos1380" to Silicon("Exynos 1380 reference", 1027, 811),
            "s5e9945" to Silicon("Exynos 2400 family conservative reference", 2153, 3861),
            "exynos2400e" to Silicon("Exynos 2400e reference", 2153, 3861),
            "exynos2400" to Silicon("Exynos 2400 family conservative reference", 2153, 3861),
        )

    private val light = Target(2, 2, 500, 300)
    private val standard = Target(4, 4, 1027, 811)
    private val demanding = Target(8, 6, 1566, 2208)
    private val advanced = Target(8, 6, 2153, 3861)
    private val overall = Target(8, 8, 2187, 4960)
    private val legacyAdvanced = Target(8, 12)

    fun overall(snapshot: DeviceCapabilitySnapshot): Score? =
        referenceScore(snapshot, overall) ?: resourceScore(snapshot, legacyAdvanced)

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
        val legacy =
            when (target) {
                advanced -> legacyAdvanced
                demanding -> Target(8, 8)
                else -> target.copy(cpuReference = 0, gpuReference = 0)
            }
        return referenceScore(report.snapshot, target) ?: resourceScore(report.snapshot, legacy)
    }

    fun label(score: Score?): String =
        when {
            score == null -> "Unknown"
            score.ratio == 0.0 -> "Ineligible"
            score.ratio >= 0.995 && score.ratio < 1.0 -> "<1×"
            else -> String.format(java.util.Locale.ROOT, "%.2f×", score.ratio)
        }

    fun challenging(score: Score?): Boolean = score != null && score.ratio > 0 && score.ratio < 1

    /** Only the legacy index saturates at the target. It cannot measure game speed or compatibility. */
    fun suitability(
        system: String,
        score: Score?,
    ): String =
        when {
            score == null -> "Insufficient evidence"
            score.value == 0 -> "Not recommended"
            challenging(
                score,
            ) -> if (score.reference == null) "Below resource target · GPU unverified" else "Below reference target"
            score.reference == null -> "CPU cores and memory only · GPU unverified"
            system in setOf("xbox360", "wiiu", "switch") -> "Meets reference target · check individual games"
            else -> "Meets reference target"
        }

    private fun referenceScore(
        snapshot: DeviceCapabilitySnapshot,
        target: Target,
    ): Score? {
        // A phone marketing name is not a hardware probe. Exact platform and
        // compatible graphics APIs are required; unknown identities remain uncalibrated.
        val key = snapshot.socModel?.lowercase()?.filter { it.isLetterOrDigit() } ?: return null
        val profile = silicon[key] ?: return null
        if ("arm64-v8a" !in snapshot.architectures || snapshot.vulkanVersion < 0x00401000) return null
        val ram = snapshot.totalMemoryBytes?.takeIf { it > 0 } ?: return null
        val memory = ram / (target.ramGiB * 1024.0 * 1024 * 1024)
        val cpu = profile.singleCore.toDouble() / target.cpuReference
        val graphics = profile.graphics.toDouble() / target.gpuReference
        val ratio = minOf(cpu, graphics, memory)
        return Score(
            (100 * ratio.coerceAtMost(1.0)).roundToInt(),
            target,
            profile.name,
            ratio,
            when (ratio) {
                cpu -> "CPU"
                graphics -> "GPU"
                else -> "RAM"
            },
            "Reference · Geekbench 6 single ${profile.singleCore} · Wild Life Extreme ${profile.graphics}",
        )
    }

    private fun resourceScore(
        snapshot: DeviceCapabilitySnapshot,
        target: Target,
    ): Score? {
        val cores = snapshot.processorCount?.takeIf { it > 0 } ?: return null
        val ram = snapshot.totalMemoryBytes?.takeIf { it > 0 } ?: return null
        val cpu = cores.toDouble() / target.cores
        val memory = ram.toDouble() / (target.ramGiB * 1024L * 1024 * 1024)
        val ratio = minOf(cpu, memory)
        return Score(
            (100 * ratio.coerceAtMost(1.0)).roundToInt(),
            target,
            null,
            ratio,
            if (cpu <= memory) "Cores" else "RAM",
        )
    }
}
