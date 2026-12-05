package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * System management surface: every known system is listed with its state, excluded
 * systems stay visible here with a Restore action, and Restore all is always
 * reachable. Excluding a system hides it from the library only — the copy states
 * plainly that games, saves and identities are untouched.
 */
@Composable
fun SystemManagementPanel(
    allSystems: List<String>,
    state: SystemExclusionState,
    onExclude: (String) -> Unit,
    onRestore: (String) -> Unit,
    onRestoreAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Hidden systems stay on this device. Games, saves and identities are never removed.",
            style = MaterialTheme.typography.bodySmall,
        )
        allSystems.sorted().forEach { systemId ->
            val excluded = systemId in state.excluded
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = excluded,
                    onClick = { if (excluded) onRestore(systemId) else onExclude(systemId) },
                    label = { Text(if (excluded) "$systemId · Hidden — tap to restore" else systemId) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (state.excluded.isNotEmpty()) {
            TextButton(onClick = onRestoreAll) { Text("Restore all systems") }
        }
    }
}
