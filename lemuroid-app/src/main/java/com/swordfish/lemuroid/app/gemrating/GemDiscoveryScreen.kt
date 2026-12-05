package com.swordfish.lemuroid.app.gemrating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05g: thin Compose renderer for the GEM Discovery screen, in the B2
 * panel pattern. Sections render in the model's own order, each with its
 * provenance basis label; rows show the title, system, the score exactly as
 * recorded (or "Unrated"), the classification, and the UVL metadata badge
 * when present. An empty model shows the truthful empty state.
 *
 * // NAV HOOK — NOT MOUNTED on integration/wave3-consolidated (Phase B), with
 * the precise missing piece: the RANK-03-FINAL record adapter that produces
 * GemMergedProvenanceRecord with the five-gate fields this screen's filter
 * requires (GEM lane / B3-09 follow-up). No in-tree producer of that record
 * exists outside harnesses, and the in-tree RANK-02 overlay
 * (GemQualityOverlay) explicitly requires exactReleaseVerified=false —
 * feeding it in as validated five-gate evidence would violate Gate 03.
 * The baseline GEM destination keeps its working discovery surfaces
 * (GemFinder / catalogue) until the adapter lands.
 */
@Composable
fun GemDiscoveryScreen(
    model: GemDiscoveryScreenModel,
    onDismissFirstUseNote: () -> Unit,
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
                    "Discover",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                model.firstUseNote?.let { note ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(note, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onDismissFirstUseNote) { Text("Got it") }
                    }
                }
                if (model.isEmpty) {
                    Text(model.emptyText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                } else {
                    model.sections.forEach { section ->
                        Text(section.heading, style = MaterialTheme.typography.bodyMedium)
                        Text(section.basisLabel, style = MaterialTheme.typography.bodySmall)
                        section.rows.forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(row.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        listOfNotNull(row.systemLabel, row.classificationLabel)
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(row.scoreLabel, style = MaterialTheme.typography.bodyMedium)
                                    row.badgeLabel?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
