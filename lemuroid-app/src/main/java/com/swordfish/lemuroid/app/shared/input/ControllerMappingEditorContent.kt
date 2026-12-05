package com.swordfish.lemuroid.app.shared.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05a: thin Compose renderers for the controller-mapping editor screen.
 *
 * [ControllerMappingEditorContent] is the per-control capture body the B2-04
 * [MappingProfilePanel] shell receives through its `editorContent` slot:
 * assignment rows, the live capture prompt, the conflict list (named, never
 * silently resolved) and the quick-swap affordance. All state and text come
 * from [ControllerMappingScreenCore]; this file only draws them.
 *
 * [ControllerMappingProfileManager] is the create / rename / duplicate /
 * delete surface over the profile library, driven by the same core.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B):
 * ControllerSettingsActivity (the Controls host, opened from the cartridge
 * context menu and Settings → Controllers) mounts MappingProfilePanel with
 * this content plus ControllerMappingProfileManager below UniversalControls;
 * the cartdeck.mapping_only mode is untouched. Capture routing: the
 * activity's dispatchKeyEvent feeds the flow while a capture target is
 * active. Named limits: scope defaults are empty (no in-tree producer maps
 * a controller config into InputAssignment rows) and no runtime consumer
 * reads MappingProfileLibrary yet — both are CTRL-UX-01 follow-ups.
 */
@Composable
fun ControllerMappingEditorContent(
    model: ControllerMappingEditorModel,
    onCapture: (String) -> Unit,
    onCancelCapture: () -> Unit,
    onTapSwap: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        model.capturePrompt?.let { prompt ->
            Text(prompt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onCancelCapture) { Text("Cancel capture") }
        }
        model.swapHint?.let { hint -> Text(hint, style = MaterialTheme.typography.bodySmall) }
        model.rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(row.consoleControl, style = MaterialTheme.typography.bodyMedium)
                    Text(row.physicalInput, style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextButton(onClick = { onCapture(row.consoleControl) }) {
                        Text(if (row.isCaptureTarget) "Listening…" else "Capture")
                    }
                    TextButton(onClick = { onTapSwap(row.consoleControl) }) {
                        Text(if (row.isSwapSelected) "Swap target" else "Swap")
                    }
                }
            }
        }
        model.conflictTexts.forEach { conflict ->
            Text(conflict, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (model.conflictTexts.isNotEmpty()) {
            Text(
                "Resolve the conflicts above before applying.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun ControllerMappingProfileManager(
    model: ControllerMappingEditorModel,
    onCreateProfile: (String) -> Unit,
    onRenameProfile: (String, String) -> Unit,
    onDuplicateProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
) {
    var nameText by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = nameText,
            onValueChange = { nameText = it },
            label = { Text("Profile name") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { onCreateProfile(nameText) }, modifier = Modifier.fillMaxWidth()) {
            Text("Create profile")
        }
        model.libraryRows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (row.isActive) "${row.name} · active" else row.name,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row {
                    TextButton(onClick = { onRenameProfile(row.profileId, nameText) }) { Text("Rename") }
                    TextButton(onClick = { onDuplicateProfile(row.profileId) }) { Text("Duplicate") }
                    TextButton(onClick = { onDeleteProfile(row.profileId) }) { Text("Delete") }
                }
            }
        }
        model.libraryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
