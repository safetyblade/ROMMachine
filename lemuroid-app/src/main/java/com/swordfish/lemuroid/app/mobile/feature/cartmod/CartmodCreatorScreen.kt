package com.swordfish.lemuroid.app.mobile.feature.cartmod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerMapEditor
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerProjectContract
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerStudio
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerStudioProject
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerStudioStore
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerTileEditor
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.app.mobile.feature.product.DiscIdentityLookup
import com.swordfish.lemuroid.app.shared.screen.StatusKind
import com.swordfish.lemuroid.app.shared.screen.StatusLine
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Stage 3D.01 / 3D.03 / 3D.04 production host:
 * Connects the canonical [MakerStudio], [MakerStudioStore], [MakerTileEditor],
 * [MakerMapEditor], and [MakerDeterministicPacker] to a reachable, persistent
 * Android UI alongside CARTMOD source cartridge inspection.
 *
 * Truthful boundary: deterministic host packaging receipts are produced offline;
 * native GB/GBC ROM compiler integration (ENG-05) remains tracked separately and
 * GBA builds are not claimed.
 */
@Composable
internal fun CartmodCreatorScreen(
    games: List<Game>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val identity = remember(context) { GemDiscIdentity(context) }
    val supported =
        remember(games, identity) {
            val routes = identity.routedSystems()
            games.filter { it.systemId in routes }
        }
    val store = remember(context) { MakerStudioStore.open(context) }
    var studio by remember { mutableStateOf<MakerStudio?>(null) }
    var projects by remember { mutableStateOf<List<MakerStudioProject>>(emptyList()) }
    var activeProjectUuid by remember { mutableStateOf<String?>(null) }
    var newTitle by remember { mutableStateOf("") }
    var studioStatus by remember { mutableStateOf<String?>(null) }
    var studioError by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Game?>(null) }

    val tileEditor = remember(activeProjectUuid) { MakerTileEditor() }
    var tileRevision by remember(activeProjectUuid) { mutableIntStateOf(0) }
    var selectedPalette by remember { mutableIntStateOf(2) }
    val mapEditor = remember(activeProjectUuid) { MakerMapEditor(width = 8, height = 6) }
    var mapRevision by remember(activeProjectUuid) { mutableIntStateOf(0) }

    LaunchedEffect(store) {
        val loaded =
            withContext(Dispatchers.IO) {
                runCatching { store.load() }
            }
        loaded.onSuccess { list ->
            val instance = MakerStudio(list)
            studio = instance
            projects = instance.projects()
        }.onFailure { err ->
            studio = MakerStudio()
            studioError = err.message ?: "Saved Maker Studio projects could not be decoded; original file preserved."
        }
    }

    fun persistStudio(
        current: MakerStudio,
        successMessage: String,
    ) {
        val next = current.projects()
        projects = next
        studioError = null
        scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { store.save(next) } }
            res.onSuccess { studioStatus = successMessage }
                .onFailure { studioError = it.message ?: "Could not save Maker Studio projects." }
        }
    }

    val activeProject = projects.firstOrNull { it.project.uuid == activeProjectUuid }
    val gbPaletteColors =
        listOf(
            Color(0xFFE0F8D0),
            Color(0xFF88C070),
            Color(0xFF346856),
            Color(0xFF081820),
        )

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Create and modify games", style = MaterialTheme.typography.titleLarge)
            studioStatus?.let { StatusLine(it, StatusKind.SUCCESS) }
            studioError?.let { StatusLine(it, StatusKind.ERROR) }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CARTMOD Maker Project Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Target: GB / GBC (canonical MK-N01 contract & deterministic packer). " +
                            "Native ROM binary compilation (ENG-05) and GBA targets remain gated separately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it.take(64) },
                        label = { Text("Project title (e.g. Vowmarked or Clockwork Quarry)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = studio != null && newTitle.isNotBlank(),
                        onClick = {
                            val current = studio ?: return@Button
                            val outcome =
                                current.create(
                                    title = newTitle.trim(),
                                    gridWidth = 8,
                                    gridHeight = 6,
                                    targetSystem = "gbc",
                                    newUuid = UUID.randomUUID().toString(),
                                    nowMillis = System.currentTimeMillis(),
                                )
                            if (outcome.succeeded && outcome.project != null) {
                                newTitle = ""
                                activeProjectUuid = outcome.project.project.uuid
                                persistStudio(current, "Created Maker project '${outcome.project.project.title}'.")
                            } else {
                                studioError = outcome.errors.joinToString("; ")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Create GB/GBC project")
                    }

                    if (projects.isEmpty()) {
                        Text(
                            "No Maker projects yet. Create a project to open the touch-first tile and map editors.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        projects.forEach { item ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                tonalElevation = 2.dp,
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        buildString {
                                            append(item.project.title)
                                            append(" · ")
                                            append(item.targetSystem.uppercase())
                                            append(" · ${item.project.grid.width}×${item.project.grid.height}")
                                            if (item.archived) append(" · archived")
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        "UUID: ${item.project.uuid.take(8)}… · " +
                                            "Packages: ${item.packageHistory.size}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = { activeProjectUuid = item.project.uuid }) {
                                            Text(if (activeProjectUuid == item.project.uuid) "Editing" else "Edit")
                                        }
                                        TextButton(
                                            onClick = {
                                                val current = studio ?: return@TextButton
                                                val outcome =
                                                    current.duplicate(
                                                        item.project.uuid,
                                                        UUID.randomUUID().toString(),
                                                        System.currentTimeMillis(),
                                                    )
                                                if (outcome.succeeded) {
                                                    persistStudio(current, "Duplicated '${item.project.title}'.")
                                                } else {
                                                    studioError = outcome.errors.joinToString("; ")
                                                }
                                            },
                                        ) { Text("Duplicate") }
                                        TextButton(
                                            onClick = {
                                                val current = studio ?: return@TextButton
                                                val outcome =
                                                    current.packageProject(
                                                        item.project.uuid,
                                                        "maker-${item.project.uuid.take(8)}",
                                                        System.currentTimeMillis(),
                                                    )
                                                if (outcome.succeeded && outcome.receipt != null) {
                                                    persistStudio(
                                                        current,
                                                        "Packaged deterministically: SHA-256 " +
                                                            "${outcome.receipt.packageHash.take(12)}… " +
                                                            "(${outcome.receipt.totalBytes} B)",
                                                    )
                                                } else {
                                                    studioError = outcome.errors.joinToString("; ")
                                                }
                                            },
                                        ) { Text("Package") }
                                        TextButton(
                                            onClick = {
                                                val current = studio ?: return@TextButton
                                                if (!item.deletePending) {
                                                    current.requestDelete(item.project.uuid)
                                                    projects = current.projects()
                                                } else {
                                                    val res = current.delete(item.project.uuid)
                                                    if (res.succeeded) {
                                                        if (activeProjectUuid == item.project.uuid) {
                                                            activeProjectUuid = null
                                                        }
                                                        persistStudio(current, "Deleted '${item.project.title}'.")
                                                    } else {
                                                        studioError = res.errors.joinToString("; ")
                                                    }
                                                }
                                            },
                                        ) { Text(if (item.deletePending) "Confirm delete" else "Delete") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeProject != null) {
                val validationErrors = MakerProjectContract.validate(activeProject.project)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Creative Tools · ${activeProject.project.title}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (validationErrors.isEmpty()) {
                                "Contract status: Valid (MK-N01 v${activeProject.project.schemaVersion})"
                            } else {
                                "Contract errors: ${validationErrors.joinToString("; ")}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )

                        // Touch-first 8x8 GB/GBC Tile Editor
                        Text("8×8 GB/GBC Tile Editor (tap pixel to paint)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            gbPaletteColors.forEachIndexed { idx, color ->
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .background(color, RoundedCornerShape(4.dp))
                                        .border(
                                            if (selectedPalette == idx) 2.dp else 1.dp,
                                            if (selectedPalette == idx) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                            RoundedCornerShape(4.dp),
                                        )
                                        .clickable { selectedPalette = idx },
                                )
                            }
                            TextButton(
                                enabled = tileRevision >= 0 && tileEditor.canUndo,
                                onClick = {
                                    tileEditor.undo()
                                    tileRevision++
                                },
                            ) { Text("Undo") }
                            TextButton(
                                enabled = tileRevision >= 0 && tileEditor.canRedo,
                                onClick = {
                                    tileEditor.redo()
                                    tileRevision++
                                },
                            ) { Text("Redo") }
                        }
                        val currentTile = remember(tileRevision, activeProjectUuid) { tileEditor.tile }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (y in 0 until 8) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    for (x in 0 until 8) {
                                        val px = currentTile.pixel(x, y)
                                        Box(
                                            Modifier
                                                .size(24.dp)
                                                .background(gbPaletteColors[px])
                                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                                .clickable {
                                                    tileEditor.setPixel(x, y, selectedPalette)
                                                    tileRevision++
                                                },
                                        )
                                    }
                                }
                            }
                        }

                        // Touch-first Map Grid Editor
                        Text("Map Grid Editor (8×6 bounded map)", style = MaterialTheme.typography.titleSmall)
                        val currentMap = remember(mapRevision, activeProjectUuid) { mapEditor.grid }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                enabled = mapRevision >= 0 && mapEditor.canUndo,
                                onClick = {
                                    mapEditor.undo()
                                    mapRevision++
                                },
                            ) { Text("Undo map") }
                            TextButton(
                                enabled = mapRevision >= 0 && mapEditor.canRedo,
                                onClick = {
                                    mapEditor.redo()
                                    mapRevision++
                                },
                            ) { Text("Redo map") }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (y in 0 until currentMap.height) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    for (x in 0 until currentMap.width) {
                                        val cell = currentMap.cell(x, y)
                                        Box(
                                            Modifier
                                                .size(26.dp)
                                                .background(
                                                    if (cell >= 0) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    },
                                                    RoundedCornerShape(3.dp),
                                                )
                                                .clickable {
                                                    if (cell >= 0) {
                                                        mapEditor.clearCell(x, y)
                                                    } else {
                                                        mapEditor.place(x, y, tileIndex = 0, tileCount = 4)
                                                    }
                                                    mapRevision++
                                                },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Game modification (CARTMOD)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Inspect lawful source cartridges and verified disc identity before applying reversible mods.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (identity.isInstalled() && supported.isNotEmpty()) {
                        TextButton(onClick = { choosing = true }) { Text("Choose a source cartridge") }
                        selected?.let {
                            Text(it.displayName())
                            DiscIdentityLookup(it, allowAlternateMedia = false)
                        }
                    }
                }
            }
        }
    }

    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Source cartridge") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(supported) { game ->
                        TextButton(onClick = {
                            selected = game
                            choosing = false
                        }) { Text(game.displayName()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}
