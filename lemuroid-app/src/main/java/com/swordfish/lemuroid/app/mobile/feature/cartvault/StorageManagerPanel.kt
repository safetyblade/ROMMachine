package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.cartvault.ByteFormat
import com.swordfish.lemuroid.app.shared.filemanager.StorageManagementSnapshot
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.DropdownMenu
import com.swordfish.lemuroid.app.shared.library.LibraryHealth
import com.swordfish.lemuroid.app.shared.library.removeOrphan
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.cache.RomCachePruner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
private fun StorageChoice(
    value: String,
    options: List<String>,
    choose: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$value ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    open = false
                    choose(option)
                })
            }
        }
    }
}

private fun size(bytes: Long) = ByteFormat.format(bytes)

private fun date(ms: Long?) = ms?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } ?: "Unknown"

@Composable
internal fun StorageOverview(
    snapshot: StorageManagementSnapshot,
    volumes: List<StorageVolume>,
    reserve: Long,
    warn: Boolean,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val total = snapshot.totalDeviceBytes
            val free = snapshot.freeDeviceBytes
            Text("Internal storage", style = MaterialTheme.typography.titleMedium)
            if (total > 0) {
                val used = (total - free).coerceIn(0L, total)
                val managed = (snapshot.totalManagedBytes - snapshot.separateManagedBytes).coerceIn(0L, used)
                val colors = MaterialTheme.colorScheme
                Text("${size(free)} free of ${size(total)}", style = MaterialTheme.typography.headlineSmall)
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    drawRect(colors.surfaceVariant)
                    drawRect(colors.secondary, size = size.copy(width = size.width * used / total))
                    drawRect(colors.primary, size = size.copy(width = size.width * managed / total))
                }
                Text("CARTDECK · ${size(managed)}    Other usage · ${size(used - managed)}")
                if (warn && free < reserve) {
                    Text(
                        "Below your installation reserve",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                Text("Capacity unavailable")
            }
            volumes.forEach { Text("${it.name} · ${size(it.available)} free of ${size(it.total)}") }
            Text("CARTDECK files · ${size(snapshot.totalManagedBytes)}", style = MaterialTheme.typography.titleMedium)
            Text("Estimated cleanup · ${size(snapshot.totalReclaimableBytes)}")
            Text(
                "Linked media already uses space on its drive. It adds no capacity.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun StorageManagerPanel(
    snapshot: StorageManagementSnapshot,
    games: List<Game>,
    db: RetrogradeDatabase,
    lifecycle: StorageLifecycle?,
    initial: String?,
    authorise: suspend() -> Boolean,
    revision: Int,
    refresh: () -> Unit,
    browser: (() -> Unit)?,
    visibility: VaultVisibility? = null,
    measured: Boolean = true,
    fixedViewport: Boolean = false,
    startHealth: Boolean = false,
    scan: (() -> Unit)? = null,
    choose: (() -> Unit)? = null,
    tools: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val policy = remember { StoragePolicy(context) }
    val celebration = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalStudioClock.current
    val prefs = policy.prefs
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var notice by rememberSaveable {
        mutableStateOf(prefs.getString("lastStorageOutcome", null).orEmpty())
    }
    var section by rememberSaveable {
        mutableStateOf(
            if (startHealth) {
                "Library health"
            } else if (initial == null) {
                "Overview"
            } else {
                "Installed library"
            },
        )
    }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(InventoryFilter.ALL) }
    var filter by rememberSaveable { mutableStateOf("") }
    var console by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(StorageOrder.LARGE) }
    var days by rememberSaveable { mutableStateOf(0) }
    var limit by rememberSaveable { mutableStateOf(16) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var detail by rememberSaveable { mutableStateOf(initial) }
    val generation = remember(revision, games, snapshot.titleBytes, measured) { Any() }
    var pending by remember(generation) { mutableStateOf<Pair<StorageAction, List<StorageGame>>?>(null) }
    var current by remember(generation) { mutableStateOf(false) }
    val activeGeneration by rememberUpdatedState(generation)
    var origin by rememberSaveable { mutableStateOf("Installed library") }

    fun leaveDetail() {
        detail = null
        section = origin
    }
    BackHandler(enabled = detail != null || section != "Overview" || job != null) {
        if (job != null) {
            notice = "Finish or cancel this operation first."
        } else if (detail != null) {
            leaveDetail()
        } else {
            section = "Overview"
        }
    }
    var trim by remember(generation) { mutableStateOf(false) }
    val result by produceState<Result<Pair<List<StorageVolume>, List<StorageGame>>>?>(
        null,
        generation,
    ) {
        if (!measured) return@produceState
        value =
            withContext(Dispatchers.IO) {
                runCatching { storageVolumes(context) to storageLibrary(context, db, games, snapshot.titleBytes) }
            }
        current = true
    }
    var lastGood by remember { mutableStateOf<Pair<List<StorageVolume>, List<StorageGame>>?>(null) }
    androidx.compose.runtime.LaunchedEffect(result) { result?.getOrNull()?.let { lastGood = it } }
    val data = result?.getOrNull() ?: lastGood
    val ready = current && measured && result?.isSuccess == true
    val targets by produceState(emptyList<InstallVolume>(), revision) {
        value = withContext(Dispatchers.IO) { installVolumes(context) }
    }
    val rows = data?.second.orEmpty()
    val retained by produceState(emptyList<InstallerCopy>(), revision) {
        value = withContext(Dispatchers.IO) { RetainedInstallers(policy).list() }
    }
    val scratch by produceState(emptyMap<java.io.File, Long>(), revision) {
        value = withContext(Dispatchers.IO) { ManagedArchive.abandoned(context).associateWith { it.length() } }
    }
    var discardScratch by remember(generation) { mutableStateOf(false) }
    var duplicate by remember(generation) { mutableStateOf<InstallerCopy?>(null) }
    val cache = prefs.getInt("cache", 512)
    val age = prefs.getInt("days", 90)
    val warn = prefs.getBoolean("warn", true)

    fun execute(
        protected: Boolean = true,
        block: suspend() -> Unit,
    ) {
        if (job != null || !ready || generation !== activeGeneration) return
        job =
            scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    if (protected) {
                        check(authorise()) { "Manager approval required. No files changed." }
                    } else {
                        com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess.requireOwner(context)
                    }
                    check(generation === activeGeneration) { "Storage changed. Review the refreshed list." }
                    withContext(Dispatchers.IO) { block() }
                } catch (
                    e: CancellationException,
                ) {
                    notice = "Stopped. Review completed items before retrying."
                } catch (
                    e: Exception,
                ) {
                    notice = (e as? IllegalStateException)?.message ?: "Reconnect storage and retry."
                } finally {
                    current = false
                    job = null
                    refresh()
                }
            }.also { it.start() }
    }

    fun setting(
        key: String,
        value: Int,
    ) = execute(protected = false) {
        check(prefs.edit().putInt(key, value).commit())
        notice = "Policy saved"
    }

    fun toggle(key: String) =
        execute(protected = key != "warn") {
            check(prefs.edit().putBoolean(key, !prefs.getBoolean(key, key=="warn")).commit())
            notice = "Storage preferences updated"
        }

    fun perform(
        action: StorageAction,
        batch: List<StorageGame>,
        uri: Uri? = null,
    ) = execute(protected = action != StorageAction.DETACH) {
        var count = 0
        var error = ""
        var recovered = 0L
        var measuredSpace = false
        var unknown = false
        val completed = mutableSetOf<String>()
        for ((i, item) in batch.withIndex()) {
            try {
                currentCoroutineContext().ensureActive()
                val prefix = "${i + 1}/${batch.size} · ${item.game.displayName()}"
                notice = prefix
                val service = requireNotNull(lifecycle)
                val path = Uri.parse(item.game.fileUri)
                val volume =
                    if (path.scheme == "file") {
                        path.path?.let { java.io.File(it).parentFile?.parentFile }
                    } else if (item.origin == StorageOrigin.VITA || item.origin == StorageOrigin.RII) {
                        context.filesDir
                    } else {
                        null
                    }
                val before = volume?.usableSpace
                when (action) {
                    StorageAction.DELETE_SOURCE, StorageAction.UNINSTALL, StorageAction.DETACH ->
                        service.removeOne(item, action)
                    else -> service.run(item.game, action, uri) { notice = "$prefix · $it" }
                }
                if (action !in setOf(StorageAction.DETACH, StorageAction.RESTORE, StorageAction.LINK)) {
                    val after = volume?.usableSpace
                    if (before != null && after != null && before > 0 && after >= before && item.ready) {
                        measuredSpace = true
                        recovered += (after - before).coerceAtMost(item.bytes)
                    } else {
                        unknown = true
                    }
                }
                completed += item.game.cartridgeId
                count++
            } catch (
                e: CancellationException,
            ) {
                throw e
            } catch (
                e: Exception,
            ) {
                error = " · ${item.game.displayName()} · " +
                    ((e as? IllegalStateException)?.message ?: "Check archive, permission and free space.")
            }
        }
        val outcome =
            when {
                count == 0 -> ""
                action == StorageAction.DETACH -> " · Original files and saves kept"
                action == StorageAction.LINK || action == StorageAction.RESTORE -> " · Saves kept"
                else -> {
                    val amount = if (measuredSpace) " · Measured free-space gain ${size(recovered)}" else ""
                    val missing = if (unknown) " · Some storage changes could not be measured" else ""
                    " · Saves kept$amount$missing"
                }
            }
        val summary = "${action.label} · $count of ${batch.size} completed$outcome"
        // Retain only aggregate counts. Never persist titles, locations or provider errors here.
        val history = listOf(summary) + prefs.getString("activity", "").orEmpty().lines().filter { it.isNotEmpty() }
        prefs.edit().putString(
            "lastStorageOutcome",
            summary,
        ).putString("activity", history.take(5).joinToString("\n")).apply()
        notice = summary + error
        if (count > 0 && count == batch.size && action in
            setOf(
                StorageAction.REMOVE, StorageAction.UNINSTALL, StorageAction.DELETE_SOURCE, StorageAction.OFFLOAD,
            )
        ) {
            withContext(Dispatchers.Main) {
                celebration?.signal(com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent.CLEAN)
            }
        }
        selected = selected - completed
        if (action != StorageAction.RESTORE && action != StorageAction.LINK && action != StorageAction.OFFLOAD) {
            if (detail?.let { it in completed } == true) detail = null
        }
    }
    var picking by remember(generation) { mutableStateOf<StorageGame?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val item = picking
            picking = null
            if (uri != null && item != null && item in rows && ready) {
                perform(
                    if (item.offline || item.missingFolder) StorageAction.RESTORE else StorageAction.LINK,
                    listOf(item),
                    uri,
                )
            }
        }
    if (!current && measured) {
        Text("Updating storage…")
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (job != null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel operation") }
    }
    val batch = rows.filter { it.game.cartridgeId in selected }
    val selecting = batch.isNotEmpty() && section == "Installed library" && detail == null
    if (selecting) {
        SelectionBar(batch, ready && job == null, { selected = emptySet() }) { pending = it to batch }
    }
    val listScroll = rememberScrollState()
    val otherScroll = androidx.compose.runtime.key(section, detail) { rememberScrollState() }
    val scroll = if (section == "Installed library" && detail == null) listScroll else otherScroll
    Column(
        Modifier.fillMaxWidth().then(if (fixedViewport) Modifier.verticalScroll(scroll) else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StorageChoice(
                section,
                listOf("Overview", "Installed library", "Cleanup", "Library health", "Policies", "Files and recovery"),
            ) {
                section = it
                detail = null
                selected = emptySet()
            }
            TextButton(onClick = refresh, enabled = job == null && current) { Text("Refresh") }
        }
        if (notice.isNotBlank()) {
            Text(notice)
            if (job == null) {
                TextButton(onClick = {
                    notice = ""
                    prefs.edit().remove("lastStorageOutcome").apply()
                }) { Text("Dismiss result") }
            }
        }
        if (data != null && result?.isFailure == true) {
            Text(
                "Previous measurements only. Check folder access and refresh.",
            )
        }
        if (data == null) {
            Text(
                when (result?.exceptionOrNull()) {
                    null -> "Reading games…"
                    is SecurityException -> "Restore storage access in Game Library and refresh."
                    is java.io.IOException -> "Storage read failed. Check the volume and refresh."
                    is android.database.sqlite.SQLiteException -> "Library busy or unavailable. Retry."
                    else -> "Inventory could not be completed. Refresh to retry. No files were removed."
                },
            )
            return@Column
        }
        val systems = rows.map { it.game.systemId }.distinct().sorted()
        val now = System.currentTimeMillis()
        when (section) {
            "Overview" -> {
                StorageOverview(snapshot, data.first, policy.reserve, warn)
                val linked = rows.filter { it.origin == StorageOrigin.LINK }
                Text("${rows.size} cartridges · ${rows.count { it.available }} available · ${linked.size} linked")
                Text("Known linked media · ${size(mediaBytes(linked))} · shared files counted once")
                SystemToolRow("Library health", LibraryHealth.latest(context)) { section = "Library health" }
                val affected = rows.filter { it.recovery != null }
                if (affected.isNotEmpty()) {
                    VaultSection("Installation recovery · ${affected.size}")
                    affected.take(5).forEach { row ->
                        SystemToolRow(row.game.title, requireNotNull(row.recovery)) {
                            section = "Installed library"
                            detail = row.game.cartridgeId
                        }
                    }
                    OutlinedButton(onClick = refresh, enabled = job == null) { Text("Recheck original storage") }
                }
                Button(onClick = {
                    section = "Installed library"
                }, modifier = Modifier.fillMaxWidth()) { Text("Installed library · ${rows.size} cartridges") }
                SystemToolRow("Cleanup", "Review large games and reusable cache") { section = "Cleanup" }
                VaultSection("By console · indexed media")
                val unique =
                    remember(rows) {
                        rows.flatMap {
                                row ->
                            row.files.map { Triple(storageIdentity(it.key), it.value, row.game.systemId) }
                        }.groupBy { it.first }
                    }
                unique.values.groupBy {
                        list ->
                    list.map { it.third }.distinct().singleOrNull() ?: "Shared"
                }.toSortedMap().forEach { (system, entries) ->
                    val bytes = entries.map { it.first().second }
                    TextButton(onClick = {
                        detail = null
                        kind = InventoryFilter.ALL
                        filter = ""
                        days = 0
                        limit = 16
                        console = if (system == "Shared") "" else system
                        section = "Installed library"
                    }) {
                        Text(
                            consoleTitle(context, system) + " · " +
                                (if (bytes.all { it == null }) "—" else size(bytes.filterNotNull().sum())) +
                                if (null in bytes) " · some sizes unknown" else "",
                        )
                    }
                }
                val history = prefs.getString("activity", "").orEmpty()
                if (history.isNotBlank()) {
                    VaultSection("Recent activity")
                    Text(history, style = MaterialTheme.typography.bodyMedium)
                }
                VaultSection("Managed files by category")
                snapshot.categories.filter { it.bytes > 0 }.forEach {
                    Text(it.category.title + " · " + size(it.bytes))
                }
                SystemToolRow(
                    "Files and recovery",
                    "File Manager, SafeSave and console tools",
                ) { section = "Files and recovery" }
            }
            // Aggregate history excludes file names and paths.
            "Library health" ->
                HealthReview(db, rows, ready && job == null, scan, choose, { row ->
                    origin = section
                    section = "Installed library"
                    detail = row.game.cartridgeId
                }) { plan ->
                    execute {
                        removeOrphan(context, db, plan)
                        notice = "Descriptor removed. Refresh the library to update health. Saves kept."
                    }
                }
            "Files and recovery" -> tools()
            "Policies" -> {
                VaultSection("New archive installations")
                OutlinedButton(onClick = { toggle("retain") }) {
                    Text(
                        if (prefs.getBoolean(
                                "retain",
                                false,
                            )
                        ) {
                            "Keep private installer copy · On"
                        } else {
                            "Keep private installer copy · Off"
                        },
                    )
                }
                Text("Keep one recovery copy internally per archive. Turning this off affects future installs only.")
                Text(
                    "Internal by default. Keep selected removable storage connected.",
                )
                systems.forEach { system ->
                    val key = "location.$system"
                    val current = targets.firstOrNull { it.key == prefs.getString(key, "internal") }
                    if (targets.size > 1 || current == null) {
                        StorageChoice(
                            system.uppercase() + " · " + (current?.name ?: "Reconnect storage"),
                            targets.map { it.name },
                        ) { name ->
                            execute {
                                check(prefs.edit().putString(key, targets.single { it.name == name }.key).commit())
                                notice = "Future installation location saved"
                            }
                        }
                    }
                }
                Text("Original archives stay in place. Installed games and saves are never removed automatically.")
                StorageChoice(
                    "Reserve · ${policy.reserve shr 20} MiB",
                    listOf("64", "256", "512", "1024", "2048", "4096"),
                ) {
                    setting("reserve", it.toInt())
                }
                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp("guide_15", "Free space safely")
                StorageChoice("ROM cache · $cache MiB", listOf("0", "256", "512", "1024", "2048", "4096")) {
                    setting("cache", it.toInt())
                }
                StorageChoice("Inactive · $age days", listOf("30", "60", "90", "180")) { setting("days", it.toInt()) }
                OutlinedButton(
                    onClick = { toggle("warn") },
                ) { Text("Low storage warning · " + if (warn) "On" else "Off") }
                Text(
                    "Confirm cleanup to apply cache limits. Protect games and folders in Installed library.",
                )
                VaultSection("Protect by console")
                systems.forEach {
                        sys ->
                    OutlinedButton(onClick = {
                        toggle("system.$sys")
                    }) {
                        Text(
                            sys.uppercase() +
                                if (prefs.getBoolean("system.$sys", false)) " · Protected" else " · Protect",
                        )
                    }
                }
            }
            "Cleanup" -> {
                VaultSection("Review your games")
                listOf(
                    InventoryFilter.LARGE,
                    InventoryFilter.NEVER,
                    InventoryFilter.LOST,
                    InventoryFilter.ALL,
                ).forEach {
                        choice ->
                    val found =
                        rows.filter {
                            choice.matches(it) && (choice != InventoryFilter.ALL || it.inactive(age, now))
                        }
                    if (found.isNotEmpty()) {
                        SystemToolRow(
                            if (choice == InventoryFilter.ALL) "Inactive for $age days" else choice.title,
                            "${found.size} cartridges · ${size(mediaBytes(found))} known · inspect before removing",
                        ) {
                            kind = choice
                            days = if (choice == InventoryFilter.ALL) age else 0
                            filter = ""
                            console = ""
                            section = "Installed library"
                        }
                    }
                }
                val inactive = rows.filter { it.inactive(age, now) && it.removable }.sortedByDescending { it.bytes }
                VaultSection("Inactive for $age days")
                Text(
                    "Up to ${size(
                        inactive.sumOf{it.recoverable},
                    )} after archive verification. Keep original archives for recovery.",
                )
                inactive.take(8).forEach {
                        item ->
                    SystemToolRow(item.game.displayName(), size(item.bytes) + " · Review installation") {
                        detail = item.game.cartridgeId
                        section = "Installed library"
                    }
                }
                if (inactive.isEmpty()) Text("No eligible inactive installations.")
                val staged = snapshot.categories.first { it.category.name == "STAGED_ROM_COPIES" }.reclaimableBytes
                if (scratch.isNotEmpty()) {
                    SystemToolRow("Abandoned archive staging", size(scratch.values.sum()) + " · Older than one day") {
                        discardScratch = true
                    }
                }
                if (retained.isNotEmpty()) {
                    VaultSection("Retained installers")
                    Text("Only duplicate copies with an identical readable original can be removed.")
                    retained.forEach { copy ->
                        val names = games.filter { it.cartridgeId in copy.ids }.joinToString { it.displayName() }
                        SystemToolRow(
                            names.ifBlank { "Retained installation" },
                            size(copy.bytes) + " · Verify duplicate",
                        ) { duplicate = copy }
                    }
                }
                VaultSection("Regenerable ROM copies · ${size(staged)}")
                Text("Keep up to $cache MiB. Games may need to unpack again.")
                OutlinedButton(
                    enabled = staged > (cache.toLong() shl 20),
                    onClick = { trim = true },
                ) { Text("Trim staged copies") }
                SystemToolRow("Inspect files", "Review shared data, temporary files and retained packages") {
                    section = "Files and recovery"
                }
            }
            else -> {
                val item = rows.find { it.game.cartridgeId == detail }
                if (item != null) {
                    val game = item.game
                    val id = game.cartridgeId
                    val mark = if (item.reviewed) "Clear review" else "Mark as reviewed"
                    OutlinedButton(enabled = ready && job == null, onClick = {
                        execute(protected = false) {
                            val store = context.getSharedPreferences("storage-reviews", 0)
                            val update = store.edit()
                            if (item.reviewed) update.remove(id) else update.putString(id, item.evidence)
                            check(update.commit())
                            notice = "Review updated. File access and protection unchanged."
                        }
                    }) { Text(mark) }
                    TextButton(onClick = { leaveDetail() }) { Text("‹ $origin") }
                    StorageGameCard(item, null, { detail = null }) { }
                    item.recovery?.let {
                        Text(it)
                        OutlinedButton(onClick = refresh, enabled = job == null) { Text("Recheck original storage") }
                    }
                    Text("Installation date · " + date(item.installed))
                    if (item.managed) {
                        Text("Recovery archive · " + (item.source ?: "No linked archive"))
                        Text("Potential offload · " + size(item.recoverable))
                    }
                    val keys =
                        listOf(
                            "protect.$id" to "game",
                            policy.folderKey(game) to "folder",
                        )
                    keys.forEach {
                            (key, label) ->
                        OutlinedButton(onClick = {
                            toggle(key)
                        }) { Text((if (prefs.getBoolean(key, false)) "Unprotect " else "Protect ") + label) }
                    }
                    if (lifecycle != null) {
                        StorageRemovalControls(
                            item,
                            visibility,
                            ready && job == null,
                            { action -> pending = action to listOf(item) },
                            { block -> execute(protected = false) { notice = block() } },
                        )
                    }
                    if (item.health != MediaHealth.CONFLICT && item.managed && lifecycle != null &&
                        (item.recovery == null || item.missingFolder)
                    ) {
                        OutlinedButton(onClick = {
                            picking = item
                            picker.launch(arrayOf("*/*"))
                        }) {
                            Text(
                                if (item.offline || item.missingFolder) {
                                    "Reinstall from archive…"
                                } else {
                                    "Connect original archive"
                                },
                            )
                        }
                        if (item.offline || item.removable) {
                            for (action in if (item.offline) {
                                listOf(
                                    StorageAction.RESTORE,
                                )
                            } else {
                                listOf(StorageAction.OFFLOAD, StorageAction.REMOVE)
                            }) {
                                Button(
                                    enabled =
                                        ready && job == null && (action == StorageAction.REMOVE || item.source != null),
                                    onClick = {
                                        pending = action to listOf(item)
                                    },
                                ) { Text(action.label) }
                            }
                        } else {
                            Text("Check protection, shared files or missing media before removal.")
                        }
                    } else if (item.origin == StorageOrigin.OTHER) {
                        Text("Manage the installation through its console tools.")
                    }
                    if (browser != null && game.fileUri.startsWith("content://") && !item.protected) {
                        SystemToolRow(
                            "Inspect or relocate",
                            "Select a matching single file in Storage Browser, then verify relocation.",
                            browser,
                        )
                    }
                    VaultSection("Files")
                    item.files.forEach {
                            (path, length) ->
                        Text(
                            fileLabel(path) + " · " +
                                (length?.let(::size) ?: "Unavailable"),
                        )
                    }
                } else {
                    OutlinedTextField(filter, {
                        filter = it
                        limit = 16
                    }, label = {
                        Text(
                            "Search games or consoles",
                        )
                    }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val systemFilter = if (console.isEmpty()) "All consoles" else consoleTitle(context, console)
                    val activityFilter = if (days == 0) "Any activity" else "Inactive · $days days"
                    OutlinedButton(onClick = { showFilters = !showFilters }) {
                        val action = if (showFilters) "Hide filters" else "Filters and sort"
                        Text("$action · $systemFilter · ${order.label} · $activityFilter · ${kind.title}")
                    }
                    if (showFilters) {
                        StorageChoice(
                            if (console.isEmpty()) "All consoles" else consoleTitle(context, console),
                            listOf("All consoles") + systems.map { consoleTitle(context, it) },
                        ) { label ->
                            console = systems.firstOrNull { consoleTitle(context, it) == label }.orEmpty()
                            limit = 16
                        }
                        StorageChoice(
                            order.label,
                            StorageOrder.entries.map {
                                it.label
                            },
                        ) { label -> order = StorageOrder.entries.first { it.label == label } }
                        StorageChoice(
                            if (days == 0) "Any activity" else "Inactive · $days days",
                            listOf("Any activity", "30", "60", "90", "180"),
                        ) {
                            days = it.toIntOrNull() ?: 0
                        }
                        StorageChoice(kind.title, InventoryFilter.entries.map { it.title }) { title ->
                            kind = InventoryFilter.entries.first { it.title == title }
                            limit = 16
                        }
                    }
                    val visible =
                        remember(
                            rows,
                            filter,
                            console,
                            order,
                            days,
                            kind,
                        ) { storageResults(rows, filter, console, order, days, now, kind) }
                    if (visible.isEmpty()) Text("No cartridges match these filters.")
                    visible.take(limit).forEach { row ->
                        val id = row.game.cartridgeId
                        val selectable = !row.protected && row.health != MediaHealth.CONFLICT && lifecycle != null
                        StorageGameCard(row, if (selectable) id in selected else null, {
                            origin = section
                            detail = id
                        }) { selected = if (it) selected + id else selected - id }
                    }
                    if (limit < visible.size) OutlinedButton(onClick = { limit += 16 }) { Text("Show more") }
                }
            }
        }
    }
    if (discardScratch) {
        AlertDialog(
            onDismissRequest = { discardScratch = false },
            title = { Text("Remove interrupted staging files?") },
            text = {
                Text(
                    "Restart inspection from your original archive.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    discardScratch = false
                    execute {
                        check(
                            GameProcessLock.withIdleAccess(context) {
                                var freed = 0L
                                for (file in ManagedArchive.abandoned(context)) {
                                    val bytes = scratch[file] ?: continue
                                    if (file.length() == bytes && file.delete())freed += bytes
                                }
                                notice = "Recovered " + size(freed)
                            },
                        ) { "Close gameplay first." }
                    }
                }) { Text("Remove copies") }
            },
            dismissButton = { TextButton(onClick = { discardScratch = false }) { Text("Cancel") } },
        )
    }
    duplicate?.let { copy ->
        AlertDialog(
            onDismissRequest = { duplicate = null },
            title = { Text("Remove duplicate installer?") },
            text = {
                Text(
                    "After verification, free " + size(copy.bytes) + ". Keep the original archive to reinstall.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    duplicate = null
                    execute {
                        RetainedInstallers(policy).removeDuplicate(copy, db)
                        notice = "Removed verified duplicate"
                    }
                }) { Text("Verify and remove") }
            },
            dismissButton = { TextButton(onClick = { duplicate = null }) { Text("Cancel") } },
        )
    }
    pending?.let { (action, batch) ->
        AlertDialog(onDismissRequest = {
            pending = null
        }, title = { Text(action.label) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                batch.forEach { row ->
                    Text(row.game.displayName(), style = MaterialTheme.typography.titleMedium)
                    if (action == StorageAction.DELETE_SOURCE) {
                        row.files.forEach { (path, bytes) ->
                            Text(fileLabel(path) + " · " + (bytes?.let(::size) ?: "Check folder"))
                        }
                    }
                }
                Text("Estimated recovery · " + size(recoveryEstimate(batch, action)))
                Text("Applies to all players. Saves, settings and history stay. Keep original media for reinstall.")
                Text(
                    when (action) {
                        StorageAction.DETACH -> "Remove for all players. Keep files and saves. Restore in Game Library."
                        StorageAction.DELETE_SOURCE ->
                            "Permanently delete the source including its archive or verified tracks. Keep saves."
                        StorageAction.UNINSTALL -> "Uninstall for all players. Keep original games and saves."
                        StorageAction.REMOVE -> "Remove games for all players. Keep saves and source archives."
                        StorageAction.OFFLOAD ->
                            "Remove game files for all players. Keep archives to restore. Saves and Shelf entries stay."
                        else -> "Reinstall from the linked archive. Leave saves in place."
                    },
                )
            }
        }, confirmButton = {
            Button(enabled = ready && job == null && batch.all { it in rows }, onClick = {
                pending = null
                perform(action, batch)
            }) { Text(action.label) }
        }, dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } })
    }
    if (trim) {
        AlertDialog(onDismissRequest = {
            trim = false
        }, title = {
            Text("Remove regenerable copies?")
        }, text = { Text("Older copies are removed first. Keep original game files.") }, confirmButton = {
            Button(onClick = {
                trim = false
                execute {
                    check(
                        GameProcessLock.withIdleAccess(context) {
                            val outcome =
                                RomCachePruner.prune(
                                    context.cacheDir,
                                    context.filesDir,
                                    cache.toLong() shl 20,
                                )
                            notice = "Recovered " +
                                size((outcome.beforeBytes - outcome.remainingBytes).coerceAtLeast(0))
                        },
                    ) { "Close gameplay first." }
                }
            }) { Text("Trim cache") }
        }, dismissButton = { TextButton(onClick = { trim = false }) { Text("Cancel") } })
    }
}

