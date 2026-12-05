package com.swordfish.lemuroid.app.shared.filemanager

/**
 * FM-01 File Manager screen-state core (pure; Compose screens render this
 * state and forward intents). Follows the W3-00 conventions — explicit
 * loading/empty/error/content states, operations that report success only
 * with a receipt, destructive actions gated by confirmation — implemented
 * locally because W3-00 lives on its own branch; adopting the literal W3-00
 * components at integration is recorded in DELIVERABLE-FM-01.
 *
 * NAV HOOKS — ALL WIRED on integration/wave3-consolidated (Phase B):
 * MainRoute.FILE_MANAGER ("files/{entry}", parent SETTINGS) renders
 * FileManagerDestination (mobile/feature/filemanager) built on this core.
 * The six contextual entries land where their hosts exist in-tree:
 * CARTVAULT home + the Console Manager host open CARTVAULT_STORAGE;
 * Cartridge Management opens CARTRIDGE_FILES; SafeSave's "Browse save
 * files" action opens SAFESAVE_FILES; Firmware/BIOS settings open
 * FIRMWARE_BIOS; Settings → Shelf & library opens SETTINGS_STORAGE; the
 * CARTVAULT PC page opens PC_FINAL. The destination adopts the literal
 * W3-00 components where they fit a free-standing screen (ConfirmationDialog
 * for delete, StatusLine, PrimaryActionButton); the pre-built B3 screens
 * keep their own shells because their models are not ScreenState<T>.
 */
enum class FileManagerEntry {
    HOME,
    CARTVAULT_STORAGE,
    CARTRIDGE_FILES,
    SAFESAVE_FILES,
    FIRMWARE_BIOS,
    SETTINGS_STORAGE,
    PC_FINAL,
}

enum class FileFilter {
    ALL,
    FOLDERS,
    FILES,
    SAVE_CANDIDATES,
    ARCHIVES,
    GAME_CANDIDATES,
}

enum class FileSort {
    NAME,
    SIZE,
    MODIFIED,
}

data class BrowseState(
    val locationId: String,
    /** Navigation stack of directory paths inside the location; last is current. */
    val pathStack: List<String> = listOf(""),
    val entries: List<FileNode> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val selection: Set<String> = emptySet(),
    val sort: FileSort = FileSort.NAME,
    val ascending: Boolean = sort == FileSort.NAME,
    val query: String = "",
    val filter: FileFilter = FileFilter.ALL,
) {
    val currentPath: String get() = pathStack.last()
    val canGoBack: Boolean get() = pathStack.size > 1
    val visibleEntries: List<FileNode>
        get() = entries.filter { FileManagerScreenCore.matches(it, query, filter) }
    val selectedNodes: List<FileNode> get() = visibleEntries.filter { it.path in selection }
}

data class TransferState(
    val operationId: String,
    val kind: FileOperationKind,
    val currentPath: String,
    val bytesCopied: Long,
    val totalBytes: Long,
    val cancellable: Boolean = true,
) {
    val fraction: Float get() = if (totalBytes <= 0L) 0f else (bytesCopied.toFloat() / totalBytes).coerceIn(0f, 1f)
}

data class ConflictPrompt(
    val sourceName: String,
    val destinationPath: String,
)

data class FileManagerScreenState(
    val entry: FileManagerEntry = FileManagerEntry.HOME,
    val locations: List<StorageLocation> = emptyList(),
    val browse: BrowseState? = null,
    val detail: FileNode? = null,
    val detailRecognition: RecognitionResult? = null,
    val destinationPickerFor: FileOperationKind? = null,
    val transferSources: List<FileNode> = emptyList(),
    val transferOrigin: BrowseState? = null,
    val transfer: TransferState? = null,
    val lastReceipt: String? = null,
    val lastError: FileOperationError? = null,
    val pendingDelete: DeleteConfirmation? = null,
    val recentOperations: List<OperationRecord> = emptyList(),
    val recoverable: List<IncompleteOperation> = emptyList(),
)

