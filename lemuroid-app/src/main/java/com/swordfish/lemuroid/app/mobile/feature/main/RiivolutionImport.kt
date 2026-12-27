package com.swordfish.lemuroid.app.mobile.feature.main

import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementHeader
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleOperationProgressCard
import com.swordfish.lemuroid.app.mobile.feature.console.StatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.shared.cartvault.ByteFormat
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.RiivolutionXml
import com.swordfish.lemuroid.lib.game.rii.WiiDisc
import com.swordfish.lemuroid.lib.game.rii.WiiResumeRecovery
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
private fun WiiCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

internal data class WiiInstallation(
    val game: Game,
    val original: String,
    val report: String,
    val warnings: List<String>,
)

@Composable
private fun InstallationReport(details: String) {
    var expanded by remember(details) { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide installation report" else "View installation report")
    }
    if (expanded) androidx.compose.foundation.text.selection.SelectionContainer { Text(details) }
}

@Composable
internal fun WiiCompletion(
    result: WiiInstallation,
    launch: (() -> Unit)?,
    modifications: () -> Unit,
    storage: () -> Unit,
) {
    WiiCard("Installation successful") {
        Text(result.game.displayName(), style = MaterialTheme.typography.titleLarge)
        Text("Keep ${result.original} in your Wii library. This cartridge needs it to play.")
        Text("The patch files are installed. After testing, you can move the ZIP to a backup.")
        val (folders, other) =
            result.warnings.partition {
                it.endsWith("adds no replacements") || it.contains("No direct files in ")
            }
        if (folders.isNotEmpty()) Text("Some optional folders added no files. No action needed.")
        if (other.isNotEmpty()) {
            Text(
                "Some patch operations were skipped. Review the installation report before playing.",
            )
        }
        if (launch != null) {
            Button(
                onClick = launch,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Play modified cartridge") }
        }
        OutlinedButton(onClick = modifications) { Text("Installed modifications") }
        OutlinedButton(onClick = storage) { Text("Storage Management") }
        InstallationReport((listOf(result.report) + result.warnings).joinToString("\n"))
    }
}

private class WiiStage(val directory: File) {
    var extraction by mutableStateOf<Riivolution.Extraction?>(null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WiiManagement(
    games: List<Game>,
    database: RetrogradeDatabase?,
    enabled: Boolean,
    authorise: suspend () -> Boolean,
    play: (Game) -> Unit,
    restartModified: ((Game) -> Unit)? = null,
) {
    if (database == null || !enabled) {
        Text("Wii management is unavailable. Wait for the library to finish updating.")
        return
    }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<String?>(null) }
    val originals = games.filter { it.systemId == "wii" && !Riivolution.installed(it) }
    val installed = games.filter(Riivolution::installed)
    val context = LocalContext.current
    var page by remember { mutableStateOf("Overview") }
    val staged = remember { WiiStage(File(context.cacheDir, "rii-${UUID.randomUUID()}")) }
    DisposableEffect(staged) {
        onDispose {
            java.util.concurrent.ForkJoinPool.commonPool().execute {
                synchronized(staged.directory) { staged.directory.deleteRecursively() }
            }
        }
    }
    var recovery by remember { mutableStateOf("") }
    LaunchedEffect(database) {
        withContext(Dispatchers.IO) {
            runCatching {
                GameProcessLock.withIdleAccess(context) {
                    val root = File(context.noBackupFilesDir, "riivolution")
                    if (root.canonicalFile == File(context.noBackupFilesDir.canonicalFile, "riivolution")) {
                        root.listFiles().orEmpty().forEach { dir ->
                            val marker = File(dir, ".registering")
                            if (dir.canonicalFile == dir && marker.isFile &&
                                runCatching { UUID.fromString(dir.name).toString() }.getOrNull() == dir.name
                            ) {
                                val row = database.gameDao().selectByCartridgeId(dir.name)
                                if (Riivolution.recoverRegistration(context.noBackupFilesDir, dir.name, row)) {
                                    recovery = "Interrupted installation cleared. Select the original and retry."
                                }
                            }
                        }
                    }
                    context.cacheDir.listFiles().orEmpty().filter {
                        it != staged.directory && it.name.matches(Regex("rii-[0-9a-f-]{36}")) && it.canonicalFile == it
                    }.forEach { it.deleteRecursively() }
                }
            }.onFailure { recovery = "Could not finish recovery. Check available space and reopen Wii management." }
        }
    }
    ConsoleManagementHeader(
        consoleName = "Wii — Riivolution",
        subtitle = "Manage separate Wii cartridges and patch options",
        iconRes = com.swordfish.lemuroid.lib.R.drawable.game_system_wii,
        statusPills =
            listOf(
                StatusPill("${installed.size} installed", StatusTone.INFO),
                StatusPill(
                    "${originals.size} originals",
                    if (originals.isEmpty()) StatusTone.WARNING else StatusTone.POSITIVE,
                ),
            ),
    )
    var completion by remember { mutableStateOf<WiiInstallation?>(null) }
    completion?.let { result ->
        val registered = installed.firstOrNull { it.cartridgeId == result.game.cartridgeId }
        WiiCompletion(
            result,
            launch = registered?.let { game -> { play(game) } },
            modifications = {
                completion = null
                page = "Installed modifications"
            },
            storage = {
                completion = null
                page = "Storage Management"
            },
        )
        return
    }
    if (recovery.isNotBlank()) Text(recovery)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Overview", "Installed modifications", "Installation", "Storage Management").forEach { label ->
            FilterChip(selected = page == label, onClick = {
                selected = null
                page = label
            }, label = { Text(label) })
        }
    }
    if (page == "Storage Management") {
        WiiCard("Permanent installations") {
            Text("Patch files stay installed after cache cleanup. Originals and isolated saves are kept on removal.")
        }
    }
    if (page != "Installation" && selected == null) {
        WiiCard("Installed cartridges") {
            if (installed.isEmpty()) Text("No modified cartridges installed yet.")
            installed.forEach { mod ->
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { selected = mod.cartridgeId }) {
                    Text(mod.displayName())
                }
            }
        }
    }
    if (selected != null) OutlinedButton(onClick = { selected = null }) { Text("Back to Wii management") }
    installed.firstOrNull { it.cartridgeId == selected }?.let { mod ->
        key(mod.cartridgeId) {
            WiiCard(mod.displayName()) {
                var size by remember { mutableStateOf("Measuring installation…") }
                LaunchedEffect(mod) {
                    size =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val dir = Riivolution.directory(context.noBackupFilesDir, mod)
                                ByteFormat.format(dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
                            }.getOrDefault("Size unavailable")
                        }
                }
                Text(size, style = MaterialTheme.typography.bodySmall)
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
                    OutlinedButton(enabled = !removing, onClick = { play(mod) }) { Text("Play modified cartridge") }
                    if (restartModified != null) {
                        Text(
                            "Black screen after opening a Wii Channel? Restart without loading automatic progress.",
                        )
                        Text(
                            "Keeps the previous auto state, in-game saves and manual states.",
                        )
                        OutlinedButton(enabled = !removing, onClick = { restartModified(mod) }) {
                            Text("Restart without resume")
                        }
                        var coldOnly by remember(mod.cartridgeId) { mutableStateOf<Boolean?>(null) }
                        LaunchedEffect(mod.cartridgeId) {
                            coldOnly =
                                withContext(Dispatchers.IO) {
                                    WiiResumeRecovery.coldOnly(context.noBackupFilesDir, mod.cartridgeId)
                                }
                        }
                        Text("If the Channel or settings turn black, avoid opening them again in Dolphin.")
                        Text("Cold starts keep in-game saves and manual states. The automatic state stays untouched.")
                        OutlinedButton(enabled = coldOnly != null && !removing, onClick = {
                            scope.launch {
                                if (!authorise()) return@launch
                                val next = coldOnly != true
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        check(
                                            GameProcessLock.withIdleAccess(context) {
                                                WiiResumeRecovery.setColdOnly(
                                                    context.noBackupFilesDir,
                                                    mod.cartridgeId,
                                                    next,
                                                )
                                            },
                                        )
                                    }
                                }.onSuccess { coldOnly = next }.onFailure {
                                    status = "Close gameplay and check storage before changing automatic resume."
                                }
                            }
                        }) {
                            Text(if (coldOnly == true) "Restore automatic resume" else "Always start without resume")
                        }
                    }
                    Text("Configuration", style = MaterialTheme.typography.titleMedium)
                    RiivolutionImport(original, database, staged, authorise, mod)
                } else if (baseId != null) {
                    Text("Restore the original Wii cartridge to play or change patches.")
                }
                if (status.isNotEmpty()) Text(status)
                if (confirm) {
                    Text(
                        "Remove ${mod.displayName()} and patches? Originals and saves stay.",
                    )
                    OutlinedButton(enabled = !removing, onClick = { confirm = false }) { Text("Keep cartridge") }
                }
                OutlinedButton(enabled = !removing, onClick = {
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
    if (page in listOf("Overview", "Installation") && selected == null) {
        WiiCard("Install a modification") {
            Text(
                "Choose an original Wii disc. Only matching patches will be offered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("${ByteFormat.format(context.cacheDir.usableSpace)} free", style = MaterialTheme.typography.bodySmall)
            if (originals.isEmpty()) Text("Add an original Wii disc to your shelf first.")
            originals.forEach { original ->
                Button(modifier = Modifier.fillMaxWidth(), onClick = { selected = original.cartridgeId }) {
                    Text(original.displayName())
                }
            }
        }
    }
    originals.firstOrNull { it.cartridgeId == selected }?.let { original ->
        key(original.cartridgeId) {
            WiiCard(original.displayName()) {
                RiivolutionImport(original, database, staged, authorise, onComplete = {
                    selected = null
                    completion = it
                })
            }
        }
    }
}

@Composable
private fun RiivolutionImport(
    base: Game,
    database: RetrogradeDatabase,
    staged: WiiStage,
    authorise: suspend () -> Boolean,
    installed: Game? = null,
    onComplete: (WiiInstallation) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("") }
    var bytes by remember { mutableStateOf(0L) }
    var files by remember { mutableStateOf(0) }
    var fraction by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var committed by remember { mutableStateOf(false) }
    if (busy) {
        var elapsed by remember { mutableStateOf(0L) }
        LaunchedEffect(Unit) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                elapsed = (SystemClock.elapsedRealtime() - start) / 1000
                kotlinx.coroutines.delay(500)
            }
        }
        Dialog(onDismissRequest = {}) {
            val percent = fraction?.let { " · ${(it * 100).toInt()}% of ZIP read" }.orEmpty()
            ConsoleOperationProgressCard(
                operationName = "Wii",
                stageLabel = phase,
                detail = "$files files · $bytes bytes · ${elapsed}s$percent",
                progress = fraction,
                canCancel = !committed,
                onCancel = { if (!committed) job?.cancel() },
            )
        }
    }
    var message by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var configs by remember { mutableStateOf(emptyList<RiivolutionXml>()) }
    var selections by remember { mutableStateOf(emptyList<List<Int>>()) }
    var disc by remember { mutableStateOf<WiiDisc?>(null) }
    val stage = staged.directory
    var report by remember { mutableStateOf("") }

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

    fun importPackage(uri: Uri?) {
        report = ""
        busy = true
        phase = "Checking original game"
        files = 0
        bytes = 0
        fraction = null
        committed = false
        job =
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val task = currentCoroutineContext()
                        synchronized(stage) {
                            val header = readDisc()
                            task.ensureActive()
                            if (uri == null) {
                                phase = "Checking staged files"
                                val prior = requireNotNull(staged.extraction) { "Import the ZIP again." }
                                var last = 0L
                                try {
                                    prior.verify { count, written ->
                                        task.ensureActive()
                                        val now = SystemClock.elapsedRealtime()
                                        if (now - last >= 100 || count != files) {
                                            files = count
                                            bytes = written
                                            fraction = if (prior.bytes > 0) written.toFloat() / prior.bytes else null
                                            last = now
                                        }
                                    }
                                    // A prior publication attempt may have written provisional choices.
                                    File(stage, "installation").delete()
                                    File(stage, ".registering").delete()
                                } catch (error: Exception) {
                                    if (error !is kotlinx.coroutines.CancellationException) staged.extraction = null
                                    throw error
                                }
                            } else {
                                phase = "Reading installation package"
                                staged.extraction = null
                                stage.deleteRecursively()
                                val total =
                                    runCatching {
                                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                                    }.getOrNull()?.takeIf { it > 0 }
                                val source =
                                    requireNotNull(context.contentResolver.openInputStream(uri)) {
                                        "Cannot open ZIP. Check storage access."
                                    }
                                val stream =
                                    object : java.io.FilterInputStream(source) {
                                        var consumed = 0L

                                        override fun read(
                                            buffer: ByteArray,
                                            offset: Int,
                                            length: Int,
                                        ): Int {
                                            task.ensureActive()
                                            val count = super.read(buffer, offset, length)
                                            if (count > 0) consumed += count
                                            return count
                                        }
                                    }
                                phase = "Extracting files"
                                var last = 0L
                                staged.extraction =
                                    stream.use {
                                        Riivolution.extract(it, stage) { count, written ->
                                            task.ensureActive()
                                            val now = SystemClock.elapsedRealtime()
                                            if (now - last >= 100 || count != files) {
                                                files = count
                                                bytes = written
                                                fraction =
                                                    total?.takeIf { stream.consumed <= it }?.let {
                                                        stream.consumed.toFloat() / it
                                                    }
                                                last = now
                                            }
                                        }
                                    }
                            }
                            fraction = null
                            phase = "Validating compatibility"
                            task.ensureActive()
                            val matches =
                                Riivolution.scan(stage, header) {
                                    report = (listOf(it.summary()) + it.classifications).joinToString("\n")
                                }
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
                }.onFailure {
                    message =
                        if (it is kotlinx.coroutines.CancellationException) {
                            "Import cancelled."
                        } else {
                            "Import failed · $phase · ${it.message ?: "Check the disc, ZIP and free space."}"
                        }
                }
                busy = false
            }
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importPackage(uri)
        }
    if (configs.isEmpty() && installed == null) {
        if (staged.extraction != null) {
            OutlinedButton(enabled = !busy, onClick = { importPackage(null) }) {
                Text("Retry with extracted files")
            }
            Text("Rechecks the last extraction for this disc. Import the ZIP again if the source changed.")
        }
        Text("Use a trusted ZIP containing the riivolution folder and its game files.")
        OutlinedButton(
            enabled = !busy,
            onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
        ) {
            Text("Import Riivolution ZIP")
        }
    }
    if (report.isNotBlank()) InstallationReport(report)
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
                OutlinedButton(enabled = !busy, onClick = {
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
        val hasChoice = selections.any { row -> row.any { it > 0 } }
        if (!hasChoice) Text("Choose a patch above. All options are currently disabled.")
        Button(enabled = !busy && hasChoice && (installed != null || name.isNotBlank()), onClick = {
            phase = "Validating compatibility"
            fraction = null
            committed = false
            busy = true
            val game = installed ?: Riivolution.cartridge(base, name.trim())
            val selected = selections
            val header = requireNotNull(disc)
            var warnings = emptyList<String>()
            job =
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
                                        currentCoroutineContext().ensureActive()
                                        committed = true
                                        warnings = Riivolution.configure(directory, base, header, selected)
                                        return@withIdleAccess
                                    }
                                    val task = currentCoroutineContext()
                                    require(readDisc() == header) { "Original disc changed. Select the package again." }
                                    synchronized(stage) {
                                        warnings = Riivolution.configure(stage, base, header, selected)
                                        val destination = Riivolution.directory(context.noBackupFilesDir, game)
                                        destination.parentFile!!.mkdirs()
                                        File(stage, ".registering").writeText(game.cartridgeId)
                                        task.ensureActive()
                                        committed = true
                                        phase = "Installing modification"
                                        check(
                                            !destination.exists() && stage.renameTo(destination),
                                        ) { "Could not install. Check free space." }
                                        try {
                                            phase = "Registering cartridge"
                                            check(database.gameDao().insert(listOf(game)).single() > 0) {
                                                "Cartridge registration failed."
                                            }
                                        } catch (error: Exception) {
                                            destination.renameTo(stage)
                                            throw error
                                        }
                                        staged.extraction = null
                                        File(destination, ".registering").delete()
                                    }
                                },
                            ) { "Close gameplay before changing Wii patches." }
                        }
                    }.onSuccess {
                        if (installed != null) {
                            message = (listOf("Patch options saved.") + warnings).joinToString("\n")
                            return@onSuccess
                        }
                        val details =
                            buildString {
                                appendLine("${header.id} • revision ${header.revision}")
                                appendLine(report)
                                configs.forEachIndexed { i, xml ->
                                    xml.options.forEachIndexed { j, option ->
                                        val label = option.name.ifBlank { option.id }
                                        val value = option.choices[selected[i][j]]
                                        appendLine("${xml.file.name} · ${option.section} / $label · $value")
                                    }
                                }
                            }
                        onComplete(WiiInstallation(game, base.displayName(), details, warnings))
                        configs = emptyList()
                    }.onFailure {
                        message =
                            if (it is kotlinx.coroutines.CancellationException) {
                                "Installation cancelled."
                            } else {
                                "Installation failed · $phase · ${it.message ?: "Check resources."}"
                            }
                    }
                    busy = false
                }
        }) { Text(if (installed == null) "Install separate cartridge" else "Save patch options") }
        if (installed == null) {
            OutlinedButton(enabled = !busy, onClick = {
                configs = emptyList()
                staged.extraction = null
                report = ""
                message = ""
                scope.launch(Dispatchers.IO) {
                    synchronized(stage) { if (staged.extraction == null) stage.deleteRecursively() }
                }
            }) { Text("Cancel import") }
        }
    }
}
