package com.swordfish.lemuroid.app.shared.input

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B2-04 panel shell for mapping profiles, following the B2-01 UnifiedSetupPanel
 * pattern: this shell renders the profile list and the editor session state, while
 * the per-control capture body is supplied by the owning host through [editorContent]
 * (the CTRL-UX-01 controls sections own that surface). Settings-navigation wiring is
 * deliberately not part of this shell — it belongs to the CTRL-UX-01 integration.
 * Applying calls [onApply] and persists only through the editor flow; discarding
 * persists nothing.
 */
@Composable
fun MappingProfilePanel(
    state: MappingProfileLibraryState,
    editingProfileId: String?,
    dirty: Boolean,
    error: String?,
    onSelectProfile: (String) -> Unit,
    onBeginEdit: (String) -> Unit,
    onApply: () -> Unit,
    onDiscard: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    editorContent: @Composable (MappingProfile) -> Unit,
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
                    "Controller mapping profiles",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                val editing = editingProfileId?.let { state.profile(it) }
                if (editing == null) {
                    state.profiles.forEach { profile ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                if (profile.id == state.activeProfileId) {
                                    "${profile.name} · active"
                                } else {
                                    profile.name
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row {
                                TextButton(onClick = { onSelectProfile(profile.id) }) { Text("Use") }
                                TextButton(onClick = { onBeginEdit(profile.id) }) { Text("Edit") }
                            }
                        }
                    }
                } else {
                    Text(
                        "Editing ${editing.name}${if (dirty) " · unsaved changes" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    editorContent(editing)
                    Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("Apply mapping") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onReset) { Text("Reset to defaults") }
                        TextButton(onClick = onDiscard) { Text("Discard changes") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}
