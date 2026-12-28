package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.metaSystemID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun sizeLabel(n: Long) = if (n < MB) "$n bytes" else "%.1f MiB".format(n.toDouble() / MB)

@Composable
private fun Original(
    game: Game?,
    system: GameSystem?,
    info: PatchBase? = null,
) {
    val cover = game?.displayCoverUrl()
    Row(
        Modifier.fillMaxWidth().padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = system?.let { painterResource(it.metaSystemID().imageResId) }
        if (cover != null) {
            AsyncImage(cover, null, Modifier.size(56.dp), placeholder = icon, error = icon)
        } else if (icon != null) {
            Image(icon, null, Modifier.size(52.dp))
        }
        Column {
            Text(
                game?.displayName() ?: File(info?.name.orEmpty()).nameWithoutExtension,
                style = MaterialTheme.typography.titleMedium,
            )
            val console = system?.let { LocalContext.current.getString(it.titleResId) }
            Text(
                listOfNotNull(console, info?.revision).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(info?.name ?: game?.fileName.orEmpty(), style = MaterialTheme.typography.bodySmall)
            if (info != null) {
                info.prepared?.let { Text("$it → ISO · Prepared", style = MaterialTheme.typography.labelMedium) }
                if (info.sparse) Text("Omitted blocks were filled with zeros. Some patches need an exact disc copy.")
                Text(
                    sizeLabel(info.size) + " · CRC32 %08X".format(info.crc),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

private fun problem(e: Throwable) =
    when (e) {
        is SecurityException -> "Storage access denied. Reselect the file from its original folder."
        is java.io.FileNotFoundException -> "File unavailable. Download a local copy and select it again."
        is java.io.EOFException -> "Incomplete file. Download a fresh copy and retry."
        is java.util.zip.ZipException -> "Unreadable ZIP. Choose a complete, unencrypted package."
        is UnsatisfiedLinkError -> "Xdelta is unavailable in this installation. Check the ARM64 app build."
        is java.io.IOException -> "Check local file access and free space. ${e.message.orEmpty()}"
        else ->
            e.message?.takeUnless { it.startsWith("Failed requirement") || it.startsWith("Check failed") }
                ?: "This step failed (${e.javaClass.simpleName}). Check the selected files and retry."
    }

@Composable
internal fun Cartpatch(
    games: List<Game>,
    database: RetrogradeDatabase?,
    enabled: Boolean,
    authorise: suspend() -> Boolean,
    play: (Game) -> Unit,
    view: (Game) -> Unit,
    shelf: () -> Unit,
    patchBaseId: String?,
    home: () -> Unit,
) {
    val context = LocalContext.current
    if (database == null) {
        Column(Modifier.padding(16.dp)) {
            TextButton(onClick = home) { Text("‹ Back to CARTVAULT") }
            Text("Open CARTPATCH after the library refresh finishes.")
        }
        return
    }
    val editions = remember(database) { Editions(context, database) }
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var source by remember { mutableStateOf<Uri?>(null) }
    var delta by remember { mutableStateOf<Uri?>(null) }
    var ext by remember { mutableStateOf("") }
    var system by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var base by remember { mutableStateOf<Game?>(null) }
    var previous by remember { mutableStateOf<Game?>(null) }
    var result by remember { mutableStateOf<Game?>(null) }
    var remove by remember { mutableStateOf<Game?>(null) }
    val requested = patchBaseId
    var step by remember { mutableStateOf(if (requested == null) 0 else 1) }
    var info by remember { mutableStateOf<PatchBase?>(null) }
    var choices by remember { mutableStateOf(emptyList<PatchChoice>()) }
    var choice by remember { mutableStateOf<PatchChoice?>(null) }
    var query by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var visible by remember(query) { mutableStateOf(8) }
    val scroll = rememberScrollState()
    LaunchedEffect(step, failed) { scroll.scrollTo(0) }

    val session = remember(context) { PatchSession(context) }
    androidx.compose.runtime.DisposableEffect(session) {
        onDispose {
            val running = job
            if (running == null) session.close() else running.invokeOnCompletion { session.close() }
        }
    }

    fun label(uri: Uri) =
        runCatching {
            resolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

    fun operation(
        stage: String,
        manage: Boolean = false,
        block: suspend () -> Unit,
    ) {
        if (job != null) return
        failed = false
        status = stage
        job =
            scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    if (manage) check(enabled) { "Wait for the library refresh to finish and retry." }
                    if (manage) check(authorise()) { "Installation was not authorised." }
                    withContext(Dispatchers.IO) {
                        if (manage) {
                            check(
                                GameProcessLock.withIdleAccess(context) {
                                    editions.recover()
                                    block()
                                },
                            ) { "Close gameplay before changing managed cartridges." }
                        } else {
                            block()
                        }
                    }
                } catch (e: Exception) {
                    failed = isActive
                    status = if (failed) "$status · ${problem(e)}" else "Cancelled. Selections retained."
                } catch (e: UnsatisfiedLinkError) {
                    failed = true
                    status = problem(e)
                } finally {
                    job = null
                }
            }
        job?.start()
    }

    fun select(
        uri: Uri,
        game: Game?,
    ) {
        operation("Checking original") {
            val task = currentCoroutineContext()
            val fileName = game?.fileName ?: label(uri)
            var phase = "Reading original"
            status = "$phase · $fileName"
            var suffix = ""
            var detected = ""
            val original =
                session.stageBase(uri, fileName, { original ->
                    suffix =
                        when (original.detected) {
                            "gc" -> if (original.prepared != null || fileName.endsWith(".iso", true)) "iso" else "gcm"
                            "n64" -> "z64"
                            else -> File(fileName).extension.lowercase()
                        }
                    val options =
                        systems(suffix).filter {
                            (original.detected == null || it.id.dbname == original.detected) &&
                                (game == null || it.id.dbname == game.systemId) &&
                                (previous == null || it.id.dbname == previous?.systemId) &&
                                (it.id.dbname != "gc" || original.detected == "gc")
                        }
                    require(
                        options.isNotEmpty(),
                    ) { "No compatible console for $fileName. Choose an enabled single-file game." }
                    detected = options.singleOrNull()?.id?.dbname.orEmpty()
                }, stage = {
                    phase = it
                    status = "$phase · $fileName"
                }) {
                    task.ensureActive()
                    if (it % MB < 131072) status = "$phase · $fileName · ${it / MB} MiB"
                }
            info = original
            ext = suffix
            system = detected
            base = game
            source = uri
            status = ""
            step = 2
        }
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) select(uri, null)
        }

    fun choose(candidate: PatchChoice) {
        choice = candidate
        name = previous?.displayName() ?: candidate.title ?: File(candidate.label).nameWithoutExtension.take(90)
        status = ""
        failed = false
        step = 3
    }
    val patch =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                operation("Opening modification") {
                    val task = currentCoroutineContext()
                    val fileName = label(uri)
                    status = "Opening modification · $fileName"
                    val found =
                        session.stagePackage(uri, fileName) { action, n ->
                            task.ensureActive()
                            val next = "$action · $fileName · ${n / MB} MiB"
                            if (status != next) status = next
                        }
                    choices = found
                    delta = uri
                    status = ""
                    if (found.size == 1) choose(found.single())
                }
            }
        }
    LaunchedEffect(requested) {
        withContext(Dispatchers.IO) {
            runCatching { GameProcessLock.withIdleAccess(context) { editions.recover() } }
                .onFailure { status = "Check managed storage before installing." }
        }
        if (requested != null) {
            val game = games.find { it.cartridgeId == requested }
            step = 1
            if (game != null) select(Uri.parse(game.fileUri), game) else status = "Select the original again."
        }
    }

    fun start(old: Game?) {
        session.close()
        previous = old
        info = null
        base = null
        source = null
        delta = null
        choice = null
        choices = emptyList()
        status = ""
        failed = false
        remove = null
        query = ""
        step = 1
    }

    fun back() {
        status = ""
        failed = false
        if (step == 1) session.close()
        if (step == 4 || step == 0) step = 0 else step--
    }
    BackHandler(job != null || step != 0) { if (job == null) back() }
    val original = info
    val selected = choice
    val done = result
    com.swordfish.lemuroid.app.mobile.feature.shelf.Celebration(
        done != null && step == 4 && !failed,
        com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent.PATCH,
    )
    val console = systems(ext).find { it.id.dbname == system }
    val busy = job != null
    val warning = if (selected != null && original != null) selected.mismatch(original) else null
    val available = remember(step, failed, busy) { context.noBackupFilesDir.usableSpace }
    val need = if (selected != null && original != null) selected.needed(original) else 0L
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = com.swordfish.lemuroid.app.mobile.feature.main.compactProductHeight()
        val wide = maxWidth >= 680.dp
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = home, enabled = !busy) { Text("‹ Back to CARTVAULT") }
                Text(
                    if (compact && step in 1..3) {
                        "CARTPATCH · $step/3 · " + listOf("Game", "Patch", "Review")[step - 1]
                    } else {
                        "CARTPATCH"
                    },
                    style = type.titleMedium,
                    color = colors.primary,
                )
            }
            if (!compact && step in 1..3) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("1  Game", "2  Patch", "3  Review").forEachIndexed { i, title ->
                        Surface(
                            Modifier.weight(1f),
                            shape = MaterialTheme.shapes.medium,
                            color = if (step == i + 1) colors.primary else colors.surfaceVariant,
                        ) {
                            Text(title, Modifier.padding(10.dp), style = type.labelLarge)
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.weight(1f).verticalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val summary: @Composable () -> Unit = {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (original == null) "ORIGINAL GAME" else "SELECTED ORIGINAL",
                                style = type.labelLarge,
                            )
                            if (original != null) {
                                Original(base, console, original)
                                if (step > 1) {
                                    TextButton(onClick = {
                                        step = 1
                                        status = ""
                                    }, enabled = !busy) { Text("Change game") }
                                }
                            } else {
                                Text("Start with a game you own", style = type.titleLarge)
                                Text(
                                    "Use a cartridge or file. Supported discs are prepared automatically.",
                                )
                            }
                            Text("Your original and its saves stay unchanged.", style = type.bodyMedium)
                        }
                    }
                }
                if (wide && step in 1..3) Column(Modifier.weight(.85f)) { summary() }
                Column(
                    Modifier.weight(1.25f),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 10.dp),
                ) {
                    if (!busy && status.isNotBlank()) Text(status, color = if (failed) colors.error else colors.primary)
                    if (!wide && step in 1..3) summary()
                    when (step) {
                        0 -> {
                            Text("Modified cartridges", style = type.headlineSmall)
                            Text(
                                "Create an offline copy from Xdelta, IPS, BPS or UPS. ZIP and 7z packages welcome.",
                            )
                            val installed = remember(games, done) { games.filter(editions::owns) }
                            Text("Installed · ${installed.size}", style = type.titleMedium)
                            installed.forEach { game ->
                                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceVariant) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(game.displayName(), style = type.titleMedium)
                                        TextButton(onClick = { view(game) }, enabled = !busy) { Text("View Cartridge") }
                                        TextButton(enabled = !busy, onClick = {
                                            operation("Verifying", true) {
                                                val file = editions.file(game)
                                                val expected = File(file.parentFile, "receipt").readLines().last()
                                                val task = currentCoroutineContext()
                                                check(
                                                    file.inputStream().use {
                                                        it.digestTo(null) { task.ensureActive() }
                                                    } == expected,
                                                ) {
                                                    "Checksum changed. Repair this edition."
                                                }
                                                status = "Verified · ${game.displayName()}"
                                            }
                                        }) { Text("Verify installation") }
                                        TextButton(
                                            onClick = { start(game) },
                                            enabled = !busy,
                                        ) { Text("Repair or update") }
                                        TextButton(enabled = !busy, onClick = {
                                            if (remove != game) {
                                                remove = game
                                            } else {
                                                operation("Removing edition", true) {
                                                    val dao = database.gameDao()
                                                    check(dao.selectById(game.id)?.fileUri == game.fileUri)
                                                    dao.delete(listOf(game))
                                                    check(editions.file(game).parentFile!!.deleteRecursively())
                                                    status = "Edition removed · Saves retained"
                                                }
                                            }
                                        }) {
                                            Text(
                                                if (remove == game) "Confirm · Keep saves" else "Remove edition",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            Text("From your library", style = type.titleLarge)
                            OutlinedTextField(
                                query,
                                { query = it },
                                Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Search title, console or filename") },
                            )
                            val matches =
                                remember(games, query, visible) {
                                    games.asSequence().filter {
                                        val systemName = GameSystem.all().find { sys -> sys.id.dbname == it.systemId }
                                        val titles =
                                            listOf(
                                                it.displayName(),
                                                it.fileName,
                                                systemName?.let {
                                                        sys ->
                                                    context.getString(sys.titleResId)
                                                }.orEmpty(),
                                            )
                                        titles.any { title -> title.contains(query, true) } && patchable(it)
                                    }.take(visible + 1).toList()
                                }
                            if (matches.isEmpty()) Text("No matching cartridges. Browse storage below.")
                            matches.take(visible).forEach { game ->
                                Surface(
                                    onClick = { select(Uri.parse(game.fileUri), game) },
                                    enabled = !busy,
                                    shape = MaterialTheme.shapes.medium,
                                    color = colors.surfaceVariant,
                                ) {
                                    Original(game, GameSystem.findById(game.systemId))
                                }
                            }
                            if (matches.size > visible) TextButton(onClick = { visible += 8 }) { Text("Show more") }
                        }
                        2 -> {
                            Text("Select modification", style = type.titleLarge)
                            Text("Open a ZIP, 7z or a single Xdelta, IPS, UPS or BPS file. Only patch data is used.")
                            if (choices.size > 1) Text("Choose an edition", style = type.titleMedium)
                            choices.forEach { item ->
                                Surface(
                                    onClick = { choose(item) },
                                    enabled = !busy,
                                    shape = MaterialTheme.shapes.medium,
                                    color = colors.surfaceVariant,
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(item.title ?: item.label, style = type.titleMedium)
                                        Text("${item.format} · ${sizeLabel(item.bytes)}", style = type.labelLarge)
                                        item.entry?.let { Text(it, style = type.bodySmall) }
                                    }
                                }
                            }
                        }
                        3 ->
                            if (original != null && selected != null) {
                                Text(
                                    if (previous == null) "Review cartridge" else "Update cartridge",
                                    style = type.titleLarge,
                                )
                                OutlinedTextField(
                                    name,
                                    { name = it.take(100) },
                                    Modifier.fillMaxWidth(),
                                    enabled = !busy && previous == null,
                                    singleLine = true,
                                    label = { Text("Cartridge name") },
                                )
                                Text("${selected.format} · ${selected.entry ?: selected.label}")
                                val ambiguous = original.detected == null && base == null && previous == null
                                if (console == null || (ambiguous && systems(ext).size > 1)) {
                                    systems(ext).filter { it.id.dbname != "gc" }.forEach { option ->
                                        OutlinedButton(onClick = { system = option.id.dbname }, enabled = !busy) {
                                            Text(context.getString(option.titleResId))
                                        }
                                    }
                                }
                                val target = console?.let { context.getString(it.titleResId) } ?: "Choose console"
                                Text("$target · .$ext · Managed storage", style = type.titleMedium)
                                Text(
                                    warning ?: when {
                                        selected.akaneia -> "Melee USA Rev 2 · CRC32 and SHA-1 verified"
                                        selected.remix != null -> "USA v1.0 verified · 8 MB Expansion Pak required"
                                        selected.sourceCrc != null -> "Source size and CRC32 verified."
                                        else -> "Revision unverified. Check the patch author's required game version."
                                    },
                                    color = if (warning != null) colors.error else colors.onSurface,
                                )
                                Text("${sizeLabel(need)} needed · ${sizeLabel(available)} free")
                                if (need > available) Text("Free up storage before installing.", color = colors.error)
                                if (previous != null) Text("Replaces this edition and keeps its existing saves.")
                            }
                        4 ->
                            if (done != null) {
                                Text("Installation successful", style = type.headlineSmall)
                                Original(done, console)
                                Text(
                                    "Ready on your Shelf. Plays without the original or patch.",
                                )
                                OutlinedButton(onClick = { view(done) }) { Text("View Cartridge") }
                                OutlinedButton(onClick = shelf) { Text("Return to Shelf") }
                                TextButton(onClick = { back() }) { Text("Manage Modifications") }
                            }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) {
                    OutlinedButton(onClick = {
                        job?.cancel()
                    }, enabled = status != "Registering cartridge" && status != "Removing edition") {
                        Text("Cancel")
                    }
                    Text(status, Modifier.weight(1f))
                } else {
                    if (step in 1..3) TextButton(onClick = { back() }) { Text("Back") }
                    val ready =
                        step != 3 || (console != null && name.isNotBlank() && warning == null && need <= available)
                    Button(modifier = Modifier.weight(1f), enabled = ready, onClick = {
                        when (step) {
                            0 -> start(null)
                            1 -> pick.launch(arrayOf("*/*"))
                            2 -> patch.launch(arrayOf("*/*"))
                            3 ->
                                operation("Installing", true) {
                                    result =
                                        editions.publish(
                                            source!!, delta!!, ext, system, name, base, previous, session,
                                            { status = it }, checkNotNull(selected), checkNotNull(original),
                                        )
                                    status = ""
                                    session.close()
                                    step = 4
                                }
                            4 -> done?.let(play)
                        }
                    }) {
                        Text(
                            listOf(
                                "Create patched cartridge",
                                "Choose base file",
                                "Choose patch or package",
                                if (failed) {
                                    "Retry installation"
                                } else if (previous == null) {
                                    "Install cartridge"
                                } else {
                                    "Update cartridge"
                                },
                                "Play Now",
                            )[step],
                        )
                    }
                }
            }
        }
    }
}
