package com.swordfish.lemuroid.app.shared.library

/*
 * B3-05c: pure screen cores for the cartridge management screen, over the
 * B2-06 logic layer. Three sections, three cores:
 *
 *  - the SAF write-upgrade card, driven by [SafWriteUpgradeController] with
 *    the picker attempt injected through [WriteUpgradeLauncher] (the host
 *    binds it to PREP-10's StorageFrameworkPickerLauncher write-access mode);
 *  - the delete confirmation, an explicit [DeletionPlan] form validated by
 *    [DeleteFlowOrchestrator] — the grouped-media refusal and the
 *    unspecified-progress refusal surface verbatim and cannot be confirmed
 *    past;
 *  - the cleanup-failure section, rendering a [CleanupFailureReport] as a
 *    list (the structured replacement for the PREP-10 snackbar).
 *
 * No rule is re-implemented here: canBrowse / canLaunch / canDelete come from
 * the controller, and every refusal string comes from the orchestrator.
 */

/** Host seam for the SAF write-access picker attempt; true only when the grant was taken. */
fun interface WriteUpgradeLauncher {
    fun launchWriteUpgrade(): Boolean
}

/** State-driven copy and affordances for the write-upgrade card. */
data class WriteUpgradeCardModel(
    val state: SafWriteAccessState,
    val headline: String,
    val body: String,
    val canBrowse: Boolean,
    val canLaunch: Boolean,
    val canDelete: Boolean,
    val showOffer: Boolean,
    val showDecline: Boolean,
    val showUpgrade: Boolean,
)

class WriteUpgradeCardCore(
    launcher: WriteUpgradeLauncher,
    initialState: SafWriteAccessState = SafWriteAccessState.READ_ONLY,
) {
    private val controller = SafWriteUpgradeController({ launcher.launchWriteUpgrade() }, initialState)

    val state: SafWriteAccessState get() = controller.state

    fun offer() = controller.offerUpgrade()

    fun decline() = controller.declineOffer()

    fun attempt() = controller.attemptUpgrade()

    fun model(): WriteUpgradeCardModel {
        val (headline, body) =
            when (controller.state) {
                SafWriteAccessState.READ_ONLY ->
                    "Write access not granted" to
                        "Browsing and launching work now. Deleting a cartridge from this " +
                        "folder needs write access to the folder."
                SafWriteAccessState.UPGRADE_OFFERED ->
                    "Upgrade to write access?" to
                        "Upgrade opens the system folder picker to grant write access. " +
                        "Decline keeps read-only access — browsing and launching work either way."
                SafWriteAccessState.WRITE_GRANTED ->
                    "Write access granted" to
                        "Cartridges in this folder can be deleted. Browsing and launching work as before."
                SafWriteAccessState.UPGRADE_DECLINED ->
                    "Write access declined" to
                        "Browsing and launching are unchanged. You can offer the upgrade " +
                        "again whenever you want to delete cartridges from this folder."
            }
        return WriteUpgradeCardModel(
            state = controller.state,
            headline = headline,
            body = body,
            canBrowse = controller.canBrowse,
            canLaunch = controller.canLaunch,
            canDelete = controller.canDelete,
            showOffer =
                controller.state != SafWriteAccessState.WRITE_GRANTED &&
                    controller.state != SafWriteAccessState.UPGRADE_OFFERED,
            showDecline = controller.state == SafWriteAccessState.UPGRADE_OFFERED,
            showUpgrade = controller.state == SafWriteAccessState.UPGRADE_OFFERED,
        )
    }
}

/** The delete-confirmation form model: the plan plus the orchestrator's verdict on it. */
data class DeletePlanFormModel(
    val plan: DeletionPlan,
    val canConfirm: Boolean,
    val refusalReason: String?,
)

class DeletePlanFormCore(
    cartridgeId: String,
) {
    var plan: DeletionPlan = DeletionPlan(cartridgeId = cartridgeId)
        private set

    fun setProgressHandling(handling: ProgressHandling) {
        plan = plan.copy(progressHandling = handling)
    }

    fun setGroupedMedia(grouped: Boolean) {
        plan = plan.copy(groupedMedia = grouped)
    }

    fun model(): DeletePlanFormModel =
        when (val check = DeleteFlowOrchestrator.validate(plan)) {
            is DeletionPlanCheck.Ready ->
                DeletePlanFormModel(
                    plan = check.plan,
                    canConfirm = true,
                    refusalReason = null,
                )
            is DeletionPlanCheck.Refused ->
                DeletePlanFormModel(plan = plan, canConfirm = false, refusalReason = check.reason)
        }
}

/** One cleanup-failure row: what failed, and whether retrying cleanup is meaningful. */
data class CleanupFailureRow(
    val recordType: String,
    val retryable: Boolean,
    val retryLabel: String,
)

data class CleanupFailureSectionModel(
    val visible: Boolean,
    val summary: String,
    val rows: List<CleanupFailureRow>,
)

object CleanupFailureSection {
    fun model(report: CleanupFailureReport): CleanupFailureSectionModel =
        CleanupFailureSectionModel(
            visible = report.hasFailures,
            summary = report.summaryMessage(),
            rows =
                report.items.map { item ->
                    CleanupFailureRow(
                        recordType = item.recordType,
                        retryable = item.retryable,
                        retryLabel = if (item.retryable) "Retry cleanup" else "Cannot be retried",
                    )
                },
        )
}
