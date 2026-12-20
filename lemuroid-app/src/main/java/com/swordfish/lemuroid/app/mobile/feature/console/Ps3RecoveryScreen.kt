package com.swordfish.lemuroid.app.mobile.feature.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal fun ps3EngineDisplayName(engineId: String): String =
    when (engineId) {
        "armsx3" -> "ARMSX3"
        "rpcs3-libretro" -> "RPCS3 Libretro"
        else -> engineId
    }

internal fun ps3AlternateEngineId(engineId: String): String = if (engineId == "armsx3") "rpcs3-libretro" else "armsx3"

internal enum class Ps3RecoveryCause(
    val title: String,
    val badge: String,
    val tone: StatusTone,
    val summary: String,
    val nextAction: String,
) {
    STARTUP_WAIT(
        title = "PS3 startup is taking longer than expected",
        badge = "Waiting",
        tone = StatusTone.WARNING,
        summary = "No new startup progress has been observed for two minutes. The engine is still active.",
        nextAction = "Keep waiting, copy the report for diagnosis, or retry the game.",
    ),
    SETUP_COMPLETED(
        title = "PS3 firmware preparation completed",
        badge = "Setup complete",
        tone = StatusTone.POSITIVE,
        summary =
            "Required system firmware modules were prepared for the selected engine. " +
                "Gameplay itself has not been verified yet.",
        nextAction = "Return to PlayStation 3 management or launch a PS3 cartridge from Shelf.",
    ),
    MISSING_FIRMWARE(
        title = "PS3 system firmware is required",
        badge = "Missing firmware",
        tone = StatusTone.WARNING,
        summary = "This engine does not yet have verified PlayStation 3 system firmware installed.",
        nextAction = "Open PS3 Setup and select official PS3UPDAT.PUP to prepare firmware without launching a game.",
    ),
    INVALID_FIRMWARE(
        title = "Selected PS3 firmware file was not accepted",
        badge = "Invalid firmware",
        tone = StatusTone.ERROR,
        summary =
            "The provided file failed PlayStation PUP header or module validation. " +
                "Any previous working firmware was preserved.",
        nextAction = "Download official PS3UPDAT.PUP from PlayStation Support and retry firmware preparation.",
    ),
    INSTALLATION_FAILURE(
        title = "PS3 firmware preparation did not complete",
        badge = "Installation failed",
        tone = StatusTone.ERROR,
        summary =
            "Native firmware installation stopped before required flash modules were confirmed. " +
                "Existing saves, licences and users were retained.",
        nextAction = "Retry firmware preparation or check Technical Details and Report a Problem.",
    ),
    ENGINE_UNAVAILABLE(
        title = "Selected PS3 engine is unavailable",
        badge = "Engine unavailable",
        tone = StatusTone.ERROR,
        summary = "The native PS3 engine library could not be verified or loaded on this device.",
        nextAction = "Verify engine availability under PS3 Setup or switch to the other included engine if available.",
    ),
    GUEST_INITIALIZATION_FAILURE(
        title = "PS3 guest initialisation stopped",
        badge = "Guest init failed",
        tone = StatusTone.ERROR,
        summary =
            "The PS3 engine did not complete guest boot before displaying frames. " +
                "Saves, firmware and virtual users remain intact.",
        nextAction =
            "Verify firmware and licence files, retry the engine, " +
                "or try the other PS3 engine (separate saves).",
    ),
    RENDERING_FAILURE(
        title = "PS3 video rendering did not start",
        badge = "Rendering failed",
        tone = StatusTone.ERROR,
        summary = "No operational display surface or rendered frame was confirmed from the PS3 graphics backend.",
        nextAction = "Retry launch, try the other PS3 engine, or send technical diagnostics via Report a Problem.",
    ),
    UNSUPPORTED_TITLE(
        title = "Title format or disc layout is unsupported",
        badge = "Unsupported title",
        tone = StatusTone.WARNING,
        summary = "The native PS3 engine rejected the title structure, disc location or decryption requirements.",
        nextAction = "Check title format, required RAP licence under PS3 Advanced, or try the other PS3 engine.",
    ),
    GAME_LAUNCH_FAILURE(
        title = "PS3 game launch stopped",
        badge = "Launch failed",
        tone = StatusTone.ERROR,
        summary =
            "The PS3 game session exited before operational gameplay started. " +
                "Existing saves and firmware were preserved.",
        nextAction = "Retry launch, verify setup, or try the other PS3 engine.",
    ),
    UNCLASSIFIED_RUNTIME_FAILURE(
        title = "PS3 runtime stopped before gameplay",
        badge = "Runtime stopped",
        tone = StatusTone.ERROR,
        summary =
            "An unclassified PS3 runtime interruption occurred before gameplay became active. " +
                "No specific fault was assumed beyond available logs.",
        nextAction = "Inspect technical details, retry, verify engine setup, or send a diagnostic report.",
    ),
}

