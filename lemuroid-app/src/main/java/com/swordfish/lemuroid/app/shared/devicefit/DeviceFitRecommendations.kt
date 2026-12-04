package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID

/**
 * DF-05 intelligent recommendations. Every recommendation is advisory and may
 * only initialise an UNSET preference, and only with explicit user approval.
 * Existing custom controller mappings, visual settings, engine choices and
 * per-game (cartridge-specific) overrides always win and are never overwritten.
 */
data class Recommendation<T>(
    val value: T,
    val reason: String,
    /** True when the target preference is currently unset and may be initialised. */
    val targetUnset: Boolean,
) {
    /** The value to apply, or null when approval is missing or the target is already set. */
    fun approvedValue(approved: Boolean): T? = if (approved && targetUnset) value else null
}

object DeviceFitRecommendations {
    const val VISUAL_ORIGINAL = "ORIGINAL"
    const val VISUAL_ENHANCED = "ENHANCED"
    const val VISUAL_RECOMMENDED = "RECOMMENDED"

    /** SmartVisual preset: enhanced output only where a comfortable route and GLES 3 exist. */
    fun visualPreset(
        system: SystemID,
        assessment: SystemAssessment?,
        hardware: HardwareEvidence,
        currentPreset: String?,
    ): Recommendation<String> {
        val glesMajor = (hardware.glesVersion.value ?: 0) ushr 16
        val value =
            when {
                assessment == null || assessment.suitability == Suitability.NOT_VERIFIED -> VISUAL_ORIGINAL
                assessment.suitability == Suitability.COMFORTABLE && glesMajor >= 3 -> VISUAL_ENHANCED
                assessment.suitability == Suitability.DEMANDING -> VISUAL_ORIGINAL
                else -> VISUAL_RECOMMENDED
            }
        return Recommendation(
            value = value,
            reason = "DeviceFit ${assessment?.suitability?.name ?: "NOT_VERIFIED"} for $system",
            targetUnset = currentPreset == null,
        )
    }

    /** Engine recommendation: the first eligible engine; a manual choice always wins. */
    fun engine(
        system: SystemID,
        eligibleEngineIds: List<String>,
        manualChoice: String?,
    ): Recommendation<String?> =
        Recommendation(
            value = manualChoice ?: eligibleEngineIds.firstOrNull(),
            reason =
                if (manualChoice != null) {
                    "Existing manual engine choice for $system is kept"
                } else {
                    "First eligible engine route for $system"
                },
            targetUnset = manualChoice == null,
        )

    /** Renderer recommendation from detected backends only. */
    fun renderer(
        hardware: HardwareEvidence,
        currentRenderer: String?,
    ): Recommendation<String> {
        val value =
            when {
                RenderingBackend.VULKAN in hardware.renderingBackends &&
                    (hardware.vulkanVersion.value ?: 0) >= 0x00401000 -> "Vulkan"
                RenderingBackend.OPENGL_ES in hardware.renderingBackends -> "OpenGL ES"
                else -> "OpenGL ES"
            }
        return Recommendation(
            value,
            "Detected rendering backends: ${hardware.renderingBackends}",
            currentRenderer == null,
        )
    }

    /** Controller preference suggestion; DeckFit (playability) stays a separate assessment. */
    fun controller(
        system: SystemID,
        hasTouchScreen: Boolean,
        currentMapping: String?,
    ): Recommendation<String> =
        Recommendation(
            value = if (hasTouchScreen) "Touch overlay with gamepad support" else "Gamepad",
            reason = "Default control surface for $system; custom mappings are preserved",
            targetUnset = currentMapping == null,
        )

    /**
     * Intelligent per-game Quick Setup initialisation: fills only keys that are
     * unset in the existing per-game map, and only when the user approved.
     * Existing per-game values — including explicit overrides — are returned unchanged.
     */
    fun initialiseQuickSetup(
        existingPerGame: Map<String, String>,
        recommended: Map<String, String>,
        approved: Boolean,
    ): Map<String, String> {
        if (!approved) return existingPerGame
        val merged = existingPerGame.toMutableMap()
        for ((key, value) in recommended) {
            if (key !in merged) merged[key] = value
        }
        return merged
    }

    /**
     * GEM recommendation hook: a ranking boost only. Comfortable systems rank
     * first, demanding systems are deprioritised, and nothing is ever hidden by
     * this score — visibility is DF-04's separate decision.
     */
    fun gemRankBoost(suitability: Suitability?): Double =
        when (suitability) {
            Suitability.COMFORTABLE -> 1.0
            Suitability.VARIABLE -> 0.5
            Suitability.DEMANDING -> 0.1
            Suitability.NOT_VERIFIED, null -> 0.0
        }

    fun <T> sortForGem(
        items: List<T>,
        systemOf: (T) -> SystemID,
        suitability: Map<SystemID, Suitability>,
    ): List<T> = items.sortedByDescending { gemRankBoost(suitability[systemOf(it)]) }

    /**
     * Support diagnostics export: assessment summary only. Contains no unique
     * hardware identifiers, serials, account IDs or file paths.
     */
    fun diagnosticsExport(
        assessments: List<SystemAssessment>,
        hardware: HardwareEvidence,
        currentContext: AssessmentContext,
    ): String {
        val builder = StringBuilder()
        builder.appendLine("CARTDECK DeviceFit diagnostics")
        builder.appendLine("Evidence fingerprint: ${hardware.fingerprint()}")
        builder.appendLine("Collected at: ${hardware.collectedAtMillis}")
        for (assessment in assessments.sortedBy { it.system.name }) {
            val stale = assessment.isStale(currentContext)
            builder.appendLine(
                "${assessment.system.name}: ${assessment.currentSuitability(currentContext)} " +
                    "(stored ${assessment.suitability}, readiness ${assessment.readiness}, " +
                    "evidence ${assessment.evidence}${if (stale) ", STALE" else ""})",
            )
            assessment.reasons.forEach { builder.appendLine("  - $it") }
        }
        return builder.toString()
    }
}
