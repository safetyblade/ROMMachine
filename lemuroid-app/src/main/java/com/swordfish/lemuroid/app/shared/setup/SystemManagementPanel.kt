package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One shared presentation for standalone management and staged setup visibility. */
@Composable
fun SystemManagementPanel(
    allSystems: List<String>,
    state: SystemExclusionState,
    onExclude: (String) -> Unit,
    onRestore: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onDiscoveryChange: ((String, Boolean) -> Unit)? = null,
    onRestoreDiscovery: (() -> Unit)? = null,
    report: DeviceFitReport? = null,
    busy: Boolean = false,
) {
    val names = remember { DeviceFitSystemCatalogue.all().associate { it.id.dbname to it.libretroFullName } }
    var query by rememberSaveable { mutableStateOf("") }
    var hiddenOnly by rememberSaveable { mutableStateOf(false) }
    val known = allSystems.distinct()
    val visibleCount = known.count { it !in state.excluded }
    val discoveryCount = known.count { it !in state.automaticImportExcluded }
    val filtered =
        known.filter {
            (!hiddenOnly || it in state.excluded) &&
                (names[it].orEmpty().contains(query, ignoreCase = true) || it.contains(query, ignoreCase = true))
        }.sortedBy { names[it] ?: it }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("$visibleCount of ${known.size} systems visible", style = MaterialTheme.typography.titleLarge)
                if (onDiscoveryChange != null) {
                    Text("$discoveryCount of ${known.size} systems open to automatic discovery")
                }
                Text(
                    "Your games, saves and cartridge identities are retained.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (state.excluded.isNotEmpty()) {
                    TextButton(onClick = onRestoreAll, enabled = !busy) { Text("Restore all systems") }
                }
                if (onRestoreDiscovery != null && state.automaticImportExcluded.isNotEmpty()) {
                    TextButton(onClick = onRestoreDiscovery, enabled = !busy) { Text("Enable all discovery") }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Find a console") },
            singleLine = true,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !hiddenOnly, onClick = { hiddenOnly = false }, label = { Text("All consoles") })
            FilterChip(selected = hiddenOnly, onClick = { hiddenOnly = true }, label = { Text("Hidden") })
        }
        if (filtered.isEmpty()) Text("No matching consoles")
        filtered.forEach { id ->
            val name = names[id] ?: id
            val shown = id !in state.excluded
            val discover = id !in state.automaticImportExcluded
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    report?.let { assessment ->
                        assessment.fitFor(id)?.let { fit ->
                            DeviceFitScoring.console(assessment, fit, System.currentTimeMillis())?.let { score ->
                                Text(
                                    "DeckFit ${score.value}/100 · " +
                                        if (score.reference != null) "Reference estimate" else "Provisional estimate",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    SystemPreferenceSwitch(
                        label = "Show on Shelf and GEM",
                        description = "$name visibility",
                        checked = shown,
                        enabled = !busy,
                        onChange = { if (it) onRestore(id) else onExclude(id) },
                    )
                    if (onDiscoveryChange != null) {
                        SystemPreferenceSwitch(
                            label = "Discover new games",
                            description = "$name automatic discovery",
                            checked = discover,
                            enabled = !busy,
                            onChange = { onDiscoveryChange(id, it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemPreferenceSwitch(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = description },
        )
    }
}
