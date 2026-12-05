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
) {
    val currentPath: String get() = pathStack.last()
    val canGoBack: Boolean get() = pathStack.size > 1
    val selectedNodes: List<FileNode> get() = entries.filter { it.path in selection }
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
                    destinationPickerFor = state.destinationPickerFor,
                )
            is FileManagerIntent.OpenFolder -> {
                val browse = state.browse ?: return state
                if (!intent.node.isDirectory || intent.node.locationId != browse.locationId) {
                    state
                } else {
                    state.copy(
                        browse =
                            browse.copy(
                                pathStack = browse.pathStack + intent.node.path,
                                loading = true,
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
                    state.destinationPickerFor != null -> state.copy(destinationPickerFor = null)
                    browse != null && browse.canGoBack ->
                        state.copy(
                            browse =
                                browse.copy(
                                    pathStack = browse.pathStack.dropLast(1),
                                    loading = true,
                                    selection = emptySet(),
                                ),
                        )
                    else -> state.copy(browse = null)
                }
            }
            is FileManagerIntent.ToggleSelection -> {
                val browse = state.browse ?: return state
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
            is FileManagerIntent.ShowDetail -> state.copy(detail = intent.node, detailRecognition = null)
            FileManagerIntent.DismissDetail -> state.copy(detail = null, detailRecognition = null)
            is FileManagerIntent.BeginTransfer ->
                if (state.browse?.selectedNodes.isNullOrEmpty()) {
                    state
                } else {
                    state.copy(destinationPickerFor = intent.kind, lastError = null)
                }
            is FileManagerIntent.DestinationChosen -> state.copy(destinationPickerFor = null)
            FileManagerIntent.CancelDestinationPicker -> state.copy(destinationPickerFor = null)
            is FileManagerIntent.RequestDelete -> state.copy(pendingDelete = intent.confirmation)
            FileManagerIntent.DismissDelete -> state.copy(pendingDelete = null)
            is FileManagerIntent.ChangeSort -> {
                val browse = state.browse ?: return state
                state.copy(browse = browse.copy(sort = intent.sort, entries = sortEntries(browse.entries, intent.sort)))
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
                    entries = sortEntries(entries.orEmpty(), browse.sort),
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
        fun sortEntries(
            entries: List<FileNode>,
            sort: FileSort,
        ): List<FileNode> {
            val sorted =
                when (sort) {
                    FileSort.NAME -> entries.sortedBy { it.name.lowercase() }
                    FileSort.SIZE -> entries.sortedByDescending { it.sizeBytes }
                    FileSort.MODIFIED -> entries.sortedByDescending { it.lastModifiedMs }
                }
            return sorted.sortedByDescending { it.isDirectory }
        }
    }
}