internal object Ps3RecoveryClassifier {
    fun classify(
        isSetupMode: Boolean,
        setupSucceeded: Boolean,
        firmwareReady: Boolean,
        message: String,
        report: String,
    ): Ps3RecoveryCause {
        if (isSetupMode && setupSucceeded) return Ps3RecoveryCause.SETUP_COMPLETED
        val combined = "$message\n$report".lowercase(java.util.Locale.ROOT)
        return when {
            combined.contains("not a ps3 pup") ||
                combined.contains("invalid pup") ||
                combined.contains("sceuf") ||
                combined.contains("firmware_version") ->
                Ps3RecoveryCause.INVALID_FIRMWARE
            combined.contains("missing firmware") ||
                combined.contains("firmware_missing") ||
                combined.contains("open ps3 setup to install firmware") ||
                (!firmwareReady && !isSetupMode && combined.contains("firmware")) ->
                Ps3RecoveryCause.MISSING_FIRMWARE
            isSetupMode ||
                combined.contains("ps3_firmware_native_rejected") ||
                combined.contains("liblv2.sprx is missing") ||
                combined.contains("install_failed") ->
                Ps3RecoveryCause.INSTALLATION_FAILURE
            combined.contains("not packaged") ||
                combined.contains("integrity check failed") ||
                combined.contains("engine is missing") ||
                combined.contains("requires arm64 android 13") ->
                Ps3RecoveryCause.ENGINE_UNAVAILABLE
            combined.contains("unsupported_disc_type") ||
                combined.contains("decryption_error") ||
                combined.contains("invalid_bdvd_folder") ||
                combined.contains("wrong_disc_location") ||
                combined.contains("invalid_file_or_folder") ->
                Ps3RecoveryCause.UNSUPPORTED_TITLE
            combined.contains("surface_attached=false") ||
                combined.contains("vulkan") ||
                combined.contains("renderer") ||
                combined.contains("swapchain") ->
                Ps3RecoveryCause.RENDERING_FAILURE
            combined.contains("guest stopped") ||
                combined.contains("boot_result=") && !combined.contains("boot_result=no_errors") &&
                !combined.contains("boot_result=not_returned") ->
                Ps3RecoveryCause.GUEST_INITIALIZATION_FAILURE
            !isSetupMode && combined.contains("game") ->
                Ps3RecoveryCause.GAME_LAUNCH_FAILURE
            else -> Ps3RecoveryCause.UNCLASSIFIED_RUNTIME_FAILURE
        }
    }
}

/**
 * Dedicated PS3 setup and failed-launch recovery screen (FINISH-QA-02E).
 * Strictly excludes normal gameplay actions (Resume, Save & Load, gameplay controls)
 * whenever no operational gameplay session exists.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Ps3SetupAndRecoveryScreen(
    title: String,
    engineId: String,
    isSetupMode: Boolean,
    cause: Ps3RecoveryCause,
    message: String,
    diagnosticReport: String,
    canRetry: Boolean,
    canTryAlternateEngine: Boolean,
    canImportFirmware: Boolean,
    onRetry: () -> Unit,
    onTryAlternateEngine: () -> Unit,
    onOpenSetup: () -> Unit,
    onImportFirmware: () -> Unit,
    onCopyReport: () -> Unit,
    onReportProblem: () -> Unit,
    onReturnToShelf: () -> Unit,
    onKeepWaiting: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val engineName = ps3EngineDisplayName(engineId)
    val alternateName = ps3EngineDisplayName(ps3AlternateEngineId(engineId))
    var technicalExpanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isSetupMode) "PlayStation 3 Setup" else "PlayStation 3 Recovery",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        ReadinessStatusPill(label = cause.badge, tone = cause.tone)
                    }
                    Text(
                        text = "$title · Engine: $engineName (Experimental)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = cause.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = cause.summary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (message.isNotBlank()) {
                        Text(
                            text = "Observed status: $message",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Installed firmware, virtual users, licences and save data have been retained.",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Next step: ${cause.nextAction}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Recovery actions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (onKeepWaiting != null) {
                        Button(onClick = onKeepWaiting, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Keep waiting")
                        }
                    }
                    if (canImportFirmware) {
                        Button(
                            onClick = onImportFirmware,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Select PS3UPDAT.PUP for $engineName")
                        }
                    }
                    if (canRetry) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Retry $engineName")
                        }
                    }
                    if (canTryAlternateEngine) {
                        OutlinedButton(
                            onClick = onTryAlternateEngine,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Try $alternateName (separate firmware & saves)")
                        }
                    }
                    if (onKeepWaiting == null) {
                        OutlinedButton(
                            onClick = onOpenSetup,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Complete PS3 Setup & Console Management")
                        }
                    }
                    OutlinedButton(
                        onClick = onReturnToShelf,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Return to Shelf")
                    }
                    HorizontalDivider()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TextButton(
                            onClick = { technicalExpanded = !technicalExpanded },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text(if (technicalExpanded) "Hide technical details" else "View technical details")
                        }
                        TextButton(
                            onClick = onCopyReport,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Copy diagnostics")
                        }
                        TextButton(
                            onClick = onReportProblem,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Report a Problem")
                        }
                    }
                    if (technicalExpanded) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = diagnosticReport.ifBlank { "No native diagnostic lines recorded." },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
