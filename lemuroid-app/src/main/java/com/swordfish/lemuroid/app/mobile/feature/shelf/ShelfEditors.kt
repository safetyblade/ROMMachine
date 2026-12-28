package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.app.shared.input.AlertDialog

@Composable
fun ShelfToolbar(
    arrange: Boolean,
    available: Boolean,
    canUndo: Boolean,
    onArrange: () -> Unit,
    onSection: () -> Unit,
    onAppearance: () -> Unit,
    onUndo: () -> Unit,
) {
    Column {
        Row {
            TextButton(
                onClick = onArrange,
                enabled = available,
            ) { Text(if (arrange) "Done arranging" else "Arrange shelf") }
        }
        Row {
            TextButton(onClick = onAppearance, enabled = available) {
                Column {
                    Text("CARTDECK Appearance")
                    Text(
                        "Console and cartridge shelf",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        if (arrange) {
            Row {
                TextButton(onClick = onSection) { Text("Add section") }
                TextButton(onClick = onUndo, enabled = canUndo) { Text("Undo") }
            }
        }
    }
}

@Composable
fun SectionEditor(
    appearanceFirst: Boolean = false,
    savedStyles: List<ShelfBanner> = emptyList(),
    section: ShelfSection?,
    onDismiss: () -> Unit,
    onEdit: ((ShelfLayout) -> ShelfLayout) -> Unit,
) {
    var title by remember(section?.id) { mutableStateOf(section?.title ?: "") }
    var looks by remember(section?.id) { mutableStateOf(appearanceFirst) }
    var banner by remember(section?.id) { mutableStateOf(section?.banner) }
    var presentation by remember(section?.id) { mutableStateOf(section?.presentation) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (section == null) "Add section" else "Edit section") },
        text = {
            Column {
                Row {
                    TextButton(onClick = { looks = false }, enabled = looks) { Text("Organise") }
                    TextButton(onClick = { looks = true }, enabled = !looks) { Text("Appearance") }
                }
                androidx.compose.runtime.key(looks) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (looks) {
                            BannerOptions(title, banner, savedStyles) { banner = it }
                        } else {
                            OutlinedTextField(value = title, onValueChange = {
                                title = it.take(80)
                            }, label = { Text("Section name") }, singleLine = true)

                            Text("Cartridge presentation")
                            Row {
                                listOf(
                                    null to "Mixed",
                                    CartridgeFacing.FRONT to "Face",
                                    CartridgeFacing.SPINE to "Spine",
                                ).forEach {
                                        (mode, label) ->
                                    FilterChip(presentation == mode, { presentation = mode }, { Text(label) })
                                }
                            }
                            Text("Mixed uses your individual flips. Flipping one cartridge restores Mixed.")

                            if (section != null) {
                                TextButton(onClick = {
                                    onEdit { it.moveSection(section.id, -1) }
                                    onDismiss()
                                }) { Text("Move section left") }
                                TextButton(onClick = {
                                    onEdit { it.moveSection(section.id, 1) }
                                    onDismiss()
                                }) { Text("Move section right") }
                                TextButton(onClick = {
                                    onEdit { it.insertSpace(section.id) }
                                    onDismiss()
                                }) { Text("Insert empty space") }
                                TextButton(onClick = {
                                    onEdit { it.insertSpace(section.id, row = true) }
                                    onDismiss()
                                }) { Text("Insert empty row") }
                                if (section.id != ShelfLayout.UNSORTED) {
                                    TextButton(onClick = {
                                        onEdit { it.deleteSection(section.id) }
                                        onDismiss()
                                    }) { Text("Delete section and rehome cartridges") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onEdit { layout ->
                    val updated =
                        if (section == null) {
                            layout.createSection(
                                title,
                            )
                        } else {
                            layout.renameSection(section.id, title)
                        }
                    val id = section?.id ?: updated.sections.last().id
                    updated.copy(
                        sections =
                            updated.sections.map {
                                if (it.id == id) it.copy(banner = banner, presentation = presentation) else it
                            },
                    )
                }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * All actions edit presentation only and use the existing atomic store and
 * Undo. A-Z and console sort never move games between sections.
 */
@Composable
fun ShelfEditToolsDialog(
    onDismiss: () -> Unit,
    onAddSection: () -> Unit,
    onRemoveAllSpaces: () -> Unit,
    onArrangeTitle: () -> Unit,
    onArrangeConsole: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit shelf") },
        text = {
            Column {
                TextButton(onClick = {
                    onAddSection()
                    onDismiss()
                }) { Text("Add section") }
                TextButton(onClick = {
                    onRemoveAllSpaces()
                    onDismiss()
                }) {
                    Column {
                        Text("Remove all empty spaces")
                        Text(
                            "Close gaps and empty rows, keeping game order",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                TextButton(onClick = {
                    onArrangeTitle()
                    onDismiss()
                }) {
                    Column {
                        Text("Auto-arrange A–Z")
                        Text(
                            "Sort each section by title and close gaps",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                TextButton(onClick = {
                    onArrangeConsole()
                    onDismiss()
                }) {
                    Column {
                        Text("Auto-arrange by console")
                        Text(
                            "Group by console and title within each section",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
