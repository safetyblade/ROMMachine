package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
        report.observedAtMillis?.let { observedAt ->
            Text(
                "Last checked: ${DateFormat.getDateTimeInstance().format(Date(observedAt))}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        report.systems.forEach { fit ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${fit.systemId} · ${if (fresh) labelFor(fit.level) else "Not currently assessed"}",
                    style = MaterialTheme.typography.titleMedium,
                )
                fit.reasons.forEach { reason -> Text(reason, style = MaterialTheme.typography.bodySmall) }
                fit.readiness.forEach { evidence ->
                    Text("${evidence.engineId}: ${evidence.runtime}", style = MaterialTheme.typography.bodySmall)
                    evidence.version?.let { version ->
                        Text("Engine evidence: ${version.take(80)}", style = MaterialTheme.typography.bodySmall)
                    }
                    evidence.firmware.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (fresh && fit.totalEngines > 1) {
                    val manual = manualChoices[fit.systemId]
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = manual == null,
                            onClick = { onManualChoice(fit.systemId, null) },
                            label = { Text("Recommended") },
                        )
                        fit.eligibleEngineIds.forEach { engineId ->
                            FilterChip(
                                selected = manual == engineId,
                                onClick = { onManualChoice(fit.systemId, engineId) },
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
        FitLevel.RECOMMENDED -> "Recommended on this device"
        FitLevel.SUPPORTED -> "Supported on this device"
        FitLevel.NOT_RECOMMENDED -> "Not recommended on this device"
        FitLevel.UNKNOWN -> "Not assessed"
    }
