package com.swordfish.lemuroid.app.shared.library

/*
 * B2-06 cartridge-management logic layer over PREP-10 (PR #430).
 *
 * Pure Kotlin (no Android types) so the state machines and refusal rules can be
 * verified by a standalone harness: the Android-facing glue (the SAF picker
 * activity and [GameDeleter]) stays where PREP-10 put it, and this layer drives
 * its seams. Nothing here weakens a PREP-10 safeguard: grouped-media deletion
 * stays refused, the shared-source and managed-PC refusals stay underneath in
 * [GameDeleter], and a declined write upgrade never touches browsing/launching.
 */

/** Write-access state of the library folder, as surfaced to the user. */
enum class SafWriteAccessState {
    /** Only the PREP-10 read grant is held; browsing and launching work, deletion cannot. */
    READ_ONLY,

    /** The deliberate write upgrade has been offered and not yet answered. */
    UPGRADE_OFFERED,

    /** The read+write grant was taken; deletion from the folder is possible. */
    WRITE_GRANTED,

    /** The user (or the provider) declined the upgrade; read access is untouched. */
    UPGRADE_DECLINED,
}

/**
 * State machine for the SAF write-upgrade entry point PREP-10 left UI-gated.
 *
 * [attemptUpgrade] is the seam the settings UI wires to PREP-10's
 * `upgradeLibraryFolderWriteAccess` (it returns whether the read+write grant
 * was actually taken). Decline is safe by construction: [canBrowse] and
 * [canLaunch] are true in every state, including after a refusal, and a failed
 * attempt lands in [SafWriteAccessState.UPGRADE_DECLINED], from which the
 * upgrade may be offered again.
 */
class SafWriteUpgradeController(
    private val attemptUpgrade: () -> Boolean,
    initialState: SafWriteAccessState = SafWriteAccessState.READ_ONLY,
) {
    var state: SafWriteAccessState = initialState
        private set

    /** Browsing never depends on write access. */
    val canBrowse: Boolean get() = true

    /** Launching never depends on write access. */
    val canLaunch: Boolean get() = true

    /** Deleting from the library folder needs the write grant. */
    val canDelete: Boolean get() = state == SafWriteAccessState.WRITE_GRANTED

    /** Offer the upgrade; only meaningful before it is granted. */
    fun offerUpgrade(): Boolean {
        if (state == SafWriteAccessState.WRITE_GRANTED || state == SafWriteAccessState.UPGRADE_OFFERED) {
            return false
        }
        state = SafWriteAccessState.UPGRADE_OFFERED
        return true
    }

    /** The user declined at the offer, before any system picker was shown. */
    fun declineOffer(): Boolean {
        if (state != SafWriteAccessState.UPGRADE_OFFERED) return false
        state = SafWriteAccessState.UPGRADE_DECLINED
        return true
    }

    /**
     * Run the upgrade attempt (the picker + persistable-grant seam). A refusal
     * or provider failure is a decline, not an error: state, folder and read
     * grant are exactly as before, which the seam itself guarantees.
     */
    fun attemptUpgrade(): Boolean {
        check(state == SafWriteAccessState.UPGRADE_OFFERED) { "Write upgrade has not been offered" }
        val granted = runCatching { attemptUpgrade.invoke() }.getOrDefault(false)
        state =
            if (granted) {
                SafWriteAccessState.WRITE_GRANTED
            } else {
                SafWriteAccessState.UPGRADE_DECLINED
            }
        return granted
    }
}

/** How a deletion plan treats the cartridge's progress (saves, records, identity). */
enum class ProgressHandling {
    /** Media-only deletion (PREP-10 shipped default): retired identity and saves are kept. */
    KEEP_PROGRESS,

    /** Explicit opt-in: progress, saves and per-cartridge records are deleted too. */
    DELETE_PROGRESS,

    /** The plan does not say. Such a plan must never reach the deleter. */
    UNSPECIFIED,
}

