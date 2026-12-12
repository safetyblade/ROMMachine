package com.swordfish.lemuroid.app.shared.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05c: thin Compose renderer for the cartridge management screen, in the
 * B2 panel pattern. Three sections drawn from the pure cores in
 * CartridgeManagementScreenModel.kt: the SAF write-upgrade card, the explicit
 * delete-plan confirmation, and the cleanup-failure report section.
 *
 * The delete confirm button is disabled whenever the orchestrator refuses
 * the plan, and the refusal reason is shown verbatim — grouped media and an
 * unchosen progress handling can never be confirmed past.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
 * .CARTRIDGE_MANAGEMENT ("library/cartridge/{cartridgeId}", parent HOME)
 * renders this screen via Wave3Hosts.CartridgeManagementDestination; the
 * cartridge context menu's "Cartridge management" entry opens it for
 * non-PC cartridges. The WriteUpgradeLauncher binds to
 * StorageFrameworkPickerLauncher's write-access mode (see the host for the
 * async-grant contract).
 */
@Composable
fun CartridgeManagementScreen(
    upgradeCard: WriteUpgradeCardModel,
    deleteForm: DeletePlanFormModel,
    cleanup: CleanupFailureSectionModel,
    onOfferUpgrade: () -> Unit,
    onDeclineUpgrade: () -> Unit,
    onAttemptUpgrade: () -> Unit,
    onProgressHandling: (ProgressHandling) -> Unit,
    onConfirmDelete: () -> Unit,
    onRetryCleanup: (String) -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cartridge management",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(upgradeCard.headline, style = MaterialTheme.typography.bodyMedium)
                Text(upgradeCard.body, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (upgradeCard.showOffer) {
                        Button(onClick = onOfferUpgrade) { Text("Offer write upgrade") }
                    }
                    if (upgradeCard.showUpgrade) {
                        Button(onClick = onAttemptUpgrade) { Text("Upgrade") }
                    }
                    if (upgradeCard.showDecline) {
                        TextButton(onClick = onDeclineUpgrade) { Text("Decline") }
                    }
                }
                Text(
                    "Delete from this folder: ${if (upgradeCard.canDelete) "available" else "needs write access"}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Delete this cartridge", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = deleteForm.plan.progressHandling == ProgressHandling.KEEP_PROGRESS,
                        onClick = { onProgressHandling(ProgressHandling.KEEP_PROGRESS) },
                        label = { Text("Keep saves and records") },
                    )
                    FilterChip(
                        selected = deleteForm.plan.progressHandling == ProgressHandling.DELETE_PROGRESS,
                        onClick = { onProgressHandling(ProgressHandling.DELETE_PROGRESS) },
                        label = { Text("Delete saves and records too") },
                    )
                }
                deleteForm.refusalReason?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = onConfirmDelete,
                    enabled = deleteForm.canConfirm && upgradeCard.canDelete,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Delete cartridge")
                }
                if (cleanup.visible) {
                    Text("Cleanup after delete", style = MaterialTheme.typography.bodyMedium)
                    Text(cleanup.summary, style = MaterialTheme.typography.bodySmall)
                    cleanup.rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(row.recordType, style = MaterialTheme.typography.bodyMedium)
                            if (row.retryable) {
                                TextButton(onClick = { onRetryCleanup(row.recordType) }) { Text(row.retryLabel) }
                            } else {
                                Text(row.retryLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
