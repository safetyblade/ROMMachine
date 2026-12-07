package com.swordfish.lemuroid.app.mobile.feature.filemanager

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.mobile.feature.product.ConsoleDocument
import com.swordfish.lemuroid.app.mobile.feature.product.ConsoleStorageScreen
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveFileKind
import com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveFileSelection
import com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveScreen
import com.swordfish.lemuroid.app.shared.filemanager.AtomicFileOperationJournal
import com.swordfish.lemuroid.app.shared.filemanager.CancellationToken
import com.swordfish.lemuroid.app.shared.filemanager.ConflictPolicy
import com.swordfish.lemuroid.app.shared.filemanager.ContentKind
import com.swordfish.lemuroid.app.shared.filemanager.ContentRecogniser
import com.swordfish.lemuroid.app.shared.filemanager.FileFilter
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerIntent
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerScreenCore
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerScreenState
import com.swordfish.lemuroid.app.shared.filemanager.FileNode
import com.swordfish.lemuroid.app.shared.filemanager.FileOperationEngine
import com.swordfish.lemuroid.app.shared.filemanager.FileOperationKind
import com.swordfish.lemuroid.app.shared.filemanager.FileOperationRequest
import com.swordfish.lemuroid.app.shared.filemanager.FileSort
import com.swordfish.lemuroid.app.shared.filemanager.IncompleteOperation
import com.swordfish.lemuroid.app.shared.filemanager.OperationRecord
import com.swordfish.lemuroid.app.shared.filemanager.RecognitionCapabilities
import com.swordfish.lemuroid.app.shared.filemanager.RecognitionInput
import com.swordfish.lemuroid.app.shared.filemanager.RecognitionResult
import com.swordfish.lemuroid.app.shared.filemanager.RecoveryPlan
import com.swordfish.lemuroid.app.shared.filemanager.RecursiveFileSearch
import com.swordfish.lemuroid.app.shared.filemanager.SafFileStore
import com.swordfish.lemuroid.app.shared.filemanager.StorageKind
import com.swordfish.lemuroid.app.shared.filemanager.StorageLocation
import com.swordfish.lemuroid.app.shared.library.CartridgeFileAssociation
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.screen.ConfirmationDialog
import com.swordfish.lemuroid.app.shared.screen.ConfirmationRequest
import com.swordfish.lemuroid.app.shared.screen.PrimaryActionButton
import com.swordfish.lemuroid.app.shared.screen.StatusKind
import com.swordfish.lemuroid.app.shared.screen.StatusLine
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/*
 * FM-01 File Manager destination: the Compose surface over
 * FileManagerScreenCore, mounted at MainRoute.FILE_MANAGER. One shared
 * file-management capability for the whole product — CARTVAULT, Cartridge
 * Management, SafeSave, Firmware/BIOS, Settings/Storage and PC-FINAL all open
 * this destination with their FileManagerEntry; none of them grows a private
 * file browser.
 *
 * Host wiring (DELIVERABLE-FM-01 integration steps): RecognitionCapabilities
 * are built from GameSystem + BiosManager, so recognition can only claim
 * formats an installed engine accepts; the SAF store registers the
 * app-private root and every persisted user tree grant. Operations run on a
 * background dispatcher through FileOperationEngine, whose staged
 * copy -> verify -> commit semantics are the only path to a success receipt.
 * The delete confirmation is the literal W3-00 ConfirmationDialog.
 */

private const val APP_PRIVATE_ID = "app-private"

/** Stable provider identity: changing grant order must not redirect a stored operation. */
private fun treeLocationId(uri: Uri): String =
    "saf-tree-" + java.util.UUID.nameUUIDFromBytes(uri.toString().encodeToByteArray())

