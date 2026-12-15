package com.swordfish.lemuroid.app.mobile.feature.console

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.shared.support.SupportReport

/**
 * Shared authoritative readiness states for complex console setup and management (FINISH-QA-02F).
 * Never infer missing files from a failed check, installed firmware from selection,
 * or working gameplay from firmware verification.
 */
internal enum class ConsoleReadinessState(
    val label: String,
    val tone: StatusTone,
) {
    NOT_CHECKED("Not checked", StatusTone.NEUTRAL),
    REQUIRED("Required", StatusTone.WARNING),
    SELECTED("Selected", StatusTone.INFO),
    VALIDATING("Validating", StatusTone.INFO),
    INSTALLING("Installing", StatusTone.INFO),
    INSTALLED("Installed", StatusTone.INFO),
    VERIFICATION_REQUIRED("Verification required", StatusTone.WARNING),
    VERIFIED("Verified", StatusTone.POSITIVE),
    READY_TO_ATTEMPT_GAMEPLAY("Ready to attempt gameplay", StatusTone.POSITIVE),
    GAMEPLAY_OBSERVED("Gameplay observed", StatusTone.POSITIVE),
    UNAVAILABLE("Unavailable", StatusTone.ERROR),
    FAILED("Failed", StatusTone.ERROR),
    CANCELLED("Cancelled", StatusTone.NEUTRAL),
}

internal enum class StatusTone {
    POSITIVE,
    INFO,
    WARNING,
    ERROR,
    NEUTRAL,
}

internal enum class ConsoleManagementSection(val label: String) {
    OVERVIEW("Overview"),
    SETUP("Setup"),
    GAMES("Games"),
    ADVANCED("Advanced"),
}

internal data class StatusPill(
    val label: String,
    val tone: StatusTone,
)

/**
 * Typed player-facing and technical outcome for setup, installation, verification,
 * refresh, or launch operations (FINISH-QA-02C / 02E / 02F).
 */
internal data class ConsoleOperationOutcome(
    val operationId: String,
    val operationName: String,
    val consoleName: String,
    val succeeded: Boolean,
    val cancelled: Boolean = false,
    val started: Boolean = true,
    val stage: String? = null,
    val headline: String,
    val plainExplanation: String,
    val dataRetentionNote: String = "Existing cartridge records, saves and source files have been retained.",
    val completionNote: String = "",
    val recommendedNextAction: String = "",
    val technicalDetails: String = "",
    val diagnosticReceipt: String = "",
    val isStorageLock: Boolean = false,
    val canRetry: Boolean = false,
    val canCheckEngineStatus: Boolean = false,
)

internal object ConsoleOperationParser {
    private val stagePrefix = Regex("^\\[([A-Z0-9_]+)\\]\\s*(.*)$")

