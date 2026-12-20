package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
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
internal fun RiivolutionImport(
    base: Game,
    database: RetrogradeDatabase,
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
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                busy = true
                message = "Checking disc and unpacking ZIP…"
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            synchronized(stage) {
                                val original = Uri.parse(base.fileUri)
                                val stream =
                                    if (original.scheme == null) {
                                        File(base.fileUri).inputStream()
                                    } else {
                                        context.contentResolver.openInputStream(original)
                                    }
                                val header =
                                    requireNotNull(
                                        stream,
                                    ) { "Restore the original Wii disc" }.use(WiiDisc::read)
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
    if (configs.isEmpty()) {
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
        OutlinedTextField(value = name, onValueChange = {
            name = it.take(120)
        }, label = { Text("New Wii cartridge name") }, enabled = !busy, singleLine = true)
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
        Button(enabled = !busy && name.isNotBlank(), onClick = {
            busy = true
            val game = Riivolution.cartridge(base, name.trim())
            val selected = selections
            val header = requireNotNull(disc)
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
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
                    }
                }.onSuccess {
                    message = "Installed ${game.title}. Open the new Wii cartridge on your shelf."
                    configs = emptyList()
                }.onFailure { message = it.message ?: "Installation failed. Check selected resources." }
                busy = false
            }
        }) { Text("Install separate cartridge") }
        TextButton(enabled = !busy, onClick = {
            configs = emptyList()
            message = ""
        }) { Text("Cancel import") }
    }
}
