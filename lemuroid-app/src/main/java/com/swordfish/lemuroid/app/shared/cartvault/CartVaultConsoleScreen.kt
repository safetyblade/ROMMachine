package com.swordfish.lemuroid.app.shared.cartvault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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

/**
 * B3-05d: thin Compose renderer for the CARTVAULT Console Manager screen, in
 * the B2 panel pattern. Console rows carry create / rename / archive actions;
 * refusal reasons from the manager are shown verbatim in the error colour.
 * Volume bars use the fraction computed in the pure core, and content rows
 * show Recognised only when the manager's evidence standard says so.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
 * .CARTVAULT_CONSOLES ("cartvault/consoles", parent CARTVAULT) renders this
 * screen via Wave3Hosts.CartVaultConsolesDestination over the persisted
 * CartVaultStateStore; the CARTVAULT home page carries the "Console
 * Manager" entry. The baseline CARTVAULT destination is unchanged.
 */
@Composable
fun CartVaultConsoleScreen(
    model: CartVaultScreenModel,
    onCreateConsole: (String) -> Unit,
    onRenameConsole: (String, String) -> Unit,
    onArchiveConsole: (String) -> Unit,
    onDismissFirstUseNote: () -> Unit,
    onSupport: () -> Unit,
) {
    var nameText by remember { mutableStateOf("") }
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "CARTVAULT consoles",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                model.recoveryBanner?.let { banner ->
                    Text(banner, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onSupport) { Text("Get support") }
                }
                model.firstUseNote?.let { note ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(note, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onDismissFirstUseNote) { Text("Got it") }
                    }
                }
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Console name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { onCreateConsole(nameText) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Create console")
                }
                model.consoles.forEach { console ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                buildString {
                                    append(console.displayName)
                                    if (console.archived) append(" · archived")
                                    console.activeSessionId?.let { append(" · session $it") }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row {
                                TextButton(onClick = { onRenameConsole(console.consoleId, nameText) }) {
                                    Text("Rename")
                                }
                                TextButton(onClick = { onArchiveConsole(console.consoleId) }) { Text("Archive") }
                            }
                        }
                        console.volumes.forEach { volume ->
                            Text(volume.label, style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(
                                progress = { volume.fraction.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        console.contents.forEach { content ->
                            Text(
                                "${content.title} · ${content.kindLabel} · ${content.sizeLabel} · " +
                                    content.recognitionLabel,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            content.entitlementLabel?.let { entitlement ->
                                Text("Entitlement: $entitlement", style = MaterialTheme.typography.bodySmall)
                            }
                            content.evidenceRungLabel?.let { rung ->
                                Text(rung, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                model.lastResultText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
