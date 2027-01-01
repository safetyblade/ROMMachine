package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

private fun sizeLabel(n: Long) = if (n < MB) "$n bytes" else "%.1f MiB".format(n.toDouble() / MB)

@Composable
private fun Original(
    game: Game?,
    system: GameSystem?,
    info: PatchBase? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (game != null) {
            com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront(
                game,
                Modifier.size(72.dp, 88.dp),
                showWordmark = false,
            )
        } else if (system != null) {
            com.swordfish.lemuroid.app.mobile.shared.compose.ui.CatalogueCartridgeFront(
                File(info?.name.orEmpty()).nameWithoutExtension,
                system.id.dbname,
                Modifier.size(72.dp, 88.dp),
            )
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
                    if (info.name.endsWith(
                            ".pspdir",
                        )
                    ) {
                        "Verified PSP folder"
                    } else {
                        sizeLabel(info.size) + " · CRC32 %08X".format(info.crc)
                    },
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
    fromLibrary: Boolean,
    contentId: String?,
    home: () -> Unit,
) {
    val context = LocalContext.current
    val backLabel = if (fromLibrary) "‹ Back to Game Library" else "‹ Back to CARTVAULT"
    if (database == null) {
        Column(Modifier.padding(16.dp)) {
            TextButton(onClick = home) { Text(backLabel) }
            Text("Open CARTPATCH after the library refresh finishes.")
        }
        return
    }
    val editions = remember(database) { Editions(context, database) }
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var inspectionFailure by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var previous by remember { mutableStateOf<Game?>(null) }
    var discQuestion by remember { mutableStateOf<CompletableDeferred<DiscMethod>?>(null) }
    var completeFolder by remember { mutableStateOf(false) }
    discQuestion?.let { answer ->
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { job?.cancel() },
            title = { Text("How should these disc files be used?") },
            text = {
                Text(
                    if (completeFolder && previous != null) {
                        "Launch as folder keeps this cartridge and its saves separate. " +
                            "Choose included saves at Review. Build ISO keeps the repair workflow."
                    } else if (completeFolder) {
                        "Use folder launch when the author recommends it. Games that read disc sectors may need an ISO."
                    } else {
                        "Keep base files for updates. Build separately only for a complete game."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { answer.complete(if (completeFolder) DiscMethod.DIRECTORY else DiscMethod.OVERLAY) },
                ) { Text(if (completeFolder)"Launch as folder" else "Apply replacements") }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = {
                        answer.complete(DiscMethod.ASSEMBLE)
                    }) { Text(if (completeFolder)"Build ISO" else "Build separately") }
                    TextButton(onClick = { job?.cancel() }) { Text("Cancel") }
                }
            },
        )
    }
    var source by remember { mutableStateOf<Uri?>(null) }
    var delta by remember { mutableStateOf<Uri?>(null) }
    var ext by remember { mutableStateOf("") }
    var system by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var base by remember { mutableStateOf<Game?>(null) }
    var result by remember { mutableStateOf<Game?>(null) }
    var remove by remember { mutableStateOf<Game?>(null) }
    val requested = patchBaseId
    var step by remember { mutableStateOf(if (requested == null) 0 else 1) }
    var info by remember { mutableStateOf<PatchBase?>(null) }
    var dlc by remember { mutableStateOf<DlcInventory?>(null) }
    var psp by remember { mutableStateOf<PspPlan?>(null) }
    var refresh by remember { mutableStateOf(0) }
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
        inspectionFailure = null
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
                    if (failed && stage == "Inspecting PSP modification") {
                        val cause = e.cause ?: e
                        val frame =
                            cause.stackTrace.firstOrNull {
                                it.fileName?.startsWith("Psp") == true || it.fileName == "PatchSession.kt"
                            }
                        val phase = status.takeIf { it.matches(Regex("[a-zA-Z0-9 ·]+")) } ?: stage
                        inspectionFailure = "CARTPATCH PSP · $phase · ${cause.javaClass.simpleName} " +
                            "${frame?.fileName ?: "provider"} ${frame?.lineNumber ?: "unknown"} " +
                            session.inspectionDetail
                    }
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

    var transfer by remember { mutableStateOf<Pair<Game, Boolean>?>(null) }
    val backupImage =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val request = transfer
            transfer = null
            if (uri != null && request != null) {
                val (row, restore) = request
                operation("Checking recovery image", true) {
                    check(database.gameDao().selectByCartridgeId(row.cartridgeId)?.fileUri == row.fileUri)
                    require(
                        restore ||
                            (
                                uri.authority == "com.android.externalstorage.documents" &&
                                    !StoragePolicy(context).protected(row)
                            ),
                    ) {
                        "Choose a separately stored local image. Protected games cannot be offloaded."
                    }
                    transferPspImage(
                        editions.file(row),
                        restore,
                        { requireNotNull(resolver.openInputStream(uri)) },
                    ) { n ->
                        status = "Checking image · ${n / MB} MiB"
                    }
                    refresh++
                    status = if (restore)"Restored · Progress kept" else "Offloaded · Progress kept"
                }
            }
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
            psp = null
            choice = null
            choices = emptyList()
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

    fun inspectPsp(
        uris: List<Uri>,
        folder: Boolean = false,
    ) {
        if (uris.isEmpty())return
        operation("Inspecting PSP modification") {
            val task = currentCoroutineContext()
            val primary = uris.first()
            var declared: Long? = null
            val entries =
                if (folder) {
                    pspFolder(resolver, primary, { declared = it }) {
                        task.ensureActive()
                    }
                } else {
                    uris.asSequence().map { label(it) to it }
                }

            suspend fun decideMethod(complete: Boolean): DiscMethod {
                completeFolder = complete
                val answer = CompletableDeferred<DiscMethod>()
                discQuestion = answer
                return try {
                    answer.await()
                } finally {
                    discQuestion = null
                }
            }
            val (plan, original) =
                session.stagePsp(
                    primary,
                    entries,
                    step == 2,
                    sizeHint = { declared },
                    folderChoice = { choosePspLaunch(previous?.fileName) { decideMethod(true) } },
                    decide = { decideMethod(false) },
                ) { action, n ->
                    task.ensureActive()
                    val message = if (action == "Checking disc layout") action else "$action · ${n / MB} MiB"
                    if (status != message)status = message
                }
            // Change the target only after successful preparation. Cancellation must retain the repair target.
            val separate = plan.needsSeparateFolder(previous?.fileName)
            if (separate) previous = null
            psp = dlc?.combine(plan) ?: if (previous == null) plan.newCartridge() else plan
            if (plan.image != null) {
                source = primary
                base = null
            }
            info = original
            ext = File(original.name).extension.lowercase()
            system = "psp"
            delta = primary
            choices = plan.patches
            status = ""
            step = 2
            if (choices.size == 1) {
                choose(choices.single())
                if (choice?.format == "PSP") {
                    val title = plan.disc.title ?: base?.displayName() ?: "PSP"
                    name =
                        if (separate) {
                            plan.separateTitle()
                        } else {
                            previous?.displayName() ?: title.take(78) + " · Modified"
                        }
                }
            }
        }
    }
    val pspFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { inspectPsp(it) }
    val pspTree =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            if (it != null)inspectPsp(listOf(it), true)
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
        psp = null
        dlc = null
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
        if (step == 2 && dlc != null) {
            session.close()
            dlc = null
            step = 0
            return
        }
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
    val need = (if (selected != null && original != null) selected.needed(original) else 0L) + (psp?.bytes ?: 0)
    val compatible =
        psp?.let { plan ->
            (
                selected?.format != "PSP" || (
                    plan.ready
                )
            ) &&
                plan.namesReady && !plan.needsSaveChoice &&
                (previous == null || plan.replaceApproved) &&
                (plan.copyGroup.isEmpty() || plan.copyGroup.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")))
        } ?: true
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = com.swordfish.lemuroid.app.mobile.feature.main.compactProductHeight()
        val wide = maxWidth >= 680.dp
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
        ) {
            InstallHeader("CARTPATCH", listOf("Game", "Patch", "Review"), step, backLabel, home, busy)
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
                                if (step > 1 && dlc == null) {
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
                    if (!busy && step in 1..3) {
                        com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                            when {
                                failed -> "guide_17"
                                step == 3 -> "guide_8"
                                step == 2 -> "guide_9"
                                else -> "guide_7"
                            },
                            "Installation and recovery help",
                        )
                    }
                    if (failed && !busy && status.isNotBlank()) {
                        inspectionFailure?.let { detail ->
                            TextButton(onClick = {
                                val report =
                                    SupportReport.create(
                                        "cartpatch",
                                        "Application problem",
                                        detail,
                                        system = "psp",
                                    )
                                context.startActivity(SupportActivity.intent(context, report))
                            }) {
                                Text(
                                    "Review PSP support report · ${com.swordfish.lemuroid.BuildConfig.VERSION_CODE}",
                                )
                            }
                        }
                    }
                    if (!wide && step in 1..3) summary()
                    when (step) {
                        0 -> {
                            Text("Modified cartridges", style = type.headlineSmall)
                            Text(
                                "Create an offline copy from Xdelta, IPS, BPS or UPS. ZIP and 7z packages welcome.",
                            )
                            Text("PSP editions also support textures, DLC, cheat settings and native saves.")
                            val installed = remember(games, done) { games.filter(editions::owns) }
                            if (contentId != null && installed.none { it.cartridgeId == contentId }) {
                                Text("This edition is unavailable. Check storage before managing DLC.")
                            }
                            Text("Installed · ${installed.size}", style = type.titleMedium)
                            installed.sortedByDescending { it.cartridgeId == contentId }.forEach { game ->
                                if (game.cartridgeId == contentId) {
                                    Text(
                                        "Selected cartridge · Manage DLC or repair this edition",
                                    )
                                }
                                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceVariant) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Original(game, GameSystem.findById(game.systemId))
                                        if (game.systemId == "psp") {
                                            TextButton(enabled = !busy, onClick = {
                                                start(game)
                                                step = 0
                                                operation("Checking installed DLC") {
                                                    val file = editions.file(game)
                                                    check(file.isFile) { "Restore the image first." }
                                                    val inventory = DlcInventory.read(file.parentFile!!)
                                                    check(
                                                        inventory.receipt.isNotEmpty(),
                                                    ) { "Use a managed PSP resource edition." }
                                                    val uri = Uri.parse(game.fileUri)
                                                    val task = currentCoroutineContext()
                                                    val staged =
                                                        session.stageBase(uri, game.fileName) { count ->
                                                            task.ensureActive()
                                                            status = "Checking edition · ${count / MB} MiB"
                                                        }
                                                    inventory.checkCurrent(file.parentFile!!, staged.sha256)
                                                    source = uri
                                                    ext = file.extension
                                                    system = "psp"
                                                    info = staged
                                                    dlc = inventory
                                                    status = ""
                                                    step = 2
                                                }
                                            }) { Text("Manage DLC") }
                                            PspActions(
                                                game, editions, busy, refresh, transfer?.first == game,
                                                { value -> transfer = value?.let { game to it } },
                                                { backupImage.launch(arrayOf("*/*")) },
                                                { block ->
                                                    operation("Changing PSP resources", true) {
                                                        block()
                                                        status = "PSP resource setting saved"
                                                    }
                                                },
                                                {
                                                    val row = database.gameDao().selectById(game.id)
                                                    row?.fileUri == game.fileUri
                                                },
                                                { refresh++ },
                                            )
                                        }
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
                                                if (file.extension == PspDirectory.EXT) {
                                                    PspDirectory.verify(file) { phase, n ->
                                                        task.ensureActive()
                                                        status = "$phase · ${n / MB} MiB"
                                                    }
                                                }
                                                val details =
                                                    if (game.systemId == "psp") verifyPsp(file.parentFile!!) else ""
                                                status = "Verified · ${game.displayName()}$details"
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
                                                    if (game.systemId == "psp") {
                                                        check(
                                                            !StoragePolicy(context).protected(game),
                                                        ) { "Unprotect this edition in Storage Manager first." }
                                                        val dir = editions.file(game).parentFile!!
                                                        check(
                                                            dir.canonicalFile == dir &&
                                                                dir.walkTopDown().all {
                                                                    !Files.isSymbolicLink(it.toPath())
                                                                },
                                                        )
                                                    }
                                                    val receipt = File(editions.file(game).parentFile, "psp-receipt")
                                                    if (game.systemId == "psp" && receipt.isFile) {
                                                        editions.removePsp(game)
                                                    } else {
                                                        dao.delete(listOf(game))
                                                        check(editions.file(game).parentFile!!.deleteRecursively())
                                                    }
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
                            TextButton(
                                enabled = !busy,
                                onClick = { pspFiles.launch(arrayOf("*/*")) },
                            ) { Text("PSP image or complete mod package") }
                            TextButton(enabled = !busy, onClick = { pspTree.launch(null) }) { Text("PSP game folder") }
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
                            if (system == "psp") {
                                val inventory = dlc
                                if (inventory != null) {
                                    Text("Add or repair DLC from a package, or review installed components.")
                                    OutlinedButton(enabled = !busy, onClick = {
                                        operation("Reading installed DLC") {
                                            val existing = session.installedDlc(inventory)
                                            psp = existing
                                            delta = Uri.EMPTY
                                            choices = emptyList()
                                            choose(existing.patches.single())
                                        }
                                    }) { Text("Review or remove installed DLC") }
                                } else {
                                    Text(
                                        "Choose a mod ZIP, 7z or folder. Disc contents determine the method.",
                                    )
                                }
                                TextButton(
                                    enabled = !busy,
                                    onClick = { pspTree.launch(null) },
                                ) { Text("Choose PSP folder") }
                            } else {
                                Text(
                                    "Open a ZIP, 7z or a single Xdelta, IPS, UPS or BPS file. Only patch data is used.",
                                )
                            }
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
                                    if (dlc != null) {
                                        "Review DLC"
                                    } else if (previous == null) {
                                        "Review cartridge"
                                    } else {
                                        "Update cartridge"
                                    },
                                    style = type.titleLarge,
                                )
                                if (previous != null || base != null) {
                                    Original(previous ?: base, console, original)
                                } else {
                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.CatalogueCartridgeFront(
                                        name,
                                        system,
                                        Modifier.size(92.dp, 112.dp),
                                    )
                                }
                                OutlinedTextField(
                                    name,
                                    { name = it.take(100) },
                                    Modifier.fillMaxWidth(),
                                    enabled = !busy && previous == null,
                                    singleLine = true,
                                    label = { Text("Cartridge name") },
                                )
                                psp?.let {
                                        plan ->
                                    if (plan.inventory == null) {
                                        EditionDestination(previous, name)
                                    }
                                    PspReview(plan, previous != null, selected.format != "PSP", !busy) { psp = it }
                                    if (previous != null && plan.includeSave && plan.assembledCount > 0) {
                                        Text("A separate edition keeps your current cartridge and progress.")
                                        TextButton(enabled = !busy, onClick = {
                                            previous = null
                                            name = plan.separateTitle()
                                            psp = plan.copy(replaceApproved = false)
                                        }) { Text("Install as separate cartridge") }
                                    }
                                }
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
                                        selected.format == "PSP" -> "Disc recognised. Check in game."
                                        selected.akaneia -> "Melee USA Rev 2 · CRC32 and SHA-1 verified"
                                        selected.remix != null -> "USA v1.0 verified · 8 MB Expansion Pak required"
                                        selected.sourceCrc != null -> "Source size and CRC32 verified."
                                        else -> "Revision unverified. Check the patch author's required game version."
                                    },
                                    color = if (warning != null) colors.error else colors.onSurface,
                                )
                                Text("${sizeLabel(need)} needed · ${sizeLabel(available)} free")
                                if (need > available) Text("Free up storage before installing.", color = colors.error)
                                if (previous != null && dlc == null) {
                                    Text(
                                        "Replaces this edition and keeps its existing saves.",
                                    )
                                }
                            }
                        4 ->
                            if (done != null) {
                                Text("Installation successful", style = type.headlineSmall)
                                Original(done, console)
                                Text(
                                    "Installed on Shelf. Open the game to check play and any roster changes.",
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
                    InstallProgress(status, status != "Registering cartridge" && status != "Removing edition") {
                        job?.cancel()
                    }
                } else {
                    if (step in 1..3) TextButton(onClick = { back() }) { Text("Back") }
                    val ready =
                        step != 3 ||
                            (compatible && console != null && name.isNotBlank() && warning == null && need <= available)
                    Button(modifier = Modifier.weight(1f), enabled = ready, onClick = {
                        when (step) {
                            0 -> start(null)
                            1 -> pick.launch(arrayOf("*/*"))
                            2 -> if (system == "psp")pspFiles.launch(arrayOf("*/*")) else patch.launch(arrayOf("*/*"))
                            3 ->
                                operation("Installing", true) {
                                    if (psp != null) {
                                        previous?.let {
                                            check(
                                                !StoragePolicy(context).protected(it),
                                            ) { "Unprotect this edition in Storage Manager first." }
                                        }
                                    }
                                    result =
                                        editions.publish(
                                            source!!, delta!!, ext, system, name, base, previous, session,
                                            { status = it }, checkNotNull(selected), checkNotNull(original), psp,
                                        )
                                    status = ""
                                    refresh++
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
                                if (system == "psp")"Choose PSP files or package" else "Choose patch or package",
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

@Composable
private fun PspActions(
    game: Game,
    editions: Editions,
    busy: Boolean,
    refresh: Int,
    confirming: Boolean,
    request: (Boolean?) -> Unit,
    choose: () -> Unit,
    change: (suspend () -> Unit) -> Unit,
    isCurrent: suspend () -> Boolean,
    changed: () -> Unit,
) {
    var cheats by remember(game, refresh) { mutableStateOf(false) }
    var offloaded by remember(game, refresh) { mutableStateOf(false) }
    var manifest by remember(
        game,
        refresh,
    ) { mutableStateOf<Pair<Boolean, String>?>(null) }
    LaunchedEffect(game, refresh) {
        manifest =
            withContext(Dispatchers.IO) {
                val dir = editions.file(game).parentFile!!
                cheats = File(dir, "psp-cheats-enabled").isFile
                offloaded = File(dir, "psp-offloaded").isFile && !editions.file(game).exists()
                val receipt = File(dir, "psp-receipt")
                if (!receipt.isFile) {
                    null
                } else {
                    !File(dir, "psp-disabled").exists() to
                        receipt.useLines { lines ->
                            lines.drop(3).map {
                                it.substringAfter(" ").substringAfter(" ").substringBefore("/")
                            }.groupingBy { it }.eachCount().entries.joinToString { "${it.key} · ${it.value}" }
                        }
                }
            }
    }
    manifest?.let { (active, summary) ->
        Text(summary.ifBlank { "PSP edition" })
        TextureManager(game, editions, busy || !active, refresh, change, isCurrent)
        if (summary.contains("Cheats ·")) {
            TextButton(enabled = !busy && active, onClick = {
                change {
                    check(isCurrent())
                    val flag = File(editions.file(game).parentFile, "psp-cheats-enabled")
                    check(if (cheats)flag.delete() else flag.createNewFile())
                    changed()
                }
            }) { Text(if (cheats)"Disable edition cheats" else "Enable edition cheats · next launch") }
        }
        if (game.fileName.endsWith(".pspdir")) {
            Text("Folder cartridge · Keep the source package for recovery. Image offload is unavailable.")
        } else if (confirming) {
            Text(
                if (offloaded) {
                    "Restore the exact image you kept."
                } else {
                    "Offload for all players. Keep a separate identical image to restore. Saves and add-ons stay."
                },
            )
            TextButton(enabled = !busy, onClick = {
                choose()
            }) {
                Text(
                    if (offloaded)"Select recovery image" else "Verify copy and offload",
                )
            }
            TextButton(onClick = { request(null) }) { Text("Cancel") }
        } else {
            TextButton(enabled = !busy, onClick = {
                request(offloaded)
            }) {
                Text(
                    if (offloaded)"Restore PSP image" else "Offload PSP image…",
                )
            }
        }
        TextButton(enabled = !busy, onClick = {
            change {
                val dir = editions.file(game).parentFile!!
                check(
                    isCurrent() && File(dir, "psp-receipt").isFile,
                )
                val flag = File(dir, "psp-disabled")
                check(if (active)flag.createNewFile() else flag.delete())
                changed()
            }
        }) {
            Text(
                if (active)"Disable textures and DLC" else "Enable textures and DLC",
            )
        }
    }
}

@Composable
internal fun InstallHeader(
    title: String,
    labels: List<String>,
    step: Int,
    backLabel: String,
    back: () -> Unit,
    busy: Boolean,
    cancel: (() -> Unit)? = null,
) {
    val compact = com.swordfish.lemuroid.app.mobile.feature.main.compactProductHeight()
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = back, enabled = !busy) { Text(backLabel) }
        val detail = if (compact && step in 1..3)" · $step/3 · " + labels[step - 1] else ""
        Text(title + detail, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = palette.primary)
        if (busy && cancel != null)TextButton(onClick = cancel) { Text("Cancel") }
    }
    if (!compact && step in 1..3) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEachIndexed { i, label ->
                Surface(
                    Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium,
                    color = if (step == i + 1)palette.primary else palette.surfaceVariant,
                ) {
                    Text("${i + 1}  $label", Modifier.padding(10.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (busy)LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
internal fun androidx.compose.foundation.layout.RowScope.InstallProgress(
    status: String,
    cancellable: Boolean,
    cancel: () -> Unit,
) {
    OutlinedButton(onClick = cancel, enabled = cancellable) { Text("Cancel") }
    Text(status, Modifier.weight(1f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
private fun EditionDestination(
    previous: Game?,
    title: String,
) {
    val context = LocalContext.current
    val identity = ProfileRuntimeResolver.activeIdentity(context)
    Text("Player · ${identity.displayName}   Edition · $title")
    val progress by androidx.compose.runtime.produceState("Checking progress…", previous, identity.profileId) {
        value =
            when {
                identity !is ProfileRuntimeResolver.ActiveIdentity.LegacyOwner ->
                    "Check player compatibility first. Progress is separate for each supported player."
                previous == null -> "New cartridge. Included saves apply only on an empty Memory Stick."
                else ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            requireNotNull(PspEdition.installation(context, previous))
                            val storage = requireNotNull(context.getExternalFilesDir(null))
                            val owner = File(storage, "saves/engines/${PspSavedataAdapter.ENGINE_ID}")
                            val root = PspEdition.stick(context, previous, owner)
                            editionProgress(PspSavedataAdapter.savedataRoot(root), File(root, "initial-progress"))
                        }.getOrDefault("Cannot verify existing progress. Check storage before continuing.")
                    }
            }
    }
    Text(progress)
}
