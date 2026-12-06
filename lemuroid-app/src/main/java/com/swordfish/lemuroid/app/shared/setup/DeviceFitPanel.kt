package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

/**
 * DeviceFit step content for the unified setup panel (B2-01) and for the standalone
 * DeviceFit surface. Recommendations are labelled as recommendations; picking an
 * engine chip records a manual choice, which always wins. Nothing is applied to
 * graphics or engine settings by this surface.
 */
@Composable
fun DeviceFitWelcomeContent(
    report: DeviceFitReport,
    onReassess: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val fresh = report.isFresh(now)
    val names = remember { DeviceFitSystemCatalogue.all().associate { it.id.dbname to it.libretroFullName } }
    var showDetails by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("What your device can play", style = MaterialTheme.typography.titleLarge)
        Text("These are playability estimates, not a game benchmark. Actual results vary by game.")
        if (!fresh) {
            Text("Checking your device, or assessment unavailable. You can still customise or skip.")
        } else {
            DeviceFit.Estimate.entries.forEach { estimate ->
                val systems = report.systems.filter { DeviceFit.estimate(report, it, now) == estimate }
                val label =
                    when (estimate) {
                        DeviceFit.Estimate.COMFORTABLE -> "Likely comfortable"
                        DeviceFit.Estimate.VARIABLE -> "May vary by game"
                        DeviceFit.Estimate.DEMANDING -> "Demanding — game dependent"
                        DeviceFit.Estimate.INELIGIBLE -> "Current hardware requirements not met"
                        DeviceFit.Estimate.NOT_VERIFIED -> "Hardware assessment unavailable"
                    }
                Text("$label · ${systems.size}", style = MaterialTheme.typography.titleMedium)
                if (systems.isEmpty()) Text("None", style = MaterialTheme.typography.bodyMedium)
                systems.forEach { fit ->
                    Text(names[fit.systemId] ?: fit.systemId, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        readinessLabel(DeviceFit.readiness(report, fit, now)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        TextButton(onClick = { showDetails = !showDetails }) {
            Text(if (showDetails) "Hide device details" else "View device details")
        }
        if (showDetails && fresh) {
            val snapshot = report.snapshot
            Text("Android API ${snapshot.androidApi} · ${snapshot.architectures.sorted().joinToString()}")
            snapshot.processorCount?.let { Text("$it logical CPU cores") }
            snapshot.totalMemoryBytes?.let { Text("${it / (1024L * 1024L)} MB total RAM") }
            snapshot.availableStorageBytes?.let { Text("${it / (1024L * 1024L * 1024L)} GB free app storage") }
            snapshot.connectedGamepads?.let { Text("Connected gamepads: $it") }
            Text("Graphics driver and active renderer are verified during gameplay, not by this estimate.")
            Text("OpenGL ES ${snapshot.glesVersion ushr 16}.${snapshot.glesVersion and 0xffff}")
            Text(
                if (snapshot.vulkanVersion == 0) {
                    "Vulkan not reported"
                } else {
                    "Vulkan ${snapshot.vulkanVersion ushr 22}.${(snapshot.vulkanVersion ushr 12) and 0x3ff}"
                },
            )
        }
        TextButton(onClick = onReassess) { Text("Reassess device") }
        Text("Your choices, games and saves are preserved. BIOS and firmware can be added later.")
    }
}

@Composable
fun DeviceFitStepContent(
    report: DeviceFitReport,
    manualChoices: Map<String, String>,
    onManualChoice: (systemId: String, engineId: String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Recommendations for this device. Your choice always wins — nothing changes automatically.",
            style = MaterialTheme.typography.bodySmall,
        )
        val fresh = report.isFresh(System.currentTimeMillis())
        if (!fresh) Text("Assessment expired or refreshing; previous recommendations are not current.")
        if (report.systems.isEmpty()) Text("No assessment available yet. Reassess to try again.")
        report.observedAtMillis?.let { observedAt ->
            Text(
                "Last checked: ${DateFormat.getDateTimeInstance().format(Date(observedAt))}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val names = remember { DeviceFitSystemCatalogue.all().associate { it.id.dbname to it.libretroFullName } }
        report.systems.forEach { fit ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${names[fit.systemId] ?: fit.systemId} · " +
                        if (fresh) labelFor(fit.level) else "Not currently assessed",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    readinessLabel(DeviceFit.readiness(report, fit, System.currentTimeMillis())),
                    style = MaterialTheme.typography.bodySmall,
                )
                fit.reasons.forEach { reason -> Text(reason, style = MaterialTheme.typography.bodySmall) }
                fit.readiness.forEach { evidence ->
                    Text("${evidence.engineId}: ${evidence.runtime}", style = MaterialTheme.typography.bodySmall)
                    evidence.version?.let { version ->
                        Text("Engine evidence: ${version.take(80)}", style = MaterialTheme.typography.bodySmall)
                    }
                    evidence.firmware.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    evidence.presentationAdvice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    evidence.controlsAdvice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                val manual = manualChoices[fit.systemId]
                if (manual != null && (!fresh || manual !in fit.eligibleEngineIds)) {
                    Text(
                        "Saved choice: $manual — current eligibility not confirmed.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (fresh && (fit.totalEngines > 1 || manual != null)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        FilterChip(
                            selected = manual == null,
                            onClick = {
                                if (report.isFresh(System.currentTimeMillis())) onManualChoice(fit.systemId, null)
                            },
                            label = { Text("Recommended") },
                        )
                        fit.eligibleEngineIds.forEach { engineId ->
                            FilterChip(
                                selected = manual == engineId,
                                onClick = {
                                    if (report.isFresh(System.currentTimeMillis())) {
                                        onManualChoice(fit.systemId, engineId)
                                    }
                                },
                                label = { Text(engineId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun labelFor(level: FitLevel): String =
    when (level) {
        FitLevel.RECOMMENDED -> "Hardware requirements met"
        FitLevel.SUPPORTED -> "Some engine hardware requirements met"
        FitLevel.NOT_RECOMMENDED -> "Hardware requirements not met"
        FitLevel.UNKNOWN -> "Not assessed"
    }

private fun readinessLabel(readiness: DeviceFit.Readiness): String =
    when (readiness) {
        DeviceFit.Readiness.READY -> "Setup prerequisites met"
        DeviceFit.Readiness.CARTRIDGE_CHECK -> "Runtime eligible · check individual cartridge requirements"
        DeviceFit.Readiness.SETUP_REQUIRED -> "Setup required · review BIOS or firmware"
        DeviceFit.Readiness.RUNTIME_UNAVAILABLE -> "Runtime unavailable in this build or configuration"
        DeviceFit.Readiness.NOT_VERIFIED -> "Readiness not verified"
        DeviceFit.Readiness.INELIGIBLE -> "Hardware requirements not met"
    }