sealed interface FileManagerIntent {
    data class OpenLocation(
        val locationId: String,
    ) : FileManagerIntent

    data class OpenFolder(
        val node: FileNode,
    ) : FileManagerIntent

    data object Back : FileManagerIntent

    data class ToggleSelection(
        val path: String,
    ) : FileManagerIntent

    data object ClearSelection : FileManagerIntent

    data object SelectVisible : FileManagerIntent

    data object ToggleSortDirection : FileManagerIntent

    data class ChangeQuery(val query: String) : FileManagerIntent

    data class ChangeFilter(val filter: FileFilter) : FileManagerIntent

    data class OpenAncestor(val index: Int) : FileManagerIntent

    data object Refresh : FileManagerIntent

    data class ShowDetail(
        val node: FileNode,
    ) : FileManagerIntent

    data object DismissDetail : FileManagerIntent

    data class BeginTransfer(
        val kind: FileOperationKind,
    ) : FileManagerIntent

    data class DestinationChosen(
        val destinationDir: FileNode,
    ) : FileManagerIntent

    data object CancelDestinationPicker : FileManagerIntent

    data class RequestDelete(
        val confirmation: DeleteConfirmation,
    ) : FileManagerIntent

    data object DismissDelete : FileManagerIntent

    data class ChangeSort(
        val sort: FileSort,
    ) : FileManagerIntent
}

/**
 * Reducer for browse/selection/destination state. Listing, recognition and
 * operation execution stay in the hosting layer (they need the [FileStore]
 * and [FileOperationEngine]); this core owns only deterministic screen state
 * transitions so every contextual entry behaves identically.
 */
