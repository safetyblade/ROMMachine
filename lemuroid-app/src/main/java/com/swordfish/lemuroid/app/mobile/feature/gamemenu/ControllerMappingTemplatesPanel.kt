package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.input.MappingLibraryOutcome
import com.swordfish.lemuroid.app.shared.input.MappingProfileLibrary
import com.swordfish.lemuroid.app.shared.input.MappingProfileStore
import com.swordfish.lemuroid.app.shared.input.MappingProfileTemplates
import com.swordfish.lemuroid.app.shared.input.MappingScope
import java.util.UUID

/** Named templates feed the live mapping draft; only the existing Save mappings action commits gameplay bindings. */
@Composable
internal fun ControllerMappingTemplatesPanel(
    scope: MappingScope,
    saved: Map<Int, Int>,
    current: Map<Int, Int>,
    available: Set<Int>,
    targets: Set<Int>,
    enabled: Boolean,
    onPreview: (Map<Int, Int>) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { MappingProfileStore.open(context) }
    var state by remember(store) { mutableStateOf(store.load()) }
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun change(operation: (MappingProfileLibrary) -> MappingLibraryOutcome) {
        val library = MappingProfileLibrary(state) { UUID.randomUUID().toString() }
        when (val outcome = operation(library)) {
            is MappingLibraryOutcome.Rejected -> message = outcome.reason
            is MappingLibraryOutcome.Updated -> {
                if (store.save(outcome.state)) {
                    state = outcome.state
                    message = "Template library saved."
                } else {
                    message = "Template library could not be saved."
                }
            }
        }
    }

    GameMenuLink(if (open) "Hide saved mapping templates" else "Saved mapping templates") { open = !open }
    if (open) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reuse mappings", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Templates preview button assignments for this controller and scope. Save mappings applies them.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Template name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val snapshot = MappingProfileTemplates.snapshot(saved, available, targets)
                val unique = snapshot.map { it.consoleControl }.distinct().size == snapshot.size
                TextButton(
                    enabled = enabled && name.isNotBlank() && snapshot.isNotEmpty() && unique,
                    onClick = { change { it.create(name, scope, snapshot) } },
                ) { Text("Save current mapping as template") }
                state.profiles.forEach { profile ->
                    val proposal = MappingProfileTemplates.preview(profile, scope, current, available, targets)
                    Text(profile.name, style = MaterialTheme.typography.titleSmall)
                    if (proposal == null) {
                        Text(
                            "No compatible mapping for this scope and controller.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(
                        enabled = enabled && proposal != null,
                        onClick = {
                            proposal?.let(onPreview)
                            message = "Review the mapping changes above, then Save mappings."
                        },
                    ) { Text("Preview template") }
                    TextButton(enabled = name.isNotBlank(), onClick = { change { it.rename(profile.id, name) } }) {
                        Text("Rename")
                    }
                    TextButton(onClick = { change { it.duplicate(profile.id) } }) { Text("Duplicate") }
                    TextButton(
                        enabled = profile.id != state.activeProfileId,
                        onClick = { change { it.delete(profile.id) } },
                    ) { Text("Delete template") }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
