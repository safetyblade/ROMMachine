package com.swordfish.lemuroid.app.shared.saves

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

// B3-03 SafeSave manager screens over B2-10's BackupLibrary and the restore
// flow state machine in SafeSavePresentation.kt. Panel styling follows
// shared/main/QuickSetupPanel.kt.
//
// NAV HOOK — NOT MOUNTED on integration/wave3-consolidated (Phase B), with
// the precise missing piece: the lib saves store/workflow persistence
// extension named in SafeSaveLibrarySource.kt — in-tree backup records lack
// BackupRecord.origin, a single aggregate SHA-256, and
// sourceImportId/import-completion records, so no truthful BackupLibrary can
// be built from real data yet. That is store-layer feature work (Phase D),
// not a route or binding. MainRoute.SAFESAVE therefore keeps the working
// baseline product SafeSaveScreen; mounting this screen fed by an empty or
// fabricated library would be a false surface. When the store extension
// lands, the host wires SAFESAVE -> BackupLibraryScreen(library,
// onSelectBackup, onBack), drives RestoreFlow from onSelectBackup via
// RestorePlanner, and wires onSupportRequested to its Support surface.
//
// Truthfulness rule (GC01 C10): these screens render recorded state only.
// Executing APPLY_BACKUP belongs to the ENG-02 console save adapter, which is
// not built; no screen here claims a backup or restore happened unless the
// flow state records it.