class FileManagerScreenCore {
    fun reduce(
        state: FileManagerScreenState,
        intent: FileManagerIntent,
    ): FileManagerScreenState {
        return when (intent) {
            is FileManagerIntent.OpenLocation ->
                state.copy(
                    browse = BrowseState(locationId = intent.locationId),
                    detail = null,
                    detailRecognition = null,
                    destinationPickerFor = state.destinationPickerFor,
                )
            is FileManagerIntent.OpenFolder -> {
                val browse = state.browse ?: return state
                if (browse.loading || !intent.node.isDirectory || intent.node.locationId != browse.locationId ||
                    intent.node !in browse.entries || intent.node.parentPath() != browse.currentPath
                ) {
                    state
                } else {
                    state.copy(
                        browse =
                            browse.copy(
                                pathStack = browse.pathStack + intent.node.path,
                                loading = true,
                                entries = emptyList(),
                                error = null,
                                query = "",
                                selection = emptySet(),
                            ),
                        detail = null,
                    )
                }
            }
            FileManagerIntent.Back -> {
                val browse = state.browse
                when {
                    state.detail != null -> state.copy(detail = null, detailRecognition = null)
                    browse != null && browse.canGoBack ->
                        state.copy(
                            browse =
                                browse.copy(
                                    pathStack = browse.pathStack.dropLast(1),
                                    loading = true,
                                    entries = emptyList(),
                                    error = null,
                                    query = "",
                                    selection = emptySet(),
                                ),
                        )
                    state.destinationPickerFor != null -> reduce(state, FileManagerIntent.CancelDestinationPicker)
                    else -> state.copy(browse = null, detailRecognition = null)
                }
            }
            is FileManagerIntent.ToggleSelection -> {
                val browse = state.browse ?: return state
                if (browse.loading || state.destinationPickerFor != null ||
                    browse.visibleEntries.none { it.path == intent.path }
                ) {
                    return state
                }
                val next =
                    if (intent.path in
                        browse.selection
                    ) {
                        browse.selection - intent.path
                    } else {
                        browse.selection + intent.path
                    }
                state.copy(browse = browse.copy(selection = next))
            }
            FileManagerIntent.ClearSelection -> {
                val browse = state.browse ?: return state
                state.copy(browse = browse.copy(selection = emptySet()))
            }
            FileManagerIntent.SelectVisible -> {
                val browse = state.browse ?: return state
                if (browse.loading || state.destinationPickerFor != null) return state
                state.copy(browse = browse.copy(selection = browse.visibleEntries.map { it.path }.toSet()))
            }
            is FileManagerIntent.ChangeQuery -> {
                val browse = state.browse ?: return state
                val next = browse.copy(query = intent.query.take(256))
                val visible = next.visibleEntries.map { it.path }.toSet()
                state.copy(browse = next.copy(selection = next.selection.intersect(visible)))
            }
            is FileManagerIntent.ChangeFilter -> {
                val browse = state.browse ?: return state
                val next = browse.copy(filter = intent.filter)
                val visible = next.visibleEntries.map { it.path }.toSet()
                state.copy(browse = next.copy(selection = next.selection.intersect(visible)))
            }
            FileManagerIntent.ToggleSortDirection -> {
                val browse = state.browse ?: return state
                val ascending = !browse.ascending
                state.copy(
                    browse =
                        browse.copy(
                            ascending = ascending,
                            entries = sortEntries(browse.entries, browse.sort, ascending),
                        ),
                )
            }
            is FileManagerIntent.OpenAncestor -> {
                val browse = state.browse ?: return state
                if (intent.index !in browse.pathStack.indices || intent.index == browse.pathStack.lastIndex) {
                    return state
                }
                state.copy(
                    browse =
                        browse.copy(
                            pathStack = browse.pathStack.take(intent.index + 1),
                            entries = emptyList(),
                            selection = emptySet(),
                            query = "",
                            loading = true,
                            error = null,
                        ),
                    detail = null,
                    detailRecognition = null,
                )
            }
            FileManagerIntent.Refresh -> {
                val browse = state.browse ?: return state
                state.copy(browse = browse.copy(loading = true, error = null), detail = null, detailRecognition = null)
            }
            is FileManagerIntent.ShowDetail -> {
                val browse = state.browse ?: return state
                if (browse.loading || intent.node !in browse.visibleEntries) return state
                state.copy(detail = intent.node, detailRecognition = null)
            }
            FileManagerIntent.DismissDetail -> state.copy(detail = null, detailRecognition = null)
            is FileManagerIntent.BeginTransfer ->
                if (state.destinationPickerFor != null || state.browse?.loading != false ||
                    state.browse?.selectedNodes.isNullOrEmpty()
                ) {
                    state
                } else {
                    state.copy(
                        destinationPickerFor = intent.kind,
                        transferSources = state.browse?.selectedNodes.orEmpty(),
                        transferOrigin = state.browse,
                        lastError = null,
                        detail = null,
                        detailRecognition = null,
                    )
                }
            is FileManagerIntent.DestinationChosen ->
                state.copy(destinationPickerFor = null, transferSources = emptyList(), transferOrigin = null)
            FileManagerIntent.CancelDestinationPicker ->
                state.copy(
                    browse = state.transferOrigin ?: state.browse,
                    destinationPickerFor = null,
                    transferSources = emptyList(),
                    transferOrigin = null,
                )
            is FileManagerIntent.RequestDelete -> state.copy(pendingDelete = intent.confirmation)
            FileManagerIntent.DismissDelete -> state.copy(pendingDelete = null)
            is FileManagerIntent.ChangeSort -> {
                val browse = state.browse ?: return state
                state.copy(
                    browse =
                        browse.copy(
                            sort = intent.sort,
                            ascending = intent.sort == FileSort.NAME,
                            entries = sortEntries(browse.entries, intent.sort, intent.sort == FileSort.NAME),
                        ),
                )
            }
        }
    }

    /** Applies a finished listing to the browse state (host calls this after FileStore.list). */
    fun listingLoaded(
        state: FileManagerScreenState,
        entries: List<FileNode>?,
        error: String? = null,
    ): FileManagerScreenState {
        val browse = state.browse ?: return state
        return state.copy(
            browse =
                browse.copy(
                    entries = sortEntries(entries.orEmpty(), browse.sort, browse.ascending),
                    selection = browse.selectedNodes.filter { it in entries.orEmpty() }.map { it.path }.toSet(),
                    loading = false,
                    error = error ?: if (entries == null) "This location could not be read." else null,
                ),
        )
    }

