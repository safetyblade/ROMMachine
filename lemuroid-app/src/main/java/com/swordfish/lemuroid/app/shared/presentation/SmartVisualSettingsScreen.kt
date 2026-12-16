package com.swordfish.lemuroid.app.shared.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * B3-05b: thin Compose renderer for the SmartVisual presentation settings
 * screen, in the B2 panel pattern. It draws [SmartVisualScreenModel] from
 * [SmartVisualSettingsCore] and reports edits as whole-layer choice updates;
 * it never applies a choice to a host — Save only stores the choices.
 *
 * A recovered (corrupt) load shows the recovery card instead of the editors:
 * truthful copy plus the Reset to defaults action.
 *
 * // NAV HOOK — WIRED on integration/wave3-consolidated (Phase B): MainRoute
 * .SETTINGS_SMARTVISUAL ("settings/smartvisual", parent SETTINGS) renders
 * this screen via Wave3Hosts.SmartVisualDestination; Settings → Display &
 * gameplay carries the "SmartVisual" entry. The host offers scope-kind
 * switching only — per-system/per-game scope ids are a follow-up binding.
 */
@Composable
fun SmartVisualSettingsScreen(
    model: SmartVisualScreenModel,
    error: String?,
    onScopeSelected: (PresentationScopeKind) -> Unit,
    onChoicesChanged: (PresentationProfileChoices) -> Unit,
    onSave: () -> Unit,
    onResetToDefaults: () -> Unit,
    onSupport: () -> Unit,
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
                    "SmartVisual settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (model.recovered) {
                    Text(model.recoveryText.orEmpty(), color = MaterialTheme.colorScheme.error)
                    Button(onClick = onResetToDefaults, modifier = Modifier.fillMaxWidth()) {
                        Text("Reset to defaults")
                    }
                    TextButton(onClick = onSupport) { Text("Get support") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PresentationScopeKind.entries.forEach { kind ->
                            FilterChip(
                                selected = model.scope.kind == kind,
                                onClick = { onScopeSelected(kind) },
                                label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                    Text(model.scope.label, style = MaterialTheme.typography.bodySmall)
                    val choices = model.choicesHere
                    EnumFieldRow(
                        label = "Image quality",
                        current = choices.imageQuality?.name,
                        options = ProfileImageQuality.entries.map { it.name },
                        onPick = { picked ->
                            onChoicesChanged(
                                choices.copy(imageQuality = picked?.let { ProfileImageQuality.valueOf(it) }),
                            )
                        },
                    )
                    EnumFieldRow(
                        label = "Landscape border",
                        current = choices.landscapeBorder?.name,
                        options = ProfileBorder.entries.map { it.name },
                        onPick = { picked ->
                            onChoicesChanged(choices.copy(landscapeBorder = picked?.let { ProfileBorder.valueOf(it) }))
                        },
                    )
                    EnumFieldRow(
                        label = "Portrait border",
                        current = choices.portraitBorder?.name,
                        options = ProfileBorder.entries.map { it.name },
                        onPick = { picked ->
                            onChoicesChanged(choices.copy(portraitBorder = picked?.let { ProfileBorder.valueOf(it) }))
                        },
                    )
                    model.rows.forEach { row ->
                        Text(
                            "${row.label}: ${row.storedValueLabel} (${row.sourceLabel})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text("Save choices") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onResetToDefaults) { Text("Reset to defaults") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun EnumFieldRow(
    label: String,
    current: String?,
    options: List<String>,
    onPick: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = current == null,
                onClick = { onPick(null) },
                label = { Text("Not set") },
            )
            options.forEach { option ->
                FilterChip(
                    selected = current == option,
                    onClick = { onPick(option) },
                    label = { Text(option.lowercase().replace('_', ' ')) },
                )
            }
        }
    }
}