@Composable
fun FileManagerDestination(
    entry: FileManagerEntry,
    biosManager: BiosManager,
    games: List<Game>,
    binding: CartridgeSaveBinding,
    database: RetrogradeDatabase,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    if (!LegacySafeSaveAccess.permitted(context)) {
        Text("File Manager is locked. Return to the local Manager profile.", modifier = modifier)
        return
    }
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("cartdeck-file-manager", 0) }
    var hiddenLocations by remember {
        mutableStateOf(preferences.getStringSet("hidden-locations", emptySet()).orEmpty().toSet())
    }
    val store =
        remember(context) {
            SafFileStore(context).apply {
                // Engine-owned and account storage must only be opened by its dedicated adapter.
                registerAppPrivate(
                    APP_PRIVATE_ID,
                    "Managed file workspace",
                    java.io.File(context.filesDir, "file-manager").apply { mkdirs() },
                )
                context.contentResolver.persistedUriPermissions
                    .filter { it.isReadPermission && it.uri.path?.startsWith("/tree/") == true }
                    .filterNot { treeLocationId(it.uri) in hiddenLocations }
                    .forEach { permission ->
                        registerTree(
                            locationId = treeLocationId(permission.uri),
                            displayName =
                                DocumentFile.fromTreeUri(context, permission.uri)?.name ?: "Shared folder",
                            treeUri = permission.uri,
                            writable = permission.isWritePermission,
                        )
                    }
            }
        }
    val locations =
        remember(store) {
            val ids =
                listOf(APP_PRIVATE_ID) +
                    context.contentResolver.persistedUriPermissions
                        .filter { it.isReadPermission && it.uri.path?.startsWith("/tree/") == true }
                        .map { treeLocationId(it.uri) }
            ids.mapNotNull { store.location(it) }
        }
    val association = remember(context, database) { CartridgeFileAssociation(context, database) }
    val recogniser = remember(biosManager) { ContentRecogniser(fileManagerCapabilities(biosManager)) }
    val engineResult =
        remember(store, recogniser) {
            runCatching {
                val journal =
                    AtomicFileOperationJournal(java.io.File(context.noBackupFilesDir, "file-manager/history.json"))
                FileOperationEngine(store, recogniser, journal = journal)
            }
        }
    val engine = engineResult.getOrNull()
    if (engine == null) {
        Text("File Manager history cannot be read. Operations are locked to protect recovery records.")
        return
    }
    val core = remember { FileManagerScreenCore() }
    var state by remember(entry) {
        mutableStateOf(
            FileManagerScreenState(
                entry = entry,
                locations = locations,
                recentOperations = engine.recentOperations(),
                recoverable = engine.recentOperations().mapNotNull { it.incomplete },
            ),
        )
    }
    var conflictPolicy by remember { mutableStateOf(ConflictPolicy.SKIP) }
    var cancellation by remember { mutableStateOf<CancellationToken?>(null) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var createFolderOpen by remember { mutableStateOf(false) }
    var recoveryPlans by remember { mutableStateOf<Map<String, RecoveryPlan>>(emptyMap()) }
    var saveScreen by remember { mutableStateOf(false) }
    var consoleOpen by remember {
        mutableStateOf(entry == FileManagerEntry.CARTVAULT_STORAGE || entry == FileManagerEntry.FIRMWARE_BIOS)
    }
    var consoleDocument by remember { mutableStateOf<ConsoleDocument?>(null) }
    var saveSelection by remember { mutableStateOf<SafeSaveFileSelection?>(null) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var openingSave by remember { mutableStateOf(false) }
    var forgetLocation by remember { mutableStateOf<StorageLocation?>(null) }
    var recursiveSearchOpen by remember { mutableStateOf(false) }
    var recursiveSearchToken by remember { mutableStateOf<CancellationToken?>(null) }
    var searchResult by remember { mutableStateOf<RecursiveFileSearch.Result?>(null) }
    var recoveryCandidate by remember { mutableStateOf<RecoveryPlan?>(null) }
    var recoveryBusy by remember { mutableStateOf(false) }
    var linkedGames by remember { mutableStateOf<List<CartridgeFileAssociation.Association>?>(null) }
    var relocationTarget by remember { mutableStateOf<FileNode?>(null) }
    var relocationCandidates by remember { mutableStateOf<List<Game>?>(null) }
    var relocationGame by remember { mutableStateOf<Game?>(null) }
    var removeOriginal by remember { mutableStateOf(false) }

    fun refreshLocations() {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { store.locations() } }
            result.onSuccess { state = state.copy(locations = it) }
                .onFailure { saveMessage = "Storage locations could not be refreshed." }
        }
    }

    val addFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null && LegacySafeSaveAccess.permitted(context)) {
                scope.launch {
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val resolver = context.contentResolver
                                val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
                                val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                try {
                                    resolver.takePersistableUriPermission(uri, read or write)
                                } catch (_: SecurityException) {
                                    resolver.takePersistableUriPermission(uri, read)
                                }
                                val grant =
                                    checkNotNull(resolver.persistedUriPermissions.firstOrNull { it.uri == uri })
                                require(grant.isReadPermission)
                                val id = treeLocationId(uri)
                                store.registerTree(
                                    locationId = id,
                                    displayName = DocumentFile.fromTreeUri(context, uri)?.name ?: "Shared folder",
                                    treeUri = uri,
                                    writable = grant.isWritePermission,
                                )
                                checkNotNull(store.location(id)).also { check(it.readable) }
                            }
                        }
                    result.onSuccess { location ->
                        hiddenLocations = hiddenLocations - location.id
                        preferences.edit().putStringSet("hidden-locations", hiddenLocations).apply()
                        state = state.copy(locations = state.locations.filterNot { it.id == location.id } + location)
                        saveMessage = null
                    }.onFailure {
                        saveMessage = "Folder could not be added. A persisted read grant is required."
                    }
                }
            }
        }

    fun openSave(
        node: FileNode,
        kind: SafeSaveFileKind,
    ) {
        if (openingSave || state.transfer != null) return
        openingSave = true
        scope.launch {
            val uri =
                withContext(Dispatchers.IO) {
                    if (LegacySafeSaveAccess.permitted(context)) store.selectedDocumentUri(node) else null
                }
            openingSave = false
            if (uri == null) {
                saveMessage = "The selected file changed or is no longer readable. Refresh and select again."
            } else {
                saveSelection = SafeSaveFileSelection(uri, kind, node.name)
                saveScreen = true
            }
        }
    }

    if (consoleOpen && !saveScreen) {
        androidx.compose.material3.Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            ConsoleStorageScreen(
                biosManager = biosManager,
                games = games,
                initialDocument = consoleDocument,
                onBack = {
                    consoleOpen = false
                    consoleDocument = null
                },
                onSafeSave = { saveScreen = true },
            )
        }
        return
    }

    if (saveScreen) {
        fun closeSave() {
            saveScreen = false
            saveSelection = null
        }
        BackHandler { closeSave() }
        androidx.compose.material3.Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = ::closeSave) { Text("Back to File Manager") }
                saveSelection?.let { Text("Selected file: ${it.name}") }
                SafeSaveScreen(games = games, binding = binding, fileSelection = saveSelection)
            }
        }
        return
    }

    fun reduce(intent: FileManagerIntent) {
        if (cancellation != null || openingSave || recoveryBusy) return
        state = core.reduce(state, intent)
    }

    BackHandler(enabled = state.browse != null || state.destinationPickerFor != null || cancellation != null) {
        if (cancellation == null) reduce(FileManagerIntent.Back)
    }

    fun refreshListings() {
        val browse = state.browse ?: return
        state = state.copy(browse = browse.copy(loading = true))
    }

    fun runOperation(request: FileOperationRequest) {
        if (cancellation != null || recoveryBusy) return
        if (!LegacySafeSaveAccess.permitted(context)) {
            saveMessage = "Current Manager access is required."
            return
        }
        val token = CancellationToken()
        cancellation = token
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        LibraryIndexWork.refreshLock.withLock {
                            LegacySafeSaveAccess.requireOwner(context)
                            store.protectIndexedSources(association.protectedSources())
                            val destructive =
                                request is FileOperationRequest.Move ||
                                    request is FileOperationRequest.Rename || request is FileOperationRequest.Delete
                            check(!destructive || request.sources.none(store::containsIndexedSource)) {
                                "Indexed cartridge or dependency selected. Use verified cartridge relocation instead."
                            }
                            engine.execute(request, token) { event ->
                                state =
                                    core.operationEvent(
                                        state,
                                        event,
                                        engine.recentOperations(),
                                        engine.recentOperations().mapNotNull { it.incomplete },
                                    )
                            }
                        }
                    }
                }
            result.onFailure { saveMessage = it.message ?: "File operation refused" }
            cancellation = null
            refreshListings()
        }
    }

    // Load (or reload) the current directory whenever navigation asks for it.
    val browse = state.browse
    LaunchedEffect(browse?.locationId, browse?.pathStack, browse?.loading) {
        val current = state.browse ?: return@LaunchedEffect
        if (!current.loading) return@LaunchedEffect
        val result =
            withContext(Dispatchers.IO) { runCatching { store.list(current.locationId, current.currentPath) } }
        if (state.browse?.locationId == current.locationId && state.browse?.currentPath == current.currentPath) {
            state = core.listingLoaded(state, result.getOrNull(), result.exceptionOrNull()?.message)
        }
    }

    // Recognition for the detail view: directory children or a file header,
    // read through the provider — never a device path.
    val detail = state.detail
    LaunchedEffect(detail) {
        linkedGames = null
        val node = detail ?: return@LaunchedEffect
        val links =
            withContext(Dispatchers.IO) {
                runCatching {
                    val uri = store.selectedDocumentUri(node)
                    if (uri == null) emptyList() else association.associations(uri.toString())
                }.getOrNull()
            }
        if (state.detail == node) linkedGames = links
        val result =
            withContext(Dispatchers.IO) {
                val childNames =
                    if (node.isDirectory) {
                        store.list(node.locationId, node.path).orEmpty().map { it.name }
                    } else {
                        emptyList()
                    }
                val header =
                    if (node.isDirectory) {
                        ByteArray(0)
                    } else {
                        runCatching {
                            store.openInput(node.locationId, node.path)?.use { input ->
                                val buffer = ByteArray(4096)
                                val read = input.read(buffer)
                                if (read > 0) buffer.copyOf(read) else ByteArray(0)
                            }
                        }.getOrNull() ?: ByteArray(0)
                    }
                recogniser.recognise(
                    RecognitionInput(
                        node = node,
                        childNames = childNames,
                        header = header,
                        originKind = store.location(node.locationId)?.kind ?: StorageKind.USER_SELECTED,
                    ),
                )
            }
        if (state.detail == node) state = state.copy(detailRecognition = result)
    }

    // Recovery plans for the recorded incomplete operations (labels need the
    // plan kind, which depends on what the provider still holds).
    val recoverable = state.recoverable
    LaunchedEffect(recoverable) {
        recoveryPlans =
            withContext(Dispatchers.IO) {
                recoverable.associate { it.operationId to engine.planRecovery(it) }
            }
    }

    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(entryTitle(entry), style = MaterialTheme.typography.titleLarge)
            TextButton(enabled = cancellation == null && !recoveryBusy && !openingSave, onClick = {
                consoleDocument = null
                consoleOpen = true
            }) { Text("Console storage and installed content") }
            TextButton(enabled = state.transfer == null && !openingSave, onClick = { saveScreen = true }) {
                Text("SafeSave backups, export and recovery")
            }
            saveMessage?.let { StatusLine(it, StatusKind.ERROR) }
            state.lastReceipt?.let { StatusLine(it, StatusKind.SUCCESS) }
            state.lastError?.let { StatusLine(it.message, StatusKind.ERROR) }
            state.transfer?.let { transfer ->
                Text("Transferring ${transfer.currentPath}", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { transfer.fraction }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { cancellation?.cancel() }) { Text("Cancel transfer") }
            }

            val currentBrowse = state.browse
            if (currentBrowse == null) {
                TextButton(
                    enabled = state.transfer == null && !openingSave,
                    onClick = { addFolder.launch(null) },
                ) { Text("Add storage folder") }
                TextButton(enabled = cancellation == null && !openingSave, onClick = ::refreshLocations) {
                    Text("Refresh storage permissions")
                }
                if (state.destinationPickerFor != null) {
                    TextButton(onClick = { reduce(FileManagerIntent.CancelDestinationPicker) }) {
                        Text("Cancel destination")
                    }
                }
                FileManagerHome(
                    locations = state.locations,
                    onForgetLocation = { forgetLocation = it },
                    canManageLocations = cancellation == null && state.destinationPickerFor == null && !openingSave,
                    recentOperations = state.recentOperations,
                    recoverable = state.recoverable,
                    recoveryPlans = recoveryPlans,
                    onOpenLocation = { reduce(FileManagerIntent.OpenLocation(it)) },
                    onRecover = { incomplete ->
                        if (!recoveryBusy && cancellation == null) {
                            recoveryCandidate = recoveryPlans[incomplete.operationId]
                        }
                    },
                )
            } else {
                FileManagerBrowse(
                    state = state,
                    conflictPolicy = conflictPolicy,
                    onConflictPolicy = { conflictPolicy = it },
                    onBack = { reduce(FileManagerIntent.Back) },
                    onOpenFolder = { reduce(FileManagerIntent.OpenFolder(it)) },
                    onToggleSelection = { reduce(FileManagerIntent.ToggleSelection(it)) },
                    onShowDetail = { reduce(FileManagerIntent.ShowDetail(it)) },
                    onSort = { reduce(FileManagerIntent.ChangeSort(it)) },
                    onSortDirection = { reduce(FileManagerIntent.ToggleSortDirection) },
                    onQuery = { reduce(FileManagerIntent.ChangeQuery(it)) },
                    onRecursiveSearch = {
                        recursiveSearchOpen = true
                        searchResult = null
                    },
                    onFilter = { reduce(FileManagerIntent.ChangeFilter(it)) },
                    onAncestor = { reduce(FileManagerIntent.OpenAncestor(it)) },
                    onRefresh = {
                        refreshLocations()
                        reduce(FileManagerIntent.Refresh)
                    },
                    onSelectVisible = { reduce(FileManagerIntent.SelectVisible) },
                    onClearSelection = { reduce(FileManagerIntent.ClearSelection) },
                    onChooseLocation = { reduce(FileManagerIntent.OpenLocation(it)) },
                    controlsEnabled = cancellation == null && !openingSave && !recoveryBusy,
                    onBeginTransfer = { reduce(FileManagerIntent.BeginTransfer(it)) },
                    onCancelDestinationPicker = { reduce(FileManagerIntent.CancelDestinationPicker) },
                    onDestinationChosen = {
                        val kind = state.destinationPickerFor ?: return@FileManagerBrowse
                        val sources = state.transferSources
                        val destination = currentDirectoryNode(state)
                        reduce(FileManagerIntent.DestinationChosen(destination))
                        val request =
                            when (kind) {
                                FileOperationKind.COPY ->
                                    FileOperationRequest.Copy(
                                        sources,
                                        destination,
                                        conflictPolicy,
                                    )
                                FileOperationKind.MOVE ->
                                    FileOperationRequest.Move(
                                        sources,
                                        destination,
                                        conflictPolicy,
                                    )
                                FileOperationKind.IMPORT ->
                                    FileOperationRequest.Import(
                                        sources,
                                        destination,
                                        conflictPolicy,
                                    )
                                else -> null
                            }
                        request?.let { runOperation(it) }
                    },
                    onRequestDelete = {
                        val confirmation = engine.issueDeleteConfirmation(currentBrowse.selectedNodes)
                        reduce(FileManagerIntent.RequestDelete(confirmation))
                    },
                    onRename = { renameTarget = it },
                    onCreateFolder = { createFolderOpen = true },
                )
            }

            state.detail?.let { node ->
                FileManagerDetail(
                    node = node,
                    recognition = state.detailRecognition,
                    linkedGames = linkedGames,
                    allowRelocation =
                        linkedGames?.isEmpty() == true && !node.isDirectory &&
                            state.detailRecognition?.kind == ContentKind.GAME_FILE &&
                            !recoveryBusy && cancellation == null &&
                            store.location(node.locationId)?.kind == StorageKind.USER_SELECTED,
                    onRelocate = {
                        relocationTarget = node
                        relocationCandidates = null
                        relocationGame = null
                        removeOriginal = false
                    },
                    allowSave =
                        store.location(node.locationId)?.kind == StorageKind.USER_SELECTED &&
                            !node.isDirectory && !openingSave && state.transfer == null,
                    onSave = { openSave(node, it) },
                    onConsoleImport = { packageFile, xeniaFile ->
                        if (!openingSave && cancellation == null && !recoveryBusy) {
                            openingSave = true
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) { store.selectedDocumentUri(node) }
                                openingSave = false
                                if (uri != null && LegacySafeSaveAccess.permitted(context)) {
                                    consoleDocument = ConsoleDocument(uri, packageFile, xeniaFile)
                                    consoleOpen = true
                                } else {
                                    saveMessage = "Selected document is no longer accessible."
                                }
                            }
                        }
                    },
                    onDismiss = { reduce(FileManagerIntent.DismissDetail) },
                    onRename = { renameTarget = node },
                    onDelete = {
                        val confirmation = engine.issueDeleteConfirmation(listOf(node))
                        reduce(FileManagerIntent.DismissDetail)
                        reduce(FileManagerIntent.RequestDelete(confirmation))
                    },
                )
            }
        }
    }

    relocationTarget?.let { target ->
        LaunchedEffect(target) {
            relocationCandidates =
                runCatching { association.candidates(target) }.getOrElse {
                    saveMessage = it.message ?: "Could not inspect cartridges."
                    emptyList()
                }
        }
        AlertDialog(
            onDismissRequest = { relocationTarget = null },
            title = { Text("Relocate an existing cartridge") },
            text = {
                Column {
                    Text("Selected ROM: ${target.name}")
                    Text("Choose an existing cartridge. Every byte must match its current ROM.")
                    val candidates = relocationCandidates
                    when {
                        candidates == null -> Text("Checking compatible cartridges…")
                        candidates.isEmpty() -> Text("No compatible single-file cartridges.")
                        else ->
                            LazyColumn(Modifier.weight(1f, fill = false)) {
                                items(candidates, key = { it.cartridgeId }) { game ->
                                    TextButton(onClick = { relocationGame = game }) {
                                        val mark = if (relocationGame?.cartridgeId == game.cartridgeId) "✓ " else ""
                                        Text(mark + game.displayName())
                                    }
                                }
                            }
                    }
                    Row {
                        Checkbox(checked = removeOriginal, onCheckedChange = { removeOriginal = it })
                        Text("Remove old ROM only after verified relocation")
                    }
                    Text("If retained, the original may be discovered as a separate cartridge on a future scan.")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = relocationGame != null && !recoveryBusy && cancellation == null,
                    onClick = {
                        val game = relocationGame ?: return@TextButton
                        val remove = removeOriginal
                        relocationTarget = null
                        recoveryBusy = true
                        scope.launch {
                            val result = runCatching { association.relocate(game.cartridgeId, store, target, remove) }
                            saveMessage = result.getOrElse { it.message ?: "Relocation refused" }
                            recoveryBusy = false
                            reduce(FileManagerIntent.DismissDetail)
                            refreshListings()
                        }
                    },
                ) { Text("Verify and relocate") }
            },
            dismissButton = { TextButton(onClick = { relocationTarget = null }) { Text("Cancel") } },
        )
    }

    recoveryCandidate?.let { plan ->
        AlertDialog(
            onDismissRequest = { recoveryCandidate = null },
            title = { Text("Recover interrupted transfer?") },
            text = {
                Text(
                    "Only the recorded file will be recovered. Checksums and permissions are checked again. " +
                        "Other items in the original batch may still need to be copied.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    recoveryCandidate = null
                    recoveryBusy = true
                    scope.launch {
                        val result =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    check(LegacySafeSaveAccess.permitted(context))
                                    LibraryIndexWork.refreshLock.withLock {
                                        store.protectIndexedSources(association.protectedSources())
                                        engine.executeRecovery(plan)
                                    }
                                }.getOrDefault(false)
                            }
                        saveMessage =
                            if (result) "Recovery completed." else "Recovery refused; retained files preserved."
                        val records = engine.recentOperations()
                        state =
                            state.copy(
                                recentOperations = records,
                                recoverable = records.mapNotNull { it.incomplete },
                            )
                        recoveryBusy = false
                        refreshListings()
                    }
                }) { Text("Recover") }
            },
            dismissButton = { TextButton(onClick = { recoveryCandidate = null }) { Text("Cancel") } },
        )
    }

    if (recursiveSearchOpen) {
        val origin = state.browse
        var term by remember { mutableStateOf(origin?.query.orEmpty()) }

        fun closeSearch() {
            recursiveSearchToken?.cancel()
            recursiveSearchOpen = false
        }
        AlertDialog(
            onDismissRequest = ::closeSearch,
            title = { Text("Search subfolders") },
            text = {
                Column {
                    OutlinedTextField(
                        value = term,
                        onValueChange = { term = it.take(256) },
                        enabled = recursiveSearchToken == null,
                        label = { Text("Filename contains") },
                        singleLine = true,
                    )
                    if (recursiveSearchToken != null) Text("Searching…")
                    searchResult?.let { result ->
                        Text("${result.matches.size} matches · ${result.visited} examined")
                        if (result.incomplete) {
                            Text("Partial results: search limit, cancellation or unreadable folders.")
                        }
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            items(result.matches, key = { it.path }) { node ->
                                TextButton(onClick = {
                                    if (recursiveSearchToken == null) {
                                        val parent = if (node.isDirectory) node.path else node.parentPath()
                                        val stack = mutableListOf("")
                                        if (parent.isNotEmpty()) {
                                            parent.split('/').forEach { part ->
                                                stack += if (stack.last().isEmpty()) part else "${stack.last()}/$part"
                                            }
                                        }
                                        state =
                                            state.copy(
                                                browse =
                                                    com.swordfish.lemuroid.app.shared.filemanager.BrowseState(
                                                        locationId = node.locationId,
                                                        pathStack = stack,
                                                    ),
                                                detail = null,
                                                detailRecognition = null,
                                            )
                                        closeSearch()
                                    }
                                }) { Text(node.path) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = term.isNotBlank() && recursiveSearchToken == null && origin != null,
                    onClick = {
                        val current = origin ?: return@TextButton
                        val query = term
                        val token = CancellationToken()
                        recursiveSearchToken = token
                        searchResult = null
                        scope.launch {
                            val result =
                                withContext(Dispatchers.IO) {
                                    RecursiveFileSearch.search(
                                        store,
                                        current.locationId,
                                        current.currentPath,
                                        query,
                                        current.filter,
                                    ) { token.cancelled }
                                }
                            if (!token.cancelled) searchResult = result
                            recursiveSearchToken = null
                        }
                    },
                ) { Text("Search") }
            },
            dismissButton = { TextButton(onClick = ::closeSearch) { Text("Close") } },
        )
    }

    forgetLocation?.let { location ->
        AlertDialog(
            onDismissRequest = { forgetLocation = null },
            title = { Text("Remove storage location?") },
            text = {
                Text("Hide this folder in File Manager. Files and existing library permissions are not removed.")
            },
            confirmButton = {
                TextButton(onClick = {
                    if (cancellation == null && LegacySafeSaveAccess.permitted(context) &&
                        store.forgetLocation(location.id)
                    ) {
                        hiddenLocations = hiddenLocations + location.id
                        preferences.edit().putStringSet("hidden-locations", hiddenLocations).apply()
                        state = state.copy(locations = state.locations.filterNot { it.id == location.id })
                    }
                    forgetLocation = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { forgetLocation = null }) { Text("Cancel") } },
        )
    }

    state.pendingDelete?.let { confirmation ->
        ConfirmationDialog(
            request =
                ConfirmationRequest(
                    title = "Delete ${confirmation.targetPaths.size} item(s)?",
                    body =
                        "These files will be deleted from their storage location: " +
                            confirmation.targetPaths.joinToString(", ") +
                            ". This cannot be undone.",
                    confirmLabel = "Delete",
                    destructive = true,
                ),
            onConfirm = {
                val nodes =
                    state.browse?.entries?.filter { it.path in confirmation.targetPaths }
                        ?: emptyList()
                state = state.copy(pendingDelete = null)
                runOperation(FileOperationRequest.Delete(nodes, confirmation))
            },
            onCancel = { reduce(FileManagerIntent.DismissDelete) },
        )
    }

    renameTarget?.let { node ->
        NameInputDialog(
            title = "Rename",
            initial = node.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                runOperation(FileOperationRequest.Rename(node, newName))
            },
        )
    }

    if (createFolderOpen) {
        NameInputDialog(
            title = "New folder",
            initial = "",
            onDismiss = { createFolderOpen = false },
            onConfirm = { name ->
                createFolderOpen = false
                runOperation(FileOperationRequest.CreateFolder(currentDirectoryNode(state), name))
            },
        )
    }
}

private fun entryTitle(entry: FileManagerEntry): String =
    when (entry) {
        FileManagerEntry.HOME -> "File Manager"
        FileManagerEntry.CARTVAULT_STORAGE -> "File Manager · CARTVAULT storage"
        FileManagerEntry.CARTRIDGE_FILES -> "File Manager · Cartridge files"
        FileManagerEntry.SAFESAVE_FILES -> "File Manager · Save files"
        FileManagerEntry.FIRMWARE_BIOS -> "File Manager · Firmware & BIOS"
        FileManagerEntry.SETTINGS_STORAGE -> "File Manager · Storage"
        FileManagerEntry.PC_FINAL -> "File Manager · PC files"
    }

private fun currentDirectoryNode(state: FileManagerScreenState): FileNode {
    val browse = checkNotNull(state.browse)
    val location = state.locations.firstOrNull { it.id == browse.locationId }
    return FileNode(
        locationId = browse.locationId,
        path = browse.currentPath,
        name = browse.currentPath.substringAfterLast('/').ifEmpty { location?.displayName ?: browse.locationId },
        isDirectory = true,
        sizeBytes = 0,
        lastModifiedMs = 0,
    )
}

/** Recognition capabilities from the engines actually installed — never a claim beyond them. */
private fun fileManagerCapabilities(biosManager: BiosManager): RecognitionCapabilities {
    val gameExtensions =
        GameSystem
            .all()
            .flatMap { system -> system.supportedExtensions.map { extension -> extension to system.id.dbname } }
            .groupBy({ it.first }, { it.second })
    val archiveExtensions =
        gameExtensions.keys.intersect(setOf("zip", "7z", "rar"))
    val biosNames =
        biosManager
            .getBiosInfo()
            .let { it.detected + it.notDetected }
            .flatMap { bios -> listOfNotNull(bios.externalName, bios.libretroFileName) }
            .toSet()
    return RecognitionCapabilities(
        gameExtensions = gameExtensions,
        archiveExtensions = archiveExtensions,
        biosFileNames = biosNames,
        pcContentPermitted = BuildConfig.PC_WINE_NATIVE_ENABLED,
    )
}

@Composable
private fun FileManagerHome(
    locations: List<StorageLocation>,
    recentOperations: List<OperationRecord>,
    recoverable: List<IncompleteOperation>,
    recoveryPlans: Map<String, RecoveryPlan>,
    onOpenLocation: (String) -> Unit,
    onForgetLocation: (StorageLocation) -> Unit,
    canManageLocations: Boolean,
    onRecover: (IncompleteOperation) -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Text("Storage locations", style = MaterialTheme.typography.titleMedium) }
        items(locations) { location ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(location.displayName, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${location.kind.name.lowercase().replace('_', ' ')} · " +
                            (if (location.readable) "readable" else "not readable") +
                            (if (location.writable) " · writable" else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column {
                    if (location.readable) {
                        TextButton(onClick = { onOpenLocation(location.id) }) { Text("Browse") }
                    }
                    if (canManageLocations && location.kind == StorageKind.USER_SELECTED) {
                        TextButton(onClick = { onForgetLocation(location) }) { Text("Remove") }
                    }
                }
            }
        }
        if (recoverable.isNotEmpty()) {
            item { Text("Interrupted operations", style = MaterialTheme.typography.titleMedium) }
            items(recoverable) { incomplete ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(
                            "${incomplete.kind.name.lowercase()} · stopped while ${incomplete.phase.name.lowercase()}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(incomplete.error.message, style = MaterialTheme.typography.bodySmall)
                    }
                    val plan = recoveryPlans[incomplete.operationId]
                    TextButton(enabled = plan != null, onClick = { onRecover(incomplete) }) {
                        Text(
                            when (plan) {
                                is RecoveryPlan.ResumeCommit -> "Resume"
                                is RecoveryPlan.RestartTransfer -> "Discard partial; retry manually"
                                is RecoveryPlan.Rollback -> "Discard staged copy"
                                null -> "Recover"
                            },
                        )
                    }
                }
            }
        }
        if (recentOperations.isNotEmpty()) {
            item { Text("Recent operations", style = MaterialTheme.typography.titleMedium) }
            items(recentOperations.asReversed()) { record ->
                Text(
                    "${record.kind.name.lowercase()} · ${record.outcome.name.lowercase()} · ${record.summary}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun FileManagerBrowse(
    state: FileManagerScreenState,
    conflictPolicy: ConflictPolicy,
    onConflictPolicy: (ConflictPolicy) -> Unit,
    onBack: () -> Unit,
    onOpenFolder: (FileNode) -> Unit,
    onToggleSelection: (String) -> Unit,
    onShowDetail: (FileNode) -> Unit,
    onSort: (FileSort) -> Unit,
    onSortDirection: () -> Unit,
    onQuery: (String) -> Unit,
    onRecursiveSearch: () -> Unit,
    onFilter: (FileFilter) -> Unit,
    onAncestor: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSelectVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onChooseLocation: (String) -> Unit,
    controlsEnabled: Boolean,
    onBeginTransfer: (FileOperationKind) -> Unit,
    onCancelDestinationPicker: () -> Unit,
    onDestinationChosen: () -> Unit,
    onRequestDelete: () -> Unit,
    onRename: (FileNode) -> Unit,
    onCreateFolder: () -> Unit,
) {
    val browse = checkNotNull(state.browse)
    val pickingDestination = state.destinationPickerFor != null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val currentLocation = state.locations.firstOrNull { it.id == browse.locationId }
        val available = controlsEnabled && !browse.loading && browse.error == null
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = controlsEnabled, onClick = onBack) { Text("‹ Back") }
            TextButton(enabled = controlsEnabled, onClick = onRefresh) { Text("Refresh") }
            TextButton(enabled = controlsEnabled, onClick = onSortDirection) {
                Text(if (browse.ascending) "Ascending" else "Descending")
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            browse.pathStack.forEachIndexed { index, path ->
                TextButton(
                    enabled = controlsEnabled && index != browse.pathStack.lastIndex,
                    onClick = { onAncestor(index) },
                ) {
                    Text(if (index == 0) currentLocation?.displayName ?: "Storage" else path.substringAfterLast('/'))
                }
            }
        }
        OutlinedTextField(
            value = browse.query,
            onValueChange = onQuery,
            enabled = controlsEnabled,
            label = { Text("Search this folder") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(enabled = controlsEnabled && !pickingDestination, onClick = onRecursiveSearch) {
            Text("Search this folder and subfolders")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FileFilter.entries.forEach { filter ->
                FilterChip(
                    selected = browse.filter == filter,
                    enabled = controlsEnabled,
                    onClick = { onFilter(filter) },
                    label = { Text(filter.name.lowercase().replace('_', ' ')) },
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FileSort.entries.forEach { sort ->
                FilterChip(
                    selected = browse.sort == sort,
                    enabled = controlsEnabled,
                    onClick = { onSort(sort) },
                    label = { Text(sort.name.lowercase().replaceFirstChar { it.uppercase() }) },
                )
            }
        }
        Text(
            "${browse.visibleEntries.size} of ${browse.entries.size} items · ${browse.selectedNodes.size} selected",
            style = MaterialTheme.typography.bodySmall,
        )
        if (!pickingDestination) {
            Row {
                TextButton(enabled = available && browse.visibleEntries.isNotEmpty(), onClick = onSelectVisible) {
                    Text("Select visible")
                }
                TextButton(enabled = controlsEnabled && browse.selection.isNotEmpty(), onClick = onClearSelection) {
                    Text("Clear selection")
                }
            }
        }
        if (pickingDestination) {
            StatusLine(
                "Choose the destination folder for ${state.destinationPickerFor?.name?.lowercase()}, " +
                    "then confirm. Nothing moves until you confirm.",
                StatusKind.INFO,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConflictPolicy.entries.forEach { policy ->
                    FilterChip(
                        selected = conflictPolicy == policy,
                        onClick = { onConflictPolicy(policy) },
                        label = { Text(policy.name.lowercase().replace('_', ' ')) },
                    )
                }
            }
            Text("${state.transferSources.size} source items retained", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                state.locations.filter { it.readable && it.destinationAllowed }.forEach { location ->
                    TextButton(enabled = controlsEnabled, onClick = { onChooseLocation(location.id) }) {
                        Text(location.displayName)
                    }
                }
            }
            if (available && currentLocation?.destinationAllowed == true && state.transferSources.isNotEmpty()) {
                PrimaryActionButton(label = "Use this folder", onClick = onDestinationChosen)
            }
            TextButton(onClick = onCancelDestinationPicker) { Text("Cancel") }
        } else if (browse.selectedNodes.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = available, onClick = { onBeginTransfer(FileOperationKind.COPY) }) { Text("Copy") }
                TextButton(
                    enabled = available && currentLocation?.destinationAllowed == true,
                    onClick = { onBeginTransfer(FileOperationKind.MOVE) },
                ) { Text("Move") }
                TextButton(enabled = available, onClick = { onBeginTransfer(FileOperationKind.IMPORT) }) {
                    Text("Import")
                }
                TextButton(
                    enabled = available && currentLocation?.destinationAllowed == true,
                    onClick = onRequestDelete,
                ) {
                    Text("Delete")
                }
                if (browse.selectedNodes.size == 1) {
                    TextButton(
                        enabled = available && currentLocation?.destinationAllowed == true,
                        onClick = { onRename(browse.selectedNodes.single()) },
                    ) { Text("Rename") }
                }
            }
        } else {
            TextButton(enabled = available && currentLocation?.destinationAllowed == true, onClick = onCreateFolder) {
                Text("New folder")
            }
        }
        when {
            browse.loading -> Text("Loading…", style = MaterialTheme.typography.bodyMedium)
            browse.error != null -> StatusLine(browse.error, StatusKind.ERROR)
            browse.entries.isEmpty() -> Text("This folder is empty.", style = MaterialTheme.typography.bodyMedium)
            browse.visibleEntries.isEmpty() -> Text("No files match the search or filter.")
            else ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(browse.visibleEntries, key = { it.path }) { node ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row {
                                if (!pickingDestination) {
                                    Checkbox(
                                        checked = node.path in browse.selection,
                                        enabled = available,
                                        onCheckedChange = { onToggleSelection(node.path) },
                                    )
                                }
                                TextButton(
                                    enabled = available && (!pickingDestination || node.isDirectory),
                                    onClick = { if (node.isDirectory) onOpenFolder(node) else onShowDetail(node) },
                                ) {
                                    Text(if (node.isDirectory) "${node.name}/" else node.name)
                                }
                            }
                            Text(
                                if (node.isDirectory) "" else "${node.sizeBytes} B",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
        }
    }
}

@Composable
private fun FileManagerDetail(
    node: FileNode,
    recognition: RecognitionResult?,
    linkedGames: List<CartridgeFileAssociation.Association>?,
    allowRelocation: Boolean,
    onRelocate: () -> Unit,
    allowSave: Boolean,
    onSave: (SafeSaveFileKind) -> Unit,
    onConsoleImport: (Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(node.name, style = MaterialTheme.typography.titleMedium)
        Text(
            "${if (node.isDirectory) "Folder" else "File"} · ${node.sizeBytes} bytes · ${node.path}",
            style = MaterialTheme.typography.bodySmall,
        )
        if (recognition != null) {
            val kindLabel =
                recognition.kind
                    ?.name
                    ?.lowercase()
                    ?.replace('_', ' ') ?: "unrecognised"
            Text(
                "Recognition: $kindLabel · ${recognition.disposition.name.lowercase().replace('_', ' ')}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(recognition.detail, style = MaterialTheme.typography.bodySmall)
            if (recognition.candidateSystemIds.isNotEmpty()) {
                Text(
                    "Systems: ${recognition.candidateSystemIds.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        linkedGames?.forEach { link ->
            Text("Indexed: ${link.game.displayName()} · ${if (link.sidecar) "disc dependency" else "primary ROM"}")
        }
        if (allowRelocation) {
            TextButton(onClick = onRelocate) { Text("Relocate existing cartridge here") }
        }
        if (allowSave) {
            if (recognition?.kind == ContentKind.FIRMWARE_BIOS && node.extension != "pup") {
                TextButton(onClick = { onConsoleImport(false, false) }) { Text("Validate / import catalogue BIOS") }
            }
            if (node.extension == "pkg" && recognition?.candidateSystemIds?.contains("ps3") == true) {
                TextButton(onClick = { onConsoleImport(true, false) }) { Text("Review PS3 native installation") }
            }
            if (recognition?.kind == ContentKind.UPDATE_OR_DLC &&
                recognition.candidateSystemIds.contains("xbox360")
            ) {
                TextButton(onClick = { onConsoleImport(false, true) }) { Text("Review Xenia native add-on install") }
            }
            when (recognition?.kind) {
                ContentKind.CARTSAVE_ARCHIVE ->
                    TextButton(onClick = { onSave(SafeSaveFileKind.ARCHIVE) }) { Text("Review / restore in SafeSave") }
                ContentKind.NATIVE_SAVE, ContentKind.IMPORTED_SAVE, ContentKind.MEMORY_CARD_IMAGE -> {
                    TextButton(onClick = { onSave(SafeSaveFileKind.RAW) }) { Text("Choose cartridge save import") }
                    TextButton(onClick = { onSave(SafeSaveFileKind.NATIVE_STORAGE) }) { Text("Choose native storage") }
                }
                else -> {
                    if (node.extension == "zip") {
                        TextButton(onClick = { onSave(SafeSaveFileKind.NATIVE_STORAGE) }) {
                            Text("Import native save ZIP")
                        }
                        TextButton(onClick = { onSave(SafeSaveFileKind.PLAY) }) { Text("Import Play! save group") }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = linkedGames?.isEmpty() == true, onClick = onRename) { Text("Rename") }
            TextButton(enabled = linkedGames?.isEmpty() == true, onClick = onDelete) { Text("Delete") }
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    }
}

@Composable
private fun NameInputDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
            ) { Text("Confirm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