    /** Applies an engine event: progress updates the transfer state; terminal events clear it honestly. */
    fun operationEvent(
        state: FileManagerScreenState,
        event: FileOperationEvent,
        recentOperations: List<OperationRecord>,
        recoverable: List<IncompleteOperation>,
    ): FileManagerScreenState =
        when (event) {
            is FileOperationEvent.Started ->
                state.copy(
                    transfer =
                        TransferState(event.operationId, event.kind, "", 0L, event.totalBytes),
                    lastReceipt = null,
                    lastError = null,
                )
            is FileOperationEvent.Progress ->
                state.copy(
                    transfer =
                        state.transfer?.copy(
                            currentPath = event.currentPath,
                            bytesCopied = event.bytesCopied,
                            totalBytes = event.totalBytes,
                        ),
                )
            is FileOperationEvent.ConflictSkipped -> state
            is FileOperationEvent.Succeeded ->
                state.copy(
                    transfer = null,
                    lastReceipt = event.receipt,
                    recentOperations = recentOperations,
                    recoverable = recoverable,
                    pendingDelete = null,
                )
            is FileOperationEvent.Failed ->
                state.copy(
                    transfer = null,
                    lastError = event.error,
                    recentOperations = recentOperations,
                    recoverable = recoverable,
                )
            is FileOperationEvent.Cancelled ->
                state.copy(
                    transfer = null,
                    recentOperations = recentOperations,
                    recoverable = recoverable,
                )
        }

    companion object {
        /** Fast name/extension filters are candidates, not format validation. */
        fun matches(
            node: FileNode,
            query: String,
            filter: FileFilter,
        ): Boolean {
            if (!node.name.contains(query.trim(), ignoreCase = true)) return false
            return when (filter) {
                FileFilter.ALL -> true
                FileFilter.FOLDERS -> node.isDirectory
                FileFilter.FILES -> !node.isDirectory
                FileFilter.SAVE_CANDIDATES -> !node.isDirectory && node.extension in SAVE_EXTENSIONS
                FileFilter.ARCHIVES -> !node.isDirectory && node.extension in ARCHIVE_EXTENSIONS
                FileFilter.GAME_CANDIDATES -> !node.isDirectory && node.extension in GAME_EXTENSIONS
            }
        }

        private val SAVE_EXTENSIONS =
            setOf(
                "sav", "srm", "dsv", "eep", "fla", "sra", "ml2", "save", "sgm", "mcr", "mcd", "mem", "vmc",
                "ps2", "gci", "vmu", "raw", "cartsave",
            )
        private val ARCHIVE_EXTENSIONS = setOf("zip", "7z", "rar", "cartsave")
        private val GAME_EXTENSIONS =
            setOf(
                "gb", "gbc", "gba", "nes", "sfc", "smc", "nds", "n64", "z64", "v64", "iso", "chd", "cue", "bin",
                "gdi", "cso", "pbp", "rvz", "wbfs", "wux", "wud", "rpx", "3ds", "cia", "xex", "xbe", "exe",
                "md", "gen", "sms", "gg", "pce", "ngp", "ngc", "ws", "wsc", "zip", "7z",
            )

        fun sortEntries(
            entries: List<FileNode>,
            sort: FileSort,
            ascending: Boolean = sort == FileSort.NAME,
        ): List<FileNode> {
            val sorted =
                when (sort) {
                    FileSort.NAME -> entries.sortedBy { it.name.lowercase() }
                    FileSort.SIZE -> entries.sortedBy { it.sizeBytes }
                    FileSort.MODIFIED -> entries.sortedBy { it.lastModifiedMs }
                }
            return (if (ascending) sorted else sorted.reversed()).sortedByDescending { it.isDirectory }
        }
    }
}