/**
 * An explicit deletion plan. [progressHandling] defaults to
 * [ProgressHandling.UNSPECIFIED] on purpose: the flow refuses to proceed until
 * the caller has stated the keep-progress semantics, so no deletion can happen
 * under an assumed default.
 */
data class DeletionPlan(
    val cartridgeId: String,
    val groupedMedia: Boolean = false,
    val progressHandling: ProgressHandling = ProgressHandling.UNSPECIFIED,
) {
    /** The `deleteProgress` flag [GameDeleter] consumes; valid only on a ready plan. */
    val deleteProgress: Boolean get() = progressHandling == ProgressHandling.DELETE_PROGRESS

    /** True when this plan is the media-only, keep-progress deletion. */
    val isMediaOnly: Boolean get() = progressHandling == ProgressHandling.KEEP_PROGRESS
}

/** Outcome of validating a [DeletionPlan] before any deletion is attempted. */
sealed interface DeletionPlanCheck {
    /** The plan is explicit and may proceed to [GameDeleter]. */
    data class Ready(
        val plan: DeletionPlan,
    ) : DeletionPlanCheck

    /** The plan is refused before any mutation, with the reason to surface. */
    data class Refused(
        val reason: String,
    ) : DeletionPlanCheck
}

/**
 * Delete-flow orchestration: validates plans before [GameDeleter] runs.
 * Grouped-media deletion stays REFUSED exactly as at PREP-10 head (a deferred
 * enhancement, not a blocker); an unspecified progress handling is refused so
 * the keep-progress semantics are always a deliberate caller choice.
 */
object DeleteFlowOrchestrator {
    const val GROUPED_REFUSAL = "Grouped media cannot be removed safely"
    const val UNSPECIFIED_REFUSAL =
        "Choose whether to keep this cartridge's saves and records before deleting"

    fun validate(plan: DeletionPlan): DeletionPlanCheck {
        if (plan.progressHandling == ProgressHandling.UNSPECIFIED) {
            return DeletionPlanCheck.Refused(UNSPECIFIED_REFUSAL)
        }
        if (plan.groupedMedia) return DeletionPlanCheck.Refused(GROUPED_REFUSAL)
        return DeletionPlanCheck.Ready(plan)
    }
}

/** One record type whose post-delete cleanup failed, and whether a retry can help. */
data class CleanupFailureItem(
    val recordType: String,
    val retryable: Boolean,
)

/**
 * User-surfaced report model for PREP-10's [GameDeleteResult] cleanup failures
 * (Step 5 returned them; MainActivity names them in a snackbar). This model is
 * the structured form a richer surface (dialog / report screen) renders: which
 * items failed, whether retrying cleanup is meaningful, and the inert-orphan
 * framing — a failed cleanup can never restore the deleted game.
 */
data class CleanupFailureReport(
    val cartridgeId: String,
    val items: List<CleanupFailureItem>,
) {
    val hasFailures: Boolean get() = items.isNotEmpty()

    val retryableItems: List<CleanupFailureItem> get() = items.filter { it.retryable }

    /** One-line user message, matching the framing PREP-10's snackbar uses. */
    fun summaryMessage(): String =
        if (!hasFailures) {
            "Game deleted"
        } else {
            "Game deleted. Could not clean up: " +
                items.joinToString(", ") { it.recordType } +
                ". Those records are inert and cannot restore the game."
        }

    companion object {
        /**
         * Build a report from a delete result. [nonRetryableTypes] names record
         * types whose cleanup cannot be retried (the record is gone with the
         * cartridge); everything else is offered as retryable.
         */
        fun from(
            cartridgeId: String,
            cleanupFailures: List<String>,
            nonRetryableTypes: Set<String> = emptySet(),
        ): CleanupFailureReport =
            CleanupFailureReport(
                cartridgeId = cartridgeId,
                items =
                    cleanupFailures.map { label ->
                        CleanupFailureItem(recordType = label, retryable = label !in nonRetryableTypes)
                    },
            )
    }
}
