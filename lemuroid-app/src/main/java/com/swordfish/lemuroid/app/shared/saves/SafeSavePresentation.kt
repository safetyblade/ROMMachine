package com.swordfish.lemuroid.app.shared.saves

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// B3-03 SafeSave presentation core: pure formatting, row models and the restore
// flow state machine over B2-10's BackupLibrary / RestorePlanner. No Android
// types, no file IO, no native work — and no outcome is ever invented here:
// a restore can only reach Restored through an explicit adapter result event
// supplied by the host (the ENG-02 console save adapter). Without an adapter
// the flow parks at AwaitingAdapter with the plan intact.

/** One backup-library row: everything the library screen shows for one cartridge. */
data class BackupLibraryRow(
    val cartridgeId: String,
    val backupCount: Int,
    val totalBytes: Long,
    val totalSizeLabel: String,
    val latestBackupAt: Long?,
    val latestBackupLabel: String?,
    val originCounts: Map<BackupOrigin, Int>,
    val originsLabel: String,
)

/** One import-history row: the entry plus its outcome label and rollback badge visibility. */
data class ImportHistoryRow(
    val entry: ImportHistoryEntry,
    val outcomeLabel: String,
    val showRollbackBadge: Boolean,
)

object SafeSavePresentation {
    private const val KIB = 1024L
    private const val MIB = KIB * KIB

    /**
     * Truthful byte-size formatting: bytes below 1 KiB stay in B; KB/MB carry one
     * decimal rounded to nearest, and a value that would round up to 1024.0 KB is
     * promoted to MB rather than printed as an impossible size.
     */
    fun formatSize(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        if (value < KIB) return "$value B"
        val kbTenths = (value * 10 + KIB / 2) / KIB
        if (value < MIB && kbTenths < 10240L) return "${kbTenths / 10}.${kbTenths % 10} KB"
        val mbTenths = (value * 10 + MIB / 2) / MIB
        return "${mbTenths / 10}.${mbTenths % 10} MB"
    }

    /** Deterministic UTC timestamp label for recorded backup/import times. */
    fun formatTimestamp(epochMillis: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(epochMillis))
    }

    fun originLabel(origin: BackupOrigin): String =
        when (origin) {
            BackupOrigin.IMPORT_SAFETY -> "Import safety"
            BackupOrigin.MANUAL_CAPTURE -> "Manual capture"
            BackupOrigin.PRE_RESTORE -> "Pre-restore"
            BackupOrigin.UNRECORDED -> "Origin not recorded"
        }

    fun outcomeLabel(stage: SaveImportStage): String =
        when (stage) {
            SaveImportStage.SELECTED -> "Selected"
            SaveImportStage.DETECTED -> "Detected"
            SaveImportStage.PREVIEWED -> "Previewed"
            SaveImportStage.BACKED_UP -> "Backed up"
            SaveImportStage.STAGED -> "Staged"
            SaveImportStage.VALIDATED -> "Validated"
            SaveImportStage.COMMITTED -> "Imported"
            SaveImportStage.ROLLED_BACK -> "Rolled back"
            SaveImportStage.REJECTED -> "Rejected"
        }

    fun stepLabel(step: RestoreStep): String =
        when (step) {
            RestoreStep.SAFETY_BACKUP_CURRENT_STATE -> "Back up current save first"
            RestoreStep.VALIDATE_BACKUP -> "Validate backup"
            RestoreStep.APPLY_BACKUP -> "Apply backup (console save adapter)"
            RestoreStep.VERIFY_RESTORED -> "Verify restored save"
        }

    fun libraryRows(library: BackupLibrary): List<BackupLibraryRow> =
        library.cartridges.map { cartridge ->
            val originCounts =
                BackupOrigin.entries.associateWith { origin ->
                    cartridge.backups.count { it.origin == origin }
                }
            BackupLibraryRow(
                cartridgeId = cartridge.cartridgeId,
                backupCount = cartridge.backups.size,
                totalBytes = cartridge.totalBytes,
                totalSizeLabel = formatSize(cartridge.totalBytes),
                latestBackupAt = cartridge.latestBackupAt,
                latestBackupLabel = cartridge.latestBackupAt?.let { formatTimestamp(it) },
                originCounts = originCounts,
                originsLabel =
                    BackupOrigin.entries
                        .filter { (originCounts[it] ?: 0) > 0 }
                        .joinToString(" · ") { "${originLabel(it)}: ${originCounts[it]}" },
            )
        }

    fun importHistoryRows(entries: List<ImportHistoryEntry>): List<ImportHistoryRow> =
        entries.map { entry ->
            ImportHistoryRow(
                entry = entry,
                outcomeLabel = outcomeLabel(entry.record.outcome),
                // The badge is derived from the live index by BackupLibrary, never stored.
                showRollbackBadge = entry.rollbackAvailable,
            )
        }
}

/** States of the restore flow. There is deliberately no path to Restored without an adapter result. */
sealed interface RestoreFlowState {
    data object Idle : RestoreFlowState

    data class BackupChosen(
        val plan: RestorePlan,
    ) : RestoreFlowState

    data class Refused(
        val reason: String,
    ) : RestoreFlowState

    data class AwaitingAdapter(
        val plan: RestorePlan,
        val completedSteps: Set<RestoreStep>,
    ) : RestoreFlowState {
        /** True once the host-completable steps are done and only the adapter's APPLY step remains. */
        val waitingForAdapter: Boolean
            get() =
                RestoreStep.SAFETY_BACKUP_CURRENT_STATE in completedSteps &&
                    RestoreStep.VALIDATE_BACKUP in completedSteps &&
                    RestoreStep.APPLY_BACKUP !in completedSteps

        /** True only when the flow state itself records the safety backup step as completed. */
        val safetyBackupCompleted: Boolean
            get() = RestoreStep.SAFETY_BACKUP_CURRENT_STATE in completedSteps
    }