@Composable
fun BackupLibraryScreen(
    library: BackupLibrary,
    onSelectBackup: (BackupRecord) -> Unit,
    onBack: () -> Unit,
) {
    val rows = SafeSavePresentation.libraryRows(library)
    SafeSavePanel(title = "Backup library", onBack = onBack) {
        if (rows.isEmpty()) {
            Text("No backups recorded yet.", style = MaterialTheme.typography.bodyMedium)
        }
        rows.forEach { row ->
            Text(row.cartridgeId, style = MaterialTheme.typography.titleMedium)
            Text(
                "${row.backupCount} backups · ${row.totalSizeLabel}" +
                    (row.latestBackupLabel?.let { " · latest $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
            if (row.originsLabel.isNotEmpty()) {
                Text(row.originsLabel, style = MaterialTheme.typography.bodySmall)
            }
            library.backupsFor(row.cartridgeId).forEach { backup ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${SafeSavePresentation.originLabel(backup.origin)} · " +
                                SafeSavePresentation.formatSize(backup.sizeBytes),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            SafeSavePresentation.formatTimestamp(backup.createdAt) +
                                if (backup.verified) " · verified" else " · not verified",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { onSelectBackup(backup) }) { Text("Restore…") }
                }
            }
        }
    }
}

@Composable
fun RestorePlannerScreen(
    flowState: RestoreFlowState,
    onConfirmPlan: () -> Unit,
    onCancel: () -> Unit,
    onSupportRequested: () -> Unit = {},
    commitAvailable: Boolean = true,
) {
    // The panel's Back button (onCancel) is present in EVERY state: no state of
    // this flow is a dead end.
    SafeSavePanel(title = "Restore backup", onBack = onCancel) {
        when (flowState) {
            is RestoreFlowState.Idle ->
                Text("Choose a backup from the library to plan a restore.", style = MaterialTheme.typography.bodyMedium)
            is RestoreFlowState.Refused -> {
                // Planner refusal reasons are shown verbatim, never paraphrased.
                Text(flowState.reason, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onSupportRequested) { Text("Get support") }
            }
            is RestoreFlowState.BackupChosen -> {
                RestorePlanSummary(flowState.plan)
                RestoreStepChecklist(flowState.plan, completedSteps = emptySet(), adapterPending = false)
                if (commitAvailable) {
                    Button(onClick = onConfirmPlan, modifier = Modifier.fillMaxWidth()) { Text("Confirm restore plan") }
                } else {
                    Text(
                        "Restore execution is unavailable until the console save adapter " +
                            "and ownership checks are connected.",
                    )
                    TextButton(onClick = onSupportRequested) { Text("Get support") }
                }
            }
            is RestoreFlowState.AwaitingAdapter -> {
                RestorePlanSummary(flowState.plan)
                RestoreStepChecklist(
                    flowState.plan,
                    completedSteps = flowState.completedSteps,
                    adapterPending = flowState.waitingForAdapter,
                )
                if (flowState.waitingForAdapter) {
                    Text(
                        if (flowState.safetyBackupCompleted) {
                            "This console's save adapter is not connected yet — your current save has " +
                                "been protected and nothing was overwritten."
                        } else {
                            "Waiting for the console save adapter."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = onSupportRequested) { Text("Get support") }
                }
            }
            is RestoreFlowState.ApplyFailed -> {
                RestorePlanSummary(flowState.plan)
                RestoreStepChecklist(
                    flowState.plan,
                    completedSteps = flowState.completedSteps,
                    adapterPending = false,
                )
                Text(
                    "The console save adapter could not apply this backup." +
                        (flowState.adapterMessage?.let { " $it" } ?: ""),
                    color = MaterialTheme.colorScheme.error,
                )
                if (flowState.rollbackAvailable) {
                    Text(
                        "Rollback is available: the safety backup taken before this restore can be restored.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                TextButton(onClick = onSupportRequested) { Text("Get support") }
            }
            is RestoreFlowState.Restored -> {
                RestorePlanSummary(flowState.plan)
                RestoreStepChecklist(
                    flowState.plan,
                    completedSteps = flowState.completedSteps,
                    adapterPending = false,
                )
                Text(
                    "Restore applied and verified by the console save adapter.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun ImportHistoryScreen(
    history: List<ImportHistoryEntry>,
    onRollbackRequested: (ImportHistoryEntry) -> Unit,
    onBack: () -> Unit = {},
    commitAvailable: Boolean = true,
) {
    val rows = SafeSavePresentation.importHistoryRows(history)
    SafeSavePanel(title = "Import history", onBack = onBack) {
        if (rows.isEmpty()) {
            Text("No imports recorded yet.", style = MaterialTheme.typography.bodyMedium)
        }
        rows.forEach { row ->
            val record = row.entry.record
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(record.fileName, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${record.cartridgeId} · ${row.outcomeLabel} · " +
                            SafeSavePresentation.formatTimestamp(record.completedAt),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                // Rollback is offered only when the live index says it is available.
                if (row.showRollbackBadge) {
                    if (commitAvailable) {
                        TextButton(onClick = { onRollbackRequested(row.entry) }) { Text("Rollback available") }
                    } else {
                        Text("Safety backup recorded; restore execution unavailable.")
                    }
                }
            }
        }
    }
}

@Composable
private fun RestorePlanSummary(plan: RestorePlan) {
    Text("Cartridge ${plan.targetCartridgeId}", style = MaterialTheme.typography.titleMedium)
    Text(
        "Backup ${plan.backup.backupId} · ${SafeSavePresentation.formatSize(plan.backup.sizeBytes)} · " +
            SafeSavePresentation.formatTimestamp(plan.backup.createdAt),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun RestoreStepChecklist(
    plan: RestorePlan,
    completedSteps: Set<RestoreStep>,
    adapterPending: Boolean,
) {
    plan.steps.forEach { step ->
        val status =
            when {
                step in completedSteps -> "Done"
                step == RestoreStep.APPLY_BACKUP && adapterPending -> "Waiting for the console save adapter"
                else -> "Pending"
            }
        Text(
            "${SafeSavePresentation.stepLabel(step)} — $status" +
                if (step == RestoreStep.SAFETY_BACKUP_CURRENT_STATE) " (mandatory, always first)" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SafeSavePanel(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            tonalElevation = 2.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Column(
                    Modifier.heightIn(max = (screenHeight * 0.49f).dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    content()
                }
                if (onBack != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onBack) { Text("Back") }
                    }
                }
            }
        }
    }
}
