package com.swordfish.lemuroid.app.shared.game.pc

/*
 * B3-05h: pure screen core for the PC cartridge journey screen, over the
 * B2-13 progress repository and resume checker. The model is built from
 * [PcJourneyProgress.from] plus [PcJourneyResumeChecker.check] against the
 * bundle listing the host supplies through [PcBundleListingProvider] (the
 * host builds the listing from the published PcWineFolderBundle manifest).
 *
 * The advance action is B2-13's named wiring: each advance appends the
 * current step to the recorded progress and persists it through the
 * repository immediately — progress is never held only in memory. Advance is
 * refused in the RECOVERY state (files are missing; restoring them comes
 * first) and once the journey is complete. Execution itself is ENG-04: this
 * screen records journey progress and never claims the game runs.
 */

/** Host seam: the bundle listing for one cartridge, from the published manifest. */
fun interface PcBundleListingProvider {
    fun listingFor(cartridgeId: String): PcBundleListing
}

enum class PcStepStatus { COMPLETED, CURRENT, UPCOMING }

data class PcStepRowModel(
    val step: PcJourneyStep,
    val label: String,
    val status: PcStepStatus,
)

data class PcJourneyBannerModel(
    val kind: PcResumeKind,
    val text: String,
    val missingPaths: List<String>,
    val actionLabel: String?,
)

data class PcJourneyScreenModel(
    val cartridgeId: String,
    val steps: List<PcStepRowModel>,
    val banner: PcJourneyBannerModel,
    val isComplete: Boolean,
)

class PcJourneyScreenCore(
    private val repository: PcJourneyProgressRepository,
    private val listingProvider: PcBundleListingProvider,
) {
    fun model(cartridgeId: String): PcJourneyScreenModel {
        val state = repository.load(cartridgeId)
        val check = PcJourneyResumeChecker.check(state, listingProvider.listingFor(cartridgeId))
        val progress =
            PcJourneyProgress.from(
                state ?: PcJourneyProgressState(cartridgeId = cartridgeId, completedSteps = emptyList()),
            )
        val steps =
            PcJourneyStep.entries.map { step ->
                PcStepRowModel(
                    step = step,
                    label = PcJourneyProgress.actionFor(step),
                    status =
                        when {
                            step in progress.completedSteps -> PcStepStatus.COMPLETED
                            step == progress.currentStep -> PcStepStatus.CURRENT
                            else -> PcStepStatus.UPCOMING
                        },
                )
            }
        val banner =
            when (check.kind) {
                PcResumeKind.RESUME ->
                    PcJourneyBannerModel(
                        kind = check.kind,
                        text = check.message,
                        missingPaths = emptyList(),
                        actionLabel = check.resumeFromStep?.let { "Resume: ${stepName(it)}" },
                    )
                PcResumeKind.RECOVERY ->
                    PcJourneyBannerModel(
                        kind = check.kind,
                        text = check.message,
                        missingPaths = check.missingPaths,
                        actionLabel = null,
                    )
                PcResumeKind.NOT_STARTED ->
                    PcJourneyBannerModel(
                        kind = check.kind,
                        text = check.message,
                        missingPaths = emptyList(),
                        actionLabel = "Begin journey",
                    )
            }
        return PcJourneyScreenModel(
            cartridgeId = cartridgeId,
            steps = steps,
            banner = banner,
            isComplete = progress.isComplete,
        )
    }

    /**
     * Records the current step as complete and persists through the repository.
     * Returns false — and writes nothing — in RECOVERY or when complete.
     */
    fun advance(cartridgeId: String): Boolean {
        val state = repository.load(cartridgeId)
        val check = PcJourneyResumeChecker.check(state, listingProvider.listingFor(cartridgeId))
        if (check.kind == PcResumeKind.RECOVERY) return false
        val current =
            state ?: PcJourneyProgressState(cartridgeId = cartridgeId, completedSteps = emptyList())
        val progress = PcJourneyProgress.from(current)
        val step = progress.currentStep ?: return false
        repository.save(current.copy(completedSteps = current.completedSteps + step))
        return true
    }

    private fun stepName(step: PcJourneyStep): String =
        step.name
            .lowercase()
            .replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
}