    fun parseVitaOutcome(
        operationName: String,
        operationId: String,
        succeeded: Boolean,
        rawReceipt: String?,
        evidenceSummary: String,
    ): ConsoleOperationOutcome {
        val raw = rawReceipt?.trim().orEmpty()
        val match = stagePrefix.matchEntire(raw)
        val stage = match?.groupValues?.getOrNull(1)
        val body = match?.groupValues?.getOrNull(2)?.ifBlank { raw } ?: raw

        if (succeeded) {
            return ConsoleOperationOutcome(
                operationId = operationId,
                operationName = operationName,
                consoleName = "PlayStation Vita",
                succeeded = true,
                started = true,
                stage = stage ?: "COMPLETED",
                headline = "$operationName completed",
                plainExplanation = body.ifBlank { "The Vita operation completed." },
                dataRetentionNote = "Existing cartridge records and source files remain intact.",
                completionNote = "Verification result updated from the native Vita3K host.",
                technicalDetails = raw.ifBlank { "Outcome: OK" },
                diagnosticReceipt = evidenceSummary,
            )
        }

        val cancelled =
            raw.contains("cancelled", ignoreCase = true) &&
                !raw.contains("STORAGE_LOCK", ignoreCase = true)
        if (cancelled) {
            return ConsoleOperationOutcome(
                operationId = operationId,
                operationName = operationName,
                consoleName = "PlayStation Vita",
                succeeded = false,
                cancelled = true,
                started = !raw.contains("before changes", ignoreCase = true),
                stage = stage ?: "CANCELLED",
                headline = "$operationName cancelled",
                plainExplanation =
                    body.ifBlank {
                        "The operation was cancelled before modifying Vita system or game data."
                    },
                dataRetentionNote = "Existing cartridge records, saves and source files have been retained.",
                completionNote = "Installation or verification did not complete.",
                recommendedNextAction = "You can restart this step whenever you are ready.",
                technicalDetails = raw.ifBlank { "Operation cancelled by player or interrupted." },
                diagnosticReceipt = evidenceSummary,
                canRetry = true,
            )
        }

        val isStorageLock =
            stage == "STORAGE_LOCK" ||
                raw.contains("STORAGE_LOCK", ignoreCase = true) ||
                raw.contains("Another game or storage operation is active", ignoreCase = true)

        if (isStorageLock) {
            val detailBlock =
                buildString {
                    appendLine("Operation: $operationName ($operationId)")
                    appendLine("Failed stage: STORAGE_LOCK")
                    appendLine("Raw receipt: ${raw.ifBlank { "STORAGE_LOCK" }}")
                    if (evidenceSummary.isNotBlank()) {
                        appendLine("Native receipt: $evidenceSummary")
                    }
                }.trim()
            return ConsoleOperationOutcome(
                operationId = operationId,
                operationName = operationName,
                consoleName = "PlayStation Vita",
                succeeded = false,
                started = true,
                stage = "STORAGE_LOCK",
                headline = "Vita storage could not be accessed.",
                plainExplanation =
                    "The operation stopped at the storage-lock stage before Vita3K could " +
                        "verify or modify system files. This does not confirm that firmware or " +
                        "fonts are missing, invalid or corrupt.",
                dataRetentionNote = "Existing cartridge records and source files have been retained.",
                completionNote = "Installation and verification did not complete.",
                recommendedNextAction =
                    "Retry the operation, check Vita engine status, or share technical details " +
                        "through Report a Problem if the storage-lock failure repeats.",
                technicalDetails = detailBlock,
                diagnosticReceipt = evidenceSummary,
                isStorageLock = true,
                canRetry = true,
                canCheckEngineStatus = true,
            )
        }

        val isNoReceipt =
            evidenceSummary.contains("No native installation receipt", ignoreCase = true) &&
                raw.isBlank()

        val headline =
            when {
                stage == "PUP_FORMAT" -> "Selected file is not a valid PlayStation PUP package."
                stage == "DOCUMENT_ACCESS" -> "Selected file could not be read."
                stage == "PACKAGE_STAGING" -> "Package staging stopped before installation."
                stage == "ENGINE_AVAILABILITY" || stage == "NATIVE_LIBRARY" ->
                    "PlayStation Vita engine is unavailable."
                stage == "NATIVE_FIRMWARE_INSTALL" -> "Vita firmware installation did not complete."
                stage == "NATIVE_LICENCE_IMPORT" -> "Vita licence was not accepted."
                stage == "REQUEST_VALIDATION" -> "Operation could not start."
                isNoReceipt -> "Vita verification has not completed."
                else -> "$operationName did not complete."
            }

        val explanation =
            when {
                stage == "PUP_FORMAT" ->
                    "The file header does not match an official PlayStation PUP archive (SCEUF). " +
                        "Download the official PSVUPDAT.PUP or PSP2UPDAT.PUP package and try again."
                stage == "ENGINE_AVAILABILITY" || stage == "NATIVE_LIBRARY" ->
                    "The embedded Vita3K runtime is unavailable on this device or build. " +
                        "Check engine availability under Advanced."
                body.isNotBlank() -> body
                else ->
                    "The operation stopped before completion. Existing data has not been removed."
            }

        val techDetails =
            buildString {
                appendLine("Operation: $operationName ($operationId)")
                appendLine("Stage: ${stage ?: "UNSPECIFIED"}")
                appendLine("Raw receipt: ${raw.ifBlank { "No receipt returned" }}")
                if (evidenceSummary.isNotBlank()) {
                    appendLine("Native receipt: $evidenceSummary")
                }
            }.trim()

        return ConsoleOperationOutcome(
            operationId = operationId,
            operationName = operationName,
            consoleName = "PlayStation Vita",
            succeeded = false,
            started = stage != "REQUEST_VALIDATION",
            stage = stage ?: "FAILED",
            headline = headline,
            plainExplanation = explanation,
            dataRetentionNote = "Existing cartridge records and source files have been retained.",
            completionNote = "Installation or verification did not complete.",
            recommendedNextAction =
                "Review the setup requirements below, retry the operation, or send diagnostics via Report a Problem.",
            technicalDetails = techDetails,
            diagnosticReceipt = evidenceSummary,
            canRetry = stage != "ENGINE_AVAILABILITY" && stage != "NATIVE_LIBRARY",
            canCheckEngineStatus = true,
        )
    }
}