@Composable
internal fun StorageGameCard(
    row: StorageGame,
    selected: Boolean?,
    open: () -> Unit = {},
    select: (Boolean) -> Unit,
) {
    val game = row.game
    Card(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selected != null) Checkbox(checked = selected, onCheckedChange = select)
            com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront(
                game,
                Modifier.size(62.dp, 76.dp),
                showWordmark = false,
            )
            Column(Modifier.weight(1f)) {
                Text(game.displayName(), style = MaterialTheme.typography.titleMedium)
                val status =
                    row.origin.status + " · " + row.health.label + if (row.reviewed) " · Reviewed" else ""
                Text(
                    consoleTitle(LocalContext.current, game.systemId) + " · " + status +
                        if (row.ready) " · " + size(row.bytes) else "",
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    row.location + (if (game.isFavorite) " · Favourite" else "") +
                        (if (row.protected) " · Protected" else "") +
                        (if (row.shared) " · Shared" else ""),
                )
                Text(
                    "Last played · " + (
                        row.played?.let {
                            date(it)
                        } ?: "No activity"
                    ) + " · ${row.duration / 60000} min",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun StorageRemovalControls(
    item: StorageGame,
    visibility: VaultVisibility?,
    enabled: Boolean,
    confirm: (StorageAction) -> Unit,
    runOperation: (() -> String) -> Unit,
) {
    val game = item.game
    val context = LocalContext.current
    val source = Uri.parse(game.fileUri.substringBefore('#'))
    val linked = item.origin == StorageOrigin.LINK
    val writable = enabled && !item.protected && !item.shared
    VaultSection("Shelf and storage")
    if (visibility != null) {
        val hidden = game.cartridgeId in visibility.hidden.collectAsState().value
        OutlinedButton(enabled = enabled, onClick = {
            runOperation {
                check(visibility.setHidden(game.cartridgeId, !hidden)) { "Shelf visibility could not be saved." }
                if (hidden) "Shown on Shelf" else "Hidden from Shelf. Game and saves kept."
            }
        }) { Text(if (hidden) "Show on Shelf" else "Hide from Shelf") }
    }
    if (item.health == MediaHealth.CONFLICT) return
    OutlinedButton(enabled = enabled && !item.protected, onClick = {
        confirm(StorageAction.DETACH)
    }) { Text("Remove from library") }
    if (linked) {
        Text("Removing from the library keeps the file. Deleting the source removes it from storage for all players.")
        if (source.scheme == "content" && DocumentsContract.isTreeUri(source)) {
            val reconnect =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
                    if (tree != null) {
                        runOperation {
                            restoreFolderAccess(context, source, tree)
                        }
                    }
                }
            OutlinedButton(enabled = enabled, onClick = {
                reconnect.launch(null)
            }) { Text("Restore original folder access") }
        }
        OutlinedButton(enabled = writable, onClick = {
            confirm(StorageAction.DELETE_SOURCE)
        }) { Text("Delete game files") }
    } else if (item.origin in setOf(StorageOrigin.PATCH, StorageOrigin.RII, StorageOrigin.VITA)) {
        OutlinedButton(enabled = writable && item.recovery == null, onClick = {
            confirm(StorageAction.UNINSTALL)
        }) { Text("Uninstall") }
    }
    if (item.shared) Text("Shared files are protected. Remove the library entry to keep them.")
}

internal fun restoreFolderAccess(
    context: android.content.Context,
    source: Uri,
    tree: Uri,
): String {
    check(
        source.scheme == "content" && tree.scheme == "content" && source.authority == tree.authority &&
            DocumentsContract.isTreeUri(tree) && DocumentsContract.isTreeUri(source) &&
            DocumentsContract.getTreeDocumentId(tree) == DocumentsContract.getTreeDocumentId(source),
    ) { "Choose the same library folder on the original drive. No folder was changed." }
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val resolver = context.contentResolver
    val restored =
        runCatching {
            resolver.takePersistableUriPermission(tree, flags)
            resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }
        }.getOrDefault(false)
    check(restored) { "Folder is read-only or unavailable. Choose Remove from library to keep the file." }
    return if (com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleteProbe(context).canDelete(source)) {
        "Folder access restored. Review the file before deleting it."
    } else {
        "Access restored. The file is missing or cannot be deleted. Refresh or remove the library entry."
    }
}

private fun fileLabel(path: String) =
    Uri.parse(path).lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Game file"

internal fun recoveryEstimate(
    batch: List<StorageGame>,
    action: StorageAction,
): Long =
    when (action) {
        StorageAction.DELETE_SOURCE, StorageAction.REMOVE, StorageAction.UNINSTALL, StorageAction.OFFLOAD ->
            mediaBytes(batch.filter { it.ready && !it.protected && !it.shared })
        else -> 0L
    }

@Composable
private fun SelectionBar(
    batch: List<StorageGame>,
    ready: Boolean,
    clear: () -> Unit,
    select: (StorageAction) -> Unit,
) {
    val actions =
        buildList {
            if (batch.none { it.protected }) add(StorageAction.DETACH)
            if (batch.all { it.removable }) {
                if (batch.all { it.source != null }) add(StorageAction.OFFLOAD)
                add(StorageAction.REMOVE)
            }
            if (batch.none { it.protected || it.shared }) {
                if (batch.all { it.origin == StorageOrigin.LINK }) add(StorageAction.DELETE_SOURCE)
                val native = setOf(StorageOrigin.PATCH, StorageOrigin.RII, StorageOrigin.VITA)
                if (batch.all { it.ready && it.origin in native }) {
                    add(StorageAction.UNINSTALL)
                }
            }
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val possible = actions.maxOfOrNull { recoveryEstimate(batch, it) } ?: 0L
        Column(Modifier.weight(1f)) {
            Text(
                "${batch.size} selected · ${size(mediaBytes(batch))} known",
                style = MaterialTheme.typography.labelLarge,
            )
            Text("Up to ${size(possible)} recoverable", style = MaterialTheme.typography.bodySmall)
        }
        if (ready && actions.isNotEmpty()) {
            StorageChoice(
                "Actions",
                actions.map { it.label },
            ) { choice -> select(actions.first { it.label == choice }) }
        }
        TextButton(onClick = clear) { Text("Clear") }
    }
}
