package com.swordfish.lemuroid.app.mobile.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitAssessmentStore
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitHardwareCollector
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitLibraryFilter
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitRecommendations
import com.swordfish.lemuroid.app.shared.devicefit.RuntimeReadiness
import com.swordfish.lemuroid.app.shared.devicefit.SystemAssessment
import com.swordfish.lemuroid.app.shared.devicefit.SystemPreferences
import com.swordfish.lemuroid.app.shared.devicefit.SystemPreferencesStore
import com.swordfish.lemuroid.lib.library.SystemID

private fun suitabilityLabel(
    assessment: SystemAssessment,
    current: com.swordfish.lemuroid.app.shared.devicefit.AssessmentContext,
): String =
    when {
        assessment.readiness == RuntimeReadiness.INCOMPATIBLE -> "Not compatible"
        assessment.readiness == RuntimeReadiness.UNAVAILABLE -> "Runtime unavailable"
        assessment.isStale(current) -> "Not verified (stale)"
        else ->
            assessment
                .currentSuitability(
                    current,
                ).name
                .replace('_', ' ')
                .lowercase()
                .replaceFirstChar { it.uppercase() }
    }

/**
 * CARTVAULT > DeviceFit. Rerunning the assessment updates the assessment store
 * only — it never touches library preferences or any other setting.
 */
@Composable
fun DeviceFitScreen(
    modifier: Modifier = Modifier,
    onOpenSetup: () -> Unit = {},
    onOpenSystemManagement: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { DeviceFitAssessmentStore(context) }
    var assessments by remember { mutableStateOf(store.load()) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val hardware = remember { DeviceFitHardwareCollector.collect(context) }
    val currentContext = hardware.context("engine-v1", "settings-v1")
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("DeviceFit", style = MaterialTheme.typography.titleLarge)
        Text(
            "Advisory only. DeviceFit never blocks a game, changes a setting, or " +
                "rates a device by its model name.",
        )
        Button(
            onClick = {
                assessments =
                    DeviceFitHardwareCollector.assess(context, "engine-v1", "settings-v1")
                store.save(assessments)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Rerun DeviceFit") }
        OutlinedButton(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth()) { Text("Device Setup") }
        OutlinedButton(onClick = onOpenSystemManagement, modifier = Modifier.fillMaxWidth()) {
            Text("System Management")
        }
        if (assessments.isEmpty()) {
            Text("No assessment yet. Run DeviceFit to see per-system suitability.")
        }
        for (assessment in assessments.sortedBy { it.system.name }) {
            Text(
                "${assessment.system.name}: ${suitabilityLabel(assessment, currentContext)}",
                style = MaterialTheme.typography.titleSmall,
            )
            assessment.reasons.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        TextButton(onClick = { showDiagnostics = !showDiagnostics }) { Text("Support diagnostics") }
        if (showDiagnostics && assessments.isNotEmpty()) {
            Text(
                DeviceFitRecommendations.diagnosticsExport(assessments, hardware, currentContext),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * CARTVAULT > System Management (DF-04). Visibility and automatic import are
 * independent per-system switches. Turning a system off never deletes its ROMs,
 * saves, profiles or cartridge identities, and restoring it is instant.
 */
@Composable
fun SystemManagementScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SystemPreferencesStore(context) }
    var preferences by remember { mutableStateOf(store.load()) }

    fun update(next: SystemPreferences) {
        preferences = next
        store.save(next)
    }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("System Management", style = MaterialTheme.typography.titleLarge)
        Text("Hidden systems keep all ROMs, saves and identities. These switches never delete anything.")
        OutlinedButton(
            onClick = { update(DeviceFitLibraryFilter.restoreAllVisibility(preferences)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Restore all systems") }
        for (system in SystemID.entries.sortedBy { it.name }) {
            val visible = preferences.visibleSystems?.contains(system) ?: true
            val imports = preferences.automaticImportSystems?.contains(system) ?: true
            Text(system.name, style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Visible on Shelf / GEM")
                Switch(
                    checked = visible,
                    onCheckedChange = { on ->
                        val base = preferences.visibleSystems ?: SystemID.entries.toSet()
                        update(preferences.copy(visibleSystems = if (on) base + system else base - system))
                    },
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Automatic ROM import")
                Switch(
                    checked = imports,
                    onCheckedChange = { on ->
                        val base = preferences.automaticImportSystems ?: SystemID.entries.toSet()
                        update(preferences.copy(automaticImportSystems = if (on) base + system else base - system))
                    },
                )
            }
        }
    }
}