@Composable
internal fun ReadinessStatusPill(
    label: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
) {
    val (container, content, border) =
        when (tone) {
            StatusTone.POSITIVE ->
                Triple(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                )
            StatusTone.INFO ->
                Triple(
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                )
            StatusTone.WARNING ->
                Triple(
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                )
            StatusTone.ERROR ->
                Triple(
                    MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                )
            StatusTone.NEUTRAL ->
                Triple(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                )
        }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConsoleManagementHeader(
    consoleName: String,
    subtitle: String,
    iconRes: Int,
    statusPills: List<StatusPill>,
    onOpenHelp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(48.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = consoleName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onOpenHelp != null) {
                    OutlinedButton(
                        onClick = onOpenHelp,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Help", maxLines = 1, softWrap = false)
                    }
                }
            }
            if (statusPills.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    statusPills.forEach { pill ->
                        ReadinessStatusPill(label = pill.label, tone = pill.tone)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConsoleSectionTabs(
    selected: ConsoleManagementSection,
    onSelect: (ConsoleManagementSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ConsoleManagementSection.entries.forEach { section ->
            FilterChip(
                selected = selected == section,
                onClick = { onSelect(section) },
                label = {
                    Text(
                        text = section.label,
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
internal fun ConsoleOperationProgressCard(
    operationName: String,
    stageLabel: String,
    detail: String? = null,
    progress: Float? = null,
    canCancel: Boolean = false,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = operationName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                ReadinessStatusPill(label = stageLabel, tone = StatusTone.INFO)
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (canCancel && onCancel != null) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Cancel operation")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConsoleOperationResultCard(
    outcome: ConsoleOperationOutcome,
    onRetry: (() -> Unit)? = null,
    onCheckEngineStatus: (() -> Unit)? = null,
    onReturnToSetup: (() -> Unit)? = null,
    onReportProblem: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var technicalExpanded by rememberSaveable(outcome.operationId, outcome.stage) { mutableStateOf(false) }
    val (container, content, border, pill) =
        when {
            outcome.succeeded ->
                Quad(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    MaterialTheme.colorScheme.onSurface,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                    StatusPill("Completed", StatusTone.POSITIVE),
                )
            outcome.cancelled ->
                Quad(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurface,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    StatusPill("Cancelled", StatusTone.NEUTRAL),
                )
            else ->
                Quad(
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.onErrorContainer,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.65f),
                    StatusPill(
                        if (outcome.isStorageLock) "Storage access stopped" else "Failed",
                        StatusTone.ERROR,
                    ),
                )
        }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = outcome.operationName,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    modifier = Modifier.weight(1f),
                )
                ReadinessStatusPill(label = pill.label, tone = pill.tone)
            }
            Text(
                text = outcome.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = content,
            )
            Text(
                text = outcome.plainExplanation,
                style = MaterialTheme.typography.bodySmall,
                color = content,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text =
                        "Started: ${if (outcome.started) "Yes" else "No"} · " +
                            "Stage: ${outcome.stage ?: "Unspecified"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = content,
                )
                if (outcome.completionNote.isNotBlank()) {
                    Text(
                        text = outcome.completionNote,
                        style = MaterialTheme.typography.labelMedium,
                        color = content,
                    )
                }
                Text(
                    text = outcome.dataRetentionNote,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = content,
                )
                if (outcome.recommendedNextAction.isNotBlank()) {
                    Text(
                        text = "Next step: ${outcome.recommendedNextAction}",
                        style = MaterialTheme.typography.bodySmall,
                        color = content,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (outcome.canRetry && onRetry != null) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Retry", maxLines = 1, softWrap = false)
                    }
                }
                if (outcome.canCheckEngineStatus && onCheckEngineStatus != null) {
                    OutlinedButton(
                        onClick = onCheckEngineStatus,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Check engine status", maxLines = 1, softWrap = false)
                    }
                }
                if (!outcome.succeeded && onReturnToSetup != null) {
                    OutlinedButton(
                        onClick = onReturnToSetup,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Return to setup", maxLines = 1, softWrap = false)
                    }
                }
                if (outcome.technicalDetails.isNotBlank() || outcome.diagnosticReceipt.isNotBlank()) {
                    TextButton(
                        onClick = { technicalExpanded = !technicalExpanded },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text(
                            if (technicalExpanded) "Hide technical details" else "View technical details",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (!outcome.succeeded && onReportProblem != null) {
                    TextButton(
                        onClick = onReportProblem,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Report a Problem", maxLines = 1, softWrap = false)
                    }
                }
                if (onDismiss != null) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("Dismiss", maxLines = 1, softWrap = false)
                    }
                }
            }
            if (technicalExpanded) {
                HorizontalDivider(color = border.copy(alpha = 0.5f))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Technical diagnostics",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (outcome.technicalDetails.isNotBlank()) {
                            Text(
                                text = outcome.technicalDetails,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (outcome.diagnosticReceipt.isNotBlank() &&
                            !outcome.technicalDetails.contains(outcome.diagnosticReceipt)
                        ) {
                            Text(
                                text = "Receipt: ${outcome.diagnosticReceipt}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun openConsoleSupportReport(
    context: Context,
    consoleName: String,
    engineName: String?,
    operationName: String,
    stage: String?,
    technicalDetails: String,
    diagnosticReceipt: String,
) {
    val summary =
        buildString {
            appendLine("Console: $consoleName")
            if (!engineName.isNullOrBlank()) appendLine("Engine: $engineName")
            appendLine("Operation: $operationName")
            if (!stage.isNullOrBlank()) appendLine("Stage: $stage")
            if (technicalDetails.isNotBlank()) {
                appendLine()
                appendLine(technicalDetails)
            }
            if (diagnosticReceipt.isNotBlank() && !technicalDetails.contains(diagnosticReceipt)) {
                appendLine()
                appendLine("Receipt: $diagnosticReceipt")
            }
        }.trim()
    val report =
        SupportReport.create(
            source = "console_management",
            category = "$consoleName · $operationName",
            diagnostic = summary.take(3500),
            system = consoleName,
            engine = engineName,
            launchStage = stage,
        )
    context.startActivity(SupportActivity.intent(context, report = report))
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
