package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.RiivolutionXml
import com.swordfish.lemuroid.lib.game.rii.WiiDisc
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
internal fun WiiManagement(
    games: List<Game>,
    database: RetrogradeDatabase?,
    enabled: Boolean,
    authorise: suspend () -> Boolean,
    play: (Game) -> Unit,
) {
    Text("Wii — Riivolution", style = MaterialTheme.typography.titleLarge)
    if (database == null || !enabled) {
        Text("Wii management is unavailable. Wait for the library to finish updating.")
        return
    }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<String?>(null) }
    val originals = games.filter { it.systemId == "wii" && !Riivolution.installed(it) }
    val installed = games.filter(Riivolution::installed)
    val context = LocalContext.current
    Text("Installed modifications", style = MaterialTheme.typography.titleMedium)
    if (installed.isEmpty()) Text("No modified cartridges installed yet.")
    installed.forEach { mod ->
        key(mod.cartridgeId) {
            TextButton(onClick = { selected = if (selected == mod.cartridgeId) null else mod.cartridgeId }) {
                Text(mod.displayName())
            }
            if (selected == mod.cartridgeId) {
                var baseId by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf("Checking installation…") }
                var confirm by remember { mutableStateOf(false) }
                var removing by remember { mutableStateOf(false) }
                LaunchedEffect(mod) {
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching { Riivolution.baseId(Riivolution.directory(context.noBackupFilesDir, mod)) }
                        }
                    baseId = result.getOrNull()
                    status = if (baseId == null) "Installation missing or damaged. Reimport the ZIP." else ""
                }
                val original = originals.find { it.cartridgeId == baseId }
                if (original != null) {
                    Text("Original · ${original.displayName()}")
                    TextButton(enabled = !removing, onClick = { play(mod) }) { Text("Play modified cartridge") }
                    RiivolutionImport(original, database, authorise, mod)
                } else if (baseId != null) {
                    Text("Restore the original Wii cartridge to play or change patches.")
                }
                if (status.isNotEmpty()) Text(status)
                if (confirm) {
                    Text(
                        "Remove ${mod.displayName()} and patches? Originals and saves stay.",
                    )
                    TextButton(enabled = !removing, onClick = { confirm = false }) { Text("Keep cartridge") }
                }
                TextButton(enabled = !removing, onClick = {
                    if (!confirm) {
                        confirm = true
                    } else {
                        removing = true
                        scope.launch {
                            if (authorise()) {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        check(
                                            GameProcessLock.withIdleAccess(context) {
                                                val directory = Riivolution.directory(context.noBackupFilesDir, mod)
                                                check(
                                                    directory.canonicalFile ==
                                                        File(
                                                            context.noBackupFilesDir.canonicalFile,
                                                            "riivolution/${mod.cartridgeId}",
                                                        ),
                                                )
                                                val dao = database.gameDao()
                                                check(dao.selectById(mod.id)?.fileUri == mod.fileUri)
                                                dao.delete(listOf(mod))
                                                directory.deleteRecursively()
                                            },
                                        ) { "Close gameplay before removing a modification." }
                                    }
                                }.onSuccess { selected = null }.onFailure { status = it.message ?: "Removal failed." }
                            }
                            removing = false
                        }
                    }
                }) { Text(if (confirm) "Confirm removal" else "Remove modification") }
            }
        }
    }
    Text("Install from an original", style = MaterialTheme.typography.titleMedium)
    Text("Choose a Wii disc. Only patches matching its region and revision will be offered.")
    if (originals.isEmpty()) Text("Add an original Wii disc to your shelf first.")
    originals.forEach { original ->
        key(original.cartridgeId) {
            TextButton(onClick = { selected = if (selected == original.cartridgeId) null else original.cartridgeId }) {
                Text(original.displayName())
            }
            if (selected == original.cartridgeId) RiivolutionImport(original, database, authorise)
        }
    }
}