    data class ApplyFailed(
        val plan: RestorePlan,
        val completedSteps: Set<RestoreStep>,
        val adapterMessage: String?,
        /** Derived from the plan's safety-backup step: rollback exists only if that step completed. */
        val rollbackAvailable: Boolean,
    ) : RestoreFlowState

    data class Restored(
        val plan: RestorePlan,
        val completedSteps: Set<RestoreStep>,
    ) : RestoreFlowState
}

/** Inputs to the restore flow. AdapterApplied is supplied by the host only when a real adapter ran. */
sealed interface RestoreFlowEvent {
    data class ChooseBackup(
        val result: RestorePlanResult,
    ) : RestoreFlowEvent

    data object ConfirmPlan : RestoreFlowEvent

    data class HostStepCompleted(
        val step: RestoreStep,
    ) : RestoreFlowEvent

    data class AdapterApplied(
        val success: Boolean,
        val message: String? = null,
    ) : RestoreFlowEvent

    data object Cancel : RestoreFlowEvent
}

/**
 * The restore flow state machine. Host-completable steps are exactly
 * SAFETY_BACKUP_CURRENT_STATE then VALIDATE_BACKUP, in plan order; APPLY_BACKUP
 * can only be completed by an AdapterApplied event, and VERIFY_RESTORED only
 * follows a successful apply. Events that do not apply to the current state are
 * ignored, so no caller can skip the mandatory safety backup or fake a restore.
 */
class RestoreFlow {
    var state: RestoreFlowState = RestoreFlowState.Idle
        private set

    fun dispatch(event: RestoreFlowEvent): RestoreFlowState {
        state =
            when (val current = state) {
                is RestoreFlowState.Idle -> reduceIdle(current, event)
                is RestoreFlowState.BackupChosen -> reduceChosen(current, event)
                is RestoreFlowState.Refused -> reduceRefused(current, event)
                is RestoreFlowState.AwaitingAdapter -> reduceAwaiting(current, event)
                is RestoreFlowState.ApplyFailed -> reduceTerminal(current, event)
                is RestoreFlowState.Restored -> reduceTerminal(current, event)
            }
        return state
    }

    private fun reduceIdle(
        current: RestoreFlowState.Idle,
        event: RestoreFlowEvent,
    ): RestoreFlowState =
        when (event) {
            is RestoreFlowEvent.ChooseBackup -> chosen(event.result)
            else -> current
        }

    private fun reduceChosen(
        current: RestoreFlowState.BackupChosen,
        event: RestoreFlowEvent,
    ): RestoreFlowState =
        when (event) {
            is RestoreFlowEvent.ConfirmPlan ->
                RestoreFlowState.AwaitingAdapter(current.plan, emptySet())
            is RestoreFlowEvent.ChooseBackup -> chosen(event.result)
            is RestoreFlowEvent.Cancel -> RestoreFlowState.Idle
            else -> current
        }

    private fun reduceRefused(
        current: RestoreFlowState.Refused,
        event: RestoreFlowEvent,
    ): RestoreFlowState =
        when (event) {
            is RestoreFlowEvent.ChooseBackup -> chosen(event.result)
            is RestoreFlowEvent.Cancel -> RestoreFlowState.Idle
            else -> current
        }

    private fun reduceAwaiting(
        current: RestoreFlowState.AwaitingAdapter,
        event: RestoreFlowEvent,
    ): RestoreFlowState =
        when (event) {
            is RestoreFlowEvent.HostStepCompleted -> completeHostStep(current, event.step)
            is RestoreFlowEvent.AdapterApplied -> applyAdapterResult(current, event)
            is RestoreFlowEvent.Cancel -> RestoreFlowState.Idle
            else -> current
        }

    private fun reduceTerminal(
        current: RestoreFlowState,
        event: RestoreFlowEvent,
    ): RestoreFlowState =
        when (event) {
            is RestoreFlowEvent.ChooseBackup -> chosen(event.result)
            is RestoreFlowEvent.Cancel -> RestoreFlowState.Idle
            else -> current
        }

    private fun chosen(result: RestorePlanResult): RestoreFlowState =
        when (result) {
            is RestorePlanResult.Planned -> RestoreFlowState.BackupChosen(result.plan)
            is RestorePlanResult.Refused -> RestoreFlowState.Refused(result.reason)
        }

    private fun completeHostStep(
        current: RestoreFlowState.AwaitingAdapter,
        step: RestoreStep,
    ): RestoreFlowState {
        // Only the safety backup and validation are host-completable, strictly in
        // plan order; APPLY_BACKUP and VERIFY_RESTORED can never be marked here.
        val nextHostStep =
            current.plan.steps.firstOrNull {
                it != RestoreStep.APPLY_BACKUP && it != RestoreStep.VERIFY_RESTORED && it !in current.completedSteps
            }
        if (step != nextHostStep) return current
        return current.copy(completedSteps = current.completedSteps + step)
    }

    private fun applyAdapterResult(
        current: RestoreFlowState.AwaitingAdapter,
        event: RestoreFlowEvent.AdapterApplied,
    ): RestoreFlowState {
        // The adapter may only report once the host steps are done; an early or
        // stray adapter event changes nothing.
        if (!current.waitingForAdapter) return current
        return if (event.success) {
            RestoreFlowState.Restored(current.plan, current.plan.steps.toSet())
        } else {
            RestoreFlowState.ApplyFailed(
                plan = current.plan,
                completedSteps = current.completedSteps,
                adapterMessage = event.message,
                rollbackAvailable = current.safetyBackupCompleted,
            )
        }
    }
}
