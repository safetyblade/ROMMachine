package com.swordfish.lemuroid.app.shared.game.pc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05h: thin Compose renderer for the PC cartridge journey screen, in the
 * B2 panel pattern. The resume banner comes from the B2-13 resume check:
 * RESUME names the step to resume from, RECOVERY lists every missing path
 * verbatim (and offers no advance), NOT_STARTED offers Begin. The step list
 * shows completed / current / next from the recorded progress.
 *
 * This screen records journey progress only — execution is ENG-04, and no
 * copy here claims the game itself runs.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
 * .PC_JOURNEY ("cartmod/journey/{cartridgeId}", parent CARTVAULT) renders
 * this screen via Wave3Hosts.PcJourneyDestination; the cartridge context
 * menu's "PC cartridge journey" entry opens it for managed PC cartridges.
 * The host's bundle listing walks the cartridge's PcCartridgeStore
 * directory (PcJourneyProgressStore supplies the progress repository).
 */
@Composable
fun PcJourneyScreen(
    model: PcJourneyScreenModel,
    onAdvance: () -> Unit,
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
                    "PC cartridge journey",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    model.banner.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (model.banner.kind == PcResumeKind.RECOVERY) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
                model.banner.missingPaths.forEach { path ->
                    Text("Missing: $path", color = MaterialTheme.colorScheme.error)
                }
                model.steps.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(row.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            when (row.status) {
                                PcStepStatus.COMPLETED -> "Done"
                                PcStepStatus.CURRENT -> "Current step"
                                PcStepStatus.UPCOMING -> "To do"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                model.banner.actionLabel?.let { label ->
                    Button(onClick = onAdvance, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
                if (model.isComplete) {
                    Text("Journey complete", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
