package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeviceFitWelcomeContent(
    report: DeviceFitReport,
    onReassess: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val fresh = report.isFresh(now)
    val names = remember { DeviceFitSystemCatalogue.all().associate { it.id.dbname to it.libretroFullName } }
    var showDetails by remember { mutableStateOf(false) }
    var showAllSystems by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("What your device can play", style = MaterialTheme.typography.titleLarge)
        Text("Scores estimate hardware only. Check each console’s setup in Vault → Consoles before playing.")
        if (!fresh) {
            Text("Checking your device, or assessment unavailable. You can still customise or skip.")
        } else {
            val overall = DeviceFitScoring.overall(report.snapshot)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("DeviceFit", style = MaterialTheme.typography.titleMedium)
                    Text(
                        overall?.let { "${it.value} / 100" } ?: "Not scored",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        if (overall?.reference != null) {
                            "Reference-backed hardware estimate"
                        } else {
                            "Resource headroom · provisional estimate"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        if (overall?.reference != null) {
                            "Published CPU and GPU reference measurements; actual game performance varies."
                        } else {
                            "CPU cores and RAM against reference targets. GPU speed is not measured."
                        },
                    )
                }
            }
            Text(
                "Each console has a different target. Meeting it scores 100 and does not predict frame rate.",
                style = MaterialTheme.typography.bodySmall,
            )
            var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
            var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
            androidx.compose.material3.OutlinedTextField(query, {
                query = it
            }, Modifier.fillMaxWidth(), label = { Text("Find a console") }, singleLine = true)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Ready to try", "Setup required", "Below target").forEach { key ->
                    FilterChip(filter == key, { filter = key }, { Text(key) })
                }
            }
            val ranked =
                report.systems.filter { fit ->
                    val alias =
                        when (fit.systemId) {
                            "psp" -> "PlayStation Portable"
                            "psx" -> "PS1 PlayStation"
                            "gc" -> "GameCube NGC"
                            "md" -> "Genesis Mega Drive"
                            "xbox360" -> "Xbox 360 X360"
                            else -> ""
                        }
                    val matches = "${names[fit.systemId]} ${fit.systemId} $alias".contains(query.trim(), true)
                    val readiness = DeviceFit.readiness(report, fit, now)
                    fit.systemId in names && matches &&
                        when (filter) {
                            "Ready to try" -> DeviceFit.readiness(report, fit, now) == DeviceFit.Readiness.READY
                            "Setup required" -> readiness == DeviceFit.Readiness.SETUP_REQUIRED
                            "Below target" -> DeviceFitScoring.challenging(DeviceFitScoring.console(report, fit, now))
                            else -> true
                        }
                }.sortedByDescending { DeviceFitScoring.console(report, it, now)?.value ?: -1 }
            if (ranked.isEmpty()) Text("No matches. Clear the search or choose All.")
            val visible = if (showAllSystems) ranked else ranked.take(4)
            visible.forEach { fit ->
                val score = DeviceFitScoring.console(report, fit, now)
                val evidence = report.gameplay.firstOrNull { it.systemId == fit.systemId }
                var expanded by remember(fit.systemId) { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(names[fit.systemId] ?: fit.systemId, modifier = Modifier.weight(1f))

                        TextButton(onClick = { expanded = !expanded }) {
                            Text(if (expanded) "Less" else "Details")
                        }
                    }
                    Text(
                        readinessLabel(DeviceFit.readiness(report, fit, now)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(DeviceFitScoring.suitability(fit.systemId, score), style = MaterialTheme.typography.bodySmall)
                    if (fit.systemId == "xbox360") {
                        Text(
                            "Xbox 360 compatibility varies by game and engine. A launch does not verify smooth play.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        score?.let { "Hardware estimate · ${it.value}/100 of target" } ?: "Estimate unknown",
                    )
                    if (expanded) Text("Session history records play, not frame rate or compatibility across games.")
                    if (evidence != null && evidence.localSessions > 0) {
                        Text(
                            if (evidence.currentBuildSessions > 0) {
                                "Local gameplay observed · current build"
                            } else {
                                "Local gameplay observed · earlier software"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        evidence.engine?.let {
                            Text("Observed engine: $it", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (evidence != null && evidence.historySessions > 0) {
                        Text("Play history recorded · device not verified", style = MaterialTheme.typography.bodySmall)
                    }
                    if (expanded) {
                        score?.target?.let { target ->
                            if (score.reference != null) {
                                Text(score.reference)
                                Text("CPU target ${target.cpuReference} · GPU target ${target.gpuReference}")
                            } else {
                                Text("Reference: ${target.cores} cores · ${target.ramGiB} GiB RAM")
                            }
                        }
                        fit.reasons.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        fit.readiness.forEach { item ->
                            Text("${item.engineId}: ${item.runtime}", style = MaterialTheme.typography.bodySmall)
                            item.firmware.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    HorizontalDivider()
                }
            }
            if (ranked.size > 4) {
                TextButton(onClick = { showAllSystems = !showAllSystems }) {
                    Text(if (showAllSystems) "Show fewer consoles" else "View all ${ranked.size} consoles")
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