@Composable
private fun RiivolutionImport(
    base: Game,
    database: RetrogradeDatabase,
    authorise: suspend () -> Boolean,
    installed: Game? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var configs by remember { mutableStateOf(emptyList<RiivolutionXml>()) }
    var selections by remember { mutableStateOf(emptyList<List<Int>>()) }
    var disc by remember { mutableStateOf<WiiDisc?>(null) }
    val stage = remember(base.id) { File(context.cacheDir, "rii-${UUID.randomUUID()}") }
    DisposableEffect(stage) {
        onDispose {
            java.util.concurrent.ForkJoinPool.commonPool().execute { synchronized(stage) { stage.deleteRecursively() } }
        }
    }

    fun readDisc(): WiiDisc {
        val original = Uri.parse(base.fileUri)
        val stream =
            if (original.scheme == null) {
                File(base.fileUri).inputStream()
            } else {
                context.contentResolver.openInputStream(original)
            }
        return requireNotNull(
            stream,
        ) { "Restore the original Wii disc" }.use(WiiDisc::read)
    }
    if (installed != null) {
        LaunchedEffect(installed, base) {
            message = "Checking patch files…"
            runCatching {
                withContext(Dispatchers.IO) {
                    val directory = Riivolution.directory(context.noBackupFilesDir, installed)
                    val header = readDisc()
                    header to Riivolution.inspect(directory, header)
                }
            }.onSuccess { (header, inspection) ->
                disc = header
                configs = inspection.first
                selections = inspection.second
                message = "${header.id} • revision ${header.revision}. Tap an option to change it."
            }.onFailure { message = it.message ?: "Check the original disc and patch files." }
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                busy = true
                message = "Checking disc and unpacking ZIP…"
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            synchronized(stage) {
                                val header = readDisc()
                                stage.deleteRecursively()
                                requireNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open ZIP" }.use {
                                    Riivolution.extract(it, stage)
                                }
                                val matches = Riivolution.scan(stage, header)
                                require(matches.sumOf { it.options.size } <= 256) { "Too many options" }
                                header to matches
                            }
                        }
                    }.onSuccess { (header, matches) ->
                        disc = header
                        configs = matches
                        selections = matches.map { xml -> xml.options.map { it.default } }
                        name = matches.first().file.nameWithoutExtension
                        message = "${header.id} • revision ${header.revision}. Tap an option to cycle choices."
                    }.onFailure { message = it.message ?: "Could not import this ZIP. Check the disc and free space." }
                    busy = false
                }
            }
        }
    if (configs.isEmpty() && installed == null) {
        Text("Use a trusted ZIP containing the riivolution folder and its game files.")
        TextButton(
            enabled = !busy,
            onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
        ) {
            Text("Import Riivolution ZIP")
        }
    }
    if (message.isNotBlank()) Text(message)
    if (configs.isNotEmpty()) {
        if (installed == null) {
            OutlinedTextField(value = name, onValueChange = {
                name = it.take(120)
            }, label = { Text("New Wii cartridge name") }, enabled = !busy, singleLine = true)
        }
        configs.forEachIndexed { i, xml ->
            Text(xml.file.name)
            xml.options.forEachIndexed { j, option ->
                val index = selections[i][j]
                TextButton(enabled = !busy, onClick = {
                    selections =
                        selections.mapIndexed { row, values ->
                            if (row != i) {
                                values
                            } else {
                                values.mapIndexed { col, value ->
                                    if (col == j) (value + 1).mod(option.choices.size) else value
                                }
                            }
                        }
                }) {
                    val label = option.name.ifBlank { option.id }
                    val choice = option.choices.getOrNull(index) ?: "Invalid choice"
                    Text("${option.section} / $label • $choice")
                }
            }
        }
        Button(enabled = !busy && (installed != null || name.isNotBlank()), onClick = {
            busy = true
            val game = installed ?: Riivolution.cartridge(base, name.trim())
            val selected = selections
            val header = requireNotNull(disc)
            scope.launch {
                if (!authorise()) {
                    busy = false
                    return@launch
                }
                runCatching {
                    withContext(Dispatchers.IO) {
                        check(
                            GameProcessLock.withIdleAccess(context) {
                                if (installed != null) {
                                    val directory = Riivolution.directory(context.noBackupFilesDir, installed)
                                    Riivolution.inspect(directory, readDisc())
                                    Riivolution.configure(directory, base, header, selected)
                                    return@withIdleAccess
                                }
                                synchronized(stage) {
                                    Riivolution.configure(stage, base, header, selected)
                                    val destination = Riivolution.directory(context.noBackupFilesDir, game)
                                    destination.parentFile!!.mkdirs()
                                    check(
                                        !destination.exists() && stage.renameTo(destination),
                                    ) { "Could not install. Check free space." }
                                    try {
                                        database.gameDao().insert(listOf(game))
                                    } catch (error: Exception) {
                                        destination.renameTo(stage)
                                        throw error
                                    }
                                }
                            },
                        ) { "Close gameplay before changing Wii patches." }
                    }
                }.onSuccess {
                    if (installed != null) {
                        message = "Patch options saved."
                        return@onSuccess
                    }
                    message = "Installed ${game.title}. Open the new Wii cartridge on your shelf."
                    configs = emptyList()
                }.onFailure { message = it.message ?: "Installation failed. Check selected resources." }
                busy = false
            }
        }) { Text(if (installed == null) "Install separate cartridge" else "Save patch options") }
        if (installed == null) {
            TextButton(enabled = !busy, onClick = {
                configs = emptyList()
                message = ""
            }) { Text("Cancel import") }
        }
    }
}
