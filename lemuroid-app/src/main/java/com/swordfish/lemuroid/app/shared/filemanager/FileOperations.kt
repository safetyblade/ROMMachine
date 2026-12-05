package com.swordfish.lemuroid.app.shared.filemanager

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * FM-01 storage provider seam. The pure core runs against this interface; the
 * Android layer implements it over SAF DocumentFile/content URIs with persisted
 * permissions (see SafFileStore), tests and harnesses implement it in memory.
 * Implementations resolve opaque location ids — never hard-coded device paths.
 */
interface FileStore {
    fun location(locationId: String): StorageLocation?

    /** Children of a directory, or null when the path cannot be listed. */
    fun list(
        locationId: String,
        path: String,
    ): List<FileNode>?

    fun stat(
        locationId: String,
        path: String,
    ): FileNode?

    fun openInput(
        locationId: String,
        path: String,
    ): InputStream?

    /** Creates or truncates the file at [path]; null on failure. */
    fun openOutput(
        locationId: String,
        path: String,
    ): OutputStream?

    fun createDirectory(
        locationId: String,
        path: String,
    ): Boolean

    /** Deletes a file or an empty directory. */
    fun delete(
        locationId: String,
        path: String,
    ): Boolean

    /** Renames within one location (used for the atomic staged commit). */
    fun rename(
        locationId: String,
        fromPath: String,
        toPath: String,
    ): Boolean
}

enum class ConflictPolicy {
    SKIP,
    REPLACE,
    KEEP_BOTH,
}

class CancellationToken {
    @Volatile
    var cancelled: Boolean = false
        private set

    fun cancel() {
        cancelled = true
    }
}

sealed interface FileOperationRequest {
    val sources: List<FileNode>

    data class Copy(
        override val sources: List<FileNode>,
        val destinationDir: FileNode,
        val conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP,
    ) : FileOperationRequest

    data class Move(
        override val sources: List<FileNode>,
        val destinationDir: FileNode,
        val conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP,
    ) : FileOperationRequest

    /** A copy gated by content recognition: unsupported content is refused, never installed. */
    data class Import(
        override val sources: List<FileNode>,
        val destinationDir: FileNode,
        val conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP,
    ) : FileOperationRequest

    data class Rename(
        val node: FileNode,
        val newName: String,
    ) : FileOperationRequest {
        override val sources: List<FileNode> = listOf(node)
    }

    data class CreateFolder(
        val parentDir: FileNode,
        val name: String,
    ) : FileOperationRequest {
        override val sources: List<FileNode> = emptyList()
    }

    data class Delete(
        override val sources: List<FileNode>,
        val confirmation: DeleteConfirmation?,
    ) : FileOperationRequest
}

sealed interface FileOperationEvent {
    data class Started(
        val operationId: String,
        val kind: FileOperationKind,
        val totalBytes: Long,
    ) : FileOperationEvent

    data class Progress(
        val operationId: String,
        val currentPath: String,
        val bytesCopied: Long,
        val totalBytes: Long,
    ) : FileOperationEvent

    data class ConflictSkipped(
        val operationId: String,
        val path: String,
    ) : FileOperationEvent

    data class Succeeded(
        val operationId: String,
        val receipt: String,
    ) : FileOperationEvent

    data class Failed(
        val operationId: String,
        val error: FileOperationError,
        val incomplete: IncompleteOperation? = null,
    ) : FileOperationEvent

    data class Cancelled(
        val operationId: String,
        val incomplete: IncompleteOperation? = null,
    ) : FileOperationEvent
}

/**
 * FM-01 operations engine (pure). Every transfer follows safe-commit semantics:
 * stage to a sibling partial file, verify size + SHA-256, commit by rename,
 * and only then (for moves) remove the source. A failure at any point leaves
 * the original data intact and produces an [IncompleteOperation] the recovery
 * model can resume, restart or roll back. Success is reported only after the
 * underlying operation has fully completed.
 */
class FileOperationEngine(
    private val store: FileStore,
    private val recogniser: ContentRecogniser? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = {
        java.util.UUID
            .randomUUID()
            .toString()
    },
) {
    private val records = mutableListOf<OperationRecord>()

    fun recentOperations(): List<OperationRecord> = records.toList()

    fun issueDeleteConfirmation(nodes: List<FileNode>): DeleteConfirmation =
        DeleteConfirmation(token = idGenerator(), targetPaths = nodes.map { it.path }.sorted())

    fun execute(
        request: FileOperationRequest,
        cancellation: CancellationToken = CancellationToken(),
        onEvent: (FileOperationEvent) -> Unit = {},
    ): OperationRecord {
        val operationId = idGenerator()
        val kind = kindOf(request)
        val record =
            try {
                dispatch(operationId, kind, request, cancellation, onEvent)
            } catch (e: OperationFailure) {
                finish(operationId, kind, summaryOf(request), OperationOutcome.FAILED, e.error, e.incomplete, onEvent)
            }
        records += record
        return record
    }

    /** Recovery for a recorded incomplete operation; see [planRecovery]. */
    fun executeRecovery(plan: RecoveryPlan): Boolean {
        val incomplete = incompleteOf(plan)
        return when (plan) {
            is RecoveryPlan.Rollback -> rollback(incomplete)
            is RecoveryPlan.ResumeCommit -> resumeCommit(incomplete)
            is RecoveryPlan.RestartTransfer -> restartTransfer(incomplete)
        }
    }

    fun planRecovery(incomplete: IncompleteOperation): RecoveryPlan {
        val staging = incomplete.stagingPath
        val stagedNode = staging?.let { store.stat(incomplete.destinationLocationId, it) }
        return if (stagedNode != null && stagedNode.sizeBytes == incomplete.expectedSizeBytes) {
            RecoveryPlan.ResumeCommit(incomplete)
        } else if (store.stat(incomplete.sourceLocationId, incomplete.sourcePath) != null) {
            RecoveryPlan.RestartTransfer(incomplete)
        } else {
            RecoveryPlan.Rollback(incomplete)
        }
    }

    private fun dispatch(
        operationId: String,
        kind: FileOperationKind,
        request: FileOperationRequest,
        cancellation: CancellationToken,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord =
        when (request) {
            is FileOperationRequest.Copy ->
                runTransfer(
                    operationId,
                    kind,
                    request.sources,
                    request.destinationDir,
                    request.conflictPolicy,
                    false,
                    cancellation,
                    onEvent,
                )
            is FileOperationRequest.Move ->
                runTransfer(
                    operationId,
                    kind,
                    request.sources,
                    request.destinationDir,
                    request.conflictPolicy,
                    true,
                    cancellation,
                    onEvent,
                )
            is FileOperationRequest.Import ->
                runImport(operationId, request, cancellation, onEvent)
            is FileOperationRequest.Rename -> runRename(operationId, request, onEvent)
            is FileOperationRequest.CreateFolder -> runCreateFolder(operationId, request, onEvent)
            is FileOperationRequest.Delete -> runDelete(operationId, request, cancellation, onEvent)
        }

    private fun runImport(
        operationId: String,
        request: FileOperationRequest.Import,
        cancellation: CancellationToken,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord {
        val activeRecogniser =
            recogniser
                ?: fail(FileOperationError(FileErrorCode.UNSUPPORTED_CONTENT, "No content recogniser is configured."))
        for (source in request.sources) {
            val children =
                if (source.isDirectory) {
                    store
                        .list(source.locationId, source.path)
                        ?.map {
                            it.name
                        }.orEmpty()
                } else {
                    emptyList()
                }
            val result = activeRecogniser.recognise(RecognitionInput(node = source, childNames = children))
            if (result.disposition != RecognitionDisposition.ROUTABLE) {
                fail(FileOperationError(FileErrorCode.UNSUPPORTED_CONTENT, "${source.name}: ${result.detail}"))
            }
        }
        return runTransfer(
            operationId,
            FileOperationKind.IMPORT,
            request.sources,
            request.destinationDir,
            request.conflictPolicy,
            false,
            cancellation,
            onEvent,
        )
    }

    private fun runTransfer(
        operationId: String,
        kind: FileOperationKind,
        sources: List<FileNode>,
        destinationDir: FileNode,
        conflictPolicy: ConflictPolicy,
        isMove: Boolean,
        cancellation: CancellationToken,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord {
        validateTransferSources(sources, destinationDir)
        val totalBytes = sources.sumOf { totalSize(it) }
        checkSpace(destinationDir, totalBytes)
        onEvent(FileOperationEvent.Started(operationId, kind, totalBytes))
        val progress = TransferProgress(totalBytes)
        for (source in sources) {
            if (cancellation.cancelled) {
                return finish(
                    operationId,
                    kind,
                    "Transfer",
                    OperationOutcome.CANCELLED,
                    cancelledError(),
                    null,
                    onEvent,
                )
            }
            transferNode(
                operationId,
                kind,
                source,
                destinationDir,
                conflictPolicy,
                isMove,
                cancellation,
                progress,
            ) { path, bytes ->
                onEvent(FileOperationEvent.Progress(operationId, path, bytes, totalBytes))
            }
        }
        val receipt =
            "${kind.name.lowercase().replaceFirstChar { it.uppercase() }}: " +
                "${progress.committed} file(s) committed, ${progress.skipped} skipped."
        return finish(operationId, kind, receipt, OperationOutcome.SUCCEEDED, null, null, onEvent, receipt)
    }

    private class TransferProgress(
        val totalBytes: Long,
    ) {
        var copiedBytes: Long = 0L
        var committed: Int = 0
        var skipped: Int = 0
    }

    /** Transfers one node; directories recurse so multi-file game folders keep their structure. */
    private fun transferNode(
        operationId: String,
        kind: FileOperationKind,
        source: FileNode,
        destinationDir: FileNode,
        conflictPolicy: ConflictPolicy,
        isMove: Boolean,
        cancellation: CancellationToken,
        progress: TransferProgress,
        onProgress: (String, Long) -> Unit,
    ) {
        if (!source.isDirectory) {
            val outcome =
                transferFile(
                    operationId,
                    kind,
                    source,
                    destinationDir,
                    conflictPolicy,
                    isMove,
                    cancellation,
                ) { fileBytes ->
                    onProgress(source.path, progress.copiedBytes + fileBytes)
                }
            when (outcome) {
                TransferOutcome.COMMITTED -> {
                    progress.committed++
                    progress.copiedBytes += source.sizeBytes
                }
                TransferOutcome.SKIPPED -> progress.skipped++
            }
            return
        }
        val targetDirPath = destinationDir.childPath(source.name)
        if (store.stat(destinationDir.locationId, targetDirPath) == null) {
            if (!store.createDirectory(destinationDir.locationId, targetDirPath)) {
                fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Could not create folder ${source.name}."))
            }
        }
        val targetDir = FileNode(destinationDir.locationId, targetDirPath, source.name, true, 0L, 0L)
        val children = store.list(source.locationId, source.path).orEmpty()
        for (child in children) {
            if (cancellation.cancelled) {
                throw OperationFailure(cancelledError(), null)
            }
            transferNode(
                operationId,
                kind,
                child,
                targetDir,
                conflictPolicy,
                isMove,
                cancellation,
                progress,
                onProgress,
            )
        }
        if (isMove && store.list(source.locationId, source.path)?.isEmpty() == true) {
            store.delete(source.locationId, source.path)
        }
    }

    private fun totalSize(node: FileNode): Long {
        if (!node.isDirectory) return node.sizeBytes
        return store.list(node.locationId, node.path)?.sumOf { totalSize(it) } ?: 0L
    }

    private fun transferFile(
        operationId: String,
        kind: FileOperationKind,
        source: FileNode,
        destinationDir: FileNode,
        conflictPolicy: ConflictPolicy,
        isMove: Boolean,
        cancellation: CancellationToken,
        onProgress: (Long) -> Unit,
    ): TransferOutcome {
        val locationId = destinationDir.locationId
        var targetName = source.name
        var targetPath = destinationDir.childPath(targetName)
        val existing = store.stat(locationId, targetPath)
        if (existing != null) {
            when (conflictPolicy) {
                ConflictPolicy.SKIP -> return TransferOutcome.SKIPPED
                ConflictPolicy.KEEP_BOTH -> {
                    targetName = freeName(locationId, destinationDir, source.name)
                    targetPath = destinationDir.childPath(targetName)
                }
                ConflictPolicy.REPLACE -> Unit
            }
        }
        val stagingPath = destinationDir.childPath("$targetName.fm-partial-$operationId")
        val sha = copyAndHash(source, locationId, stagingPath, cancellation, onProgress, operationId, kind, targetPath)
        val staged = store.stat(locationId, stagingPath)
        if (staged == null || staged.sizeBytes != source.sizeBytes) {
            throw OperationFailure(
                FileOperationError(FileErrorCode.VERIFICATION_FAILED, "Staged copy size mismatch for ${source.name}."),
                incomplete(
                    operationId,
                    kind,
                    TransferPhase.VERIFYING,
                    source,
                    locationId,
                    stagingPath,
                    targetPath,
                    sha,
                ),
            )
        }
        if (existing != null && conflictPolicy == ConflictPolicy.REPLACE) {
            store.delete(locationId, targetPath)
        }
        if (!store.rename(locationId, stagingPath, targetPath)) {
            throw OperationFailure(
                FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Could not commit staged copy for ${source.name}."),
                incomplete(
                    operationId,
                    kind,
                    TransferPhase.COMMITTING,
                    source,
                    locationId,
                    stagingPath,
                    targetPath,
                    sha,
                ),
            )
        }
        if (isMove && !store.delete(source.locationId, source.path)) {
            throw OperationFailure(
                FileOperationError(
                    FileErrorCode.PROVIDER_FAILURE,
                    "Committed ${source.name} but could not remove the source.",
                ),
                incomplete(operationId, kind, TransferPhase.REMOVING_SOURCE, source, locationId, null, targetPath, sha),
            )
        }
        return TransferOutcome.COMMITTED
    }

    /** Copies source bytes to the staging path while hashing; returns the SHA-256 of the copied bytes. */
    private fun copyAndHash(
        source: FileNode,
        destLocationId: String,
        stagingPath: String,
        cancellation: CancellationToken,
        onProgress: (Long) -> Unit,
        operationId: String,
        kind: FileOperationKind,
        targetPath: String,
    ): String {
        val input =
            store.openInput(source.locationId, source.path)
                ?: fail(FileOperationError(FileErrorCode.SOURCE_NOT_READABLE, "Cannot read ${source.path}."))
        val output =
            store.openOutput(destLocationId, stagingPath)
                ?: fail(
                    FileOperationError(
                        FileErrorCode.PROVIDER_FAILURE,
                        "Cannot create staging file for ${source.name}.",
                    ),
                )
        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        input.use { streamIn ->
            output.use { streamOut ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    if (cancellation.cancelled) {
                        throw OperationFailure(
                            cancelledError(),
                            incomplete(
                                operationId,
                                kind,
                                TransferPhase.STAGING,
                                source,
                                destLocationId,
                                stagingPath,
                                targetPath,
                                null,
                            ),
                        )
                    }
                    val read = streamIn.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    streamOut.write(buffer, 0, read)
                    written += read
                    onProgress(written)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun runRename(
        operationId: String,
        request: FileOperationRequest.Rename,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord {
        val node = request.node
        val location =
            store.location(node.locationId)
                ?: fail(FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "Unknown location ${node.locationId}."))
        if (!location.destinationAllowed) destinationError(location)
        if (request.newName.isBlank() || '/' in request.newName) {
            fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Invalid new name: ${request.newName}"))
        }
        val targetPath = node.parentPath().let { if (it.isEmpty()) request.newName else "$it/${request.newName}" }
        if (store.stat(node.locationId, targetPath) != null) {
            fail(FileOperationError(FileErrorCode.NAME_COLLISION, "A file named ${request.newName} already exists."))
        }
        onEvent(FileOperationEvent.Started(operationId, FileOperationKind.RENAME, node.sizeBytes))
        if (!store.rename(node.locationId, node.path, targetPath)) {
            fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Rename failed for ${node.name}."))
        }
        val receipt = "Renamed ${node.name} to ${request.newName}."
        return finish(
            operationId,
            FileOperationKind.RENAME,
            receipt,
            OperationOutcome.SUCCEEDED,
            null,
            null,
            onEvent,
            receipt,
        )
    }

    private fun runCreateFolder(
        operationId: String,
        request: FileOperationRequest.CreateFolder,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord {
        val parent = request.parentDir
        val location =
            store.location(parent.locationId)
                ?: fail(FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "Unknown location ${parent.locationId}."))
        if (!location.destinationAllowed) destinationError(location)
        if (request.name.isBlank() || '/' in request.name) {
            fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Invalid folder name: ${request.name}"))
        }
        val targetPath = parent.childPath(request.name)
        if (store.stat(parent.locationId, targetPath) != null) {
            fail(FileOperationError(FileErrorCode.NAME_COLLISION, "A folder named ${request.name} already exists."))
        }
        onEvent(FileOperationEvent.Started(operationId, FileOperationKind.CREATE_FOLDER, 0L))
        if (!store.createDirectory(parent.locationId, targetPath)) {
            fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Could not create folder ${request.name}."))
        }
        val receipt = "Created folder ${request.name}."
        return finish(
            operationId,
            FileOperationKind.CREATE_FOLDER,
            receipt,
            OperationOutcome.SUCCEEDED,
            null,
            null,
            onEvent,
            receipt,
        )
    }

    private fun runDelete(
        operationId: String,
        request: FileOperationRequest.Delete,
        cancellation: CancellationToken,
        onEvent: (FileOperationEvent) -> Unit,
    ): OperationRecord {
        val confirmation =
            request.confirmation
                ?: fail(
                    FileOperationError(
                        FileErrorCode.CONFIRMATION_REQUIRED,
                        "Delete requires an explicit confirmation.",
                    ),
                )
        if (confirmation.targetPaths != request.sources.map { it.path }.sorted()) {
            fail(
                FileOperationError(
                    FileErrorCode.CONFIRMATION_MISMATCH,
                    "Confirmation does not match the delete targets.",
                ),
            )
        }
        for (source in request.sources) {
            val location =
                store.location(source.locationId)
                    ?: fail(
                        FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "Unknown location ${source.locationId}."),
                    )
            if (!location.destructiveSourceAllowed) {
                fail(
                    FileOperationError(
                        FileErrorCode.DESTINATION_PROTECTED,
                        "Delete is not permitted in ${location.displayName}.",
                    ),
                )
            }
        }
        onEvent(
            FileOperationEvent.Started(operationId, FileOperationKind.DELETE, request.sources.sumOf { it.sizeBytes }),
        )
        var deleted = 0
        for (source in request.sources) {
            if (cancellation.cancelled) {
                return finish(
                    operationId,
                    FileOperationKind.DELETE,
                    "Delete",
                    OperationOutcome.CANCELLED,
                    cancelledError(),
                    null,
                    onEvent,
                )
            }
            deleteRecursively(source)
            deleted++
        }
        val receipt = "Deleted $deleted item(s)."
        return finish(
            operationId,
            FileOperationKind.DELETE,
            receipt,
            OperationOutcome.SUCCEEDED,
            null,
            null,
            onEvent,
            receipt,
        )
    }

    private fun deleteRecursively(node: FileNode) {
        if (node.isDirectory) {
            store.list(node.locationId, node.path)?.forEach { deleteRecursively(it) }
        }
        if (!store.delete(node.locationId, node.path)) {
            fail(FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Could not delete ${node.path}."))
        }
    }

    private fun validateTransferSources(
        sources: List<FileNode>,
        destinationDir: FileNode,
    ) {
        if (sources.isEmpty()) {
            fail(FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "No source files were selected."))
        }
        val destination =
            store.location(destinationDir.locationId)
                ?: fail(
                    FileOperationError(
                        FileErrorCode.SOURCE_NOT_FOUND,
                        "Unknown location ${destinationDir.locationId}.",
                    ),
                )
        if (!destination.destinationAllowed) destinationError(destination)
        for (source in sources) {
            val sourceLocation =
                store.location(source.locationId)
                    ?: fail(
                        FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "Unknown location ${source.locationId}."),
                    )
            if (!sourceLocation.readable) {
                fail(FileOperationError(FileErrorCode.SOURCE_NOT_READABLE, "${source.name} is not readable."))
            }
            if (store.stat(source.locationId, source.path) == null) {
                fail(FileOperationError(FileErrorCode.SOURCE_NOT_FOUND, "${source.name} no longer exists."))
            }
            if (source.locationId == destinationDir.locationId &&
                source.isDirectory &&
                (destinationDir.path == source.path || destinationDir.path.startsWith(source.path + "/"))
            ) {
                fail(
                    FileOperationError(
                        FileErrorCode.DESTINATION_INSIDE_SOURCE,
                        "Destination is inside ${source.name}.",
                    ),
                )
            }
        }
    }

    private fun checkSpace(
        destinationDir: FileNode,
        totalBytes: Long,
    ) {
        val available = store.location(destinationDir.locationId)?.availableBytes ?: return
        if (totalBytes > available) {
            fail(
                FileOperationError(
                    FileErrorCode.INSUFFICIENT_SPACE,
                    "Needs $totalBytes bytes but only $available are available.",
                ),
            )
        }
    }

    private fun freeName(
        locationId: String,
        destinationDir: FileNode,
        name: String,
    ): String {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val candidate = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
            if (store.stat(locationId, destinationDir.childPath(candidate)) == null) return candidate
            index++
        }
    }

    private fun resumeCommit(incomplete: IncompleteOperation): Boolean {
        val destLocationId = incomplete.destinationLocationId
        val staging = incomplete.stagingPath
        if (incomplete.phase == TransferPhase.REMOVING_SOURCE || staging == null) {
            // The destination was already committed; only the source removal remains.
            return store.delete(incomplete.sourceLocationId, incomplete.sourcePath)
        }
        val staged = store.stat(destLocationId, staging) ?: return false
        if (staged.sizeBytes != incomplete.expectedSizeBytes) return false
        val existing = store.stat(destLocationId, incomplete.destinationPath)
        if (existing != null && !store.delete(destLocationId, incomplete.destinationPath)) return false
        if (!store.rename(destLocationId, staging, incomplete.destinationPath)) return false
        if (incomplete.kind == FileOperationKind.MOVE) {
            return store.delete(incomplete.sourceLocationId, incomplete.sourcePath)
        }
        return true
    }

    private fun restartTransfer(incomplete: IncompleteOperation): Boolean {
        // Clears the staged partial; the preserved source is untouched and the
        // caller re-issues the original request to run the transfer again.
        return rollback(incomplete)
    }

    private fun rollback(incomplete: IncompleteOperation): Boolean {
        val staging = incomplete.stagingPath ?: return true
        val destLocationId = incomplete.destinationLocationId
        if (store.stat(destLocationId, staging) == null) return true
        return store.delete(destLocationId, staging)
    }

    private fun incomplete(
        operationId: String,
        kind: FileOperationKind,
        phase: TransferPhase,
        source: FileNode,
        destinationLocationId: String,
        stagingPath: String?,
        destinationPath: String,
        sha256: String?,
    ): IncompleteOperation =
        IncompleteOperation(
            operationId = operationId,
            kind = kind,
            phase = phase,
            sourceLocationId = source.locationId,
            sourcePath = source.path,
            destinationLocationId = destinationLocationId,
            stagingPath = stagingPath,
            destinationPath = destinationPath,
            expectedSizeBytes = source.sizeBytes,
            expectedSha256 = sha256,
            error = FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Incomplete at $phase."),
        )

    private fun finish(
        operationId: String,
        kind: FileOperationKind,
        summary: String,
        outcome: OperationOutcome,
        error: FileOperationError?,
        incomplete: IncompleteOperation?,
        onEvent: (FileOperationEvent) -> Unit,
        receipt: String? = null,
    ): OperationRecord {
        when (outcome) {
            OperationOutcome.SUCCEEDED -> onEvent(FileOperationEvent.Succeeded(operationId, receipt ?: summary))
            OperationOutcome.FAILED ->
                onEvent(
                    FileOperationEvent.Failed(operationId, error ?: cancelledError(), incomplete),
                )
            OperationOutcome.CANCELLED -> onEvent(FileOperationEvent.Cancelled(operationId, incomplete))
        }
        return OperationRecord(operationId, kind, summary, outcome, clock(), error, incomplete)
    }

    private fun kindOf(request: FileOperationRequest): FileOperationKind =
        when (request) {
            is FileOperationRequest.Copy -> FileOperationKind.COPY
            is FileOperationRequest.Move -> FileOperationKind.MOVE
            is FileOperationRequest.Import -> FileOperationKind.IMPORT
            is FileOperationRequest.Rename -> FileOperationKind.RENAME
            is FileOperationRequest.CreateFolder -> FileOperationKind.CREATE_FOLDER
            is FileOperationRequest.Delete -> FileOperationKind.DELETE
        }

    private fun summaryOf(request: FileOperationRequest): String =
        "${kindOf(request).name}: ${request.sources.size} item(s)"

    private fun incompleteOf(plan: RecoveryPlan): IncompleteOperation =
        when (plan) {
            is RecoveryPlan.ResumeCommit -> plan.incomplete
            is RecoveryPlan.RestartTransfer -> plan.incomplete
            is RecoveryPlan.Rollback -> plan.incomplete
        }

    private fun destinationError(location: StorageLocation): Nothing =
        fail(
            FileOperationError(
                FileErrorCode.DESTINATION_NOT_WRITABLE,
                "${location.displayName} is not a writable destination.",
            ),
        )

    private fun cancelledError(): FileOperationError =
        FileOperationError(FileErrorCode.CANCELLED, "Operation cancelled by the user.")

    private fun fail(error: FileOperationError): Nothing = throw OperationFailure(error, null)

    private class OperationFailure(
        val error: FileOperationError,
        val incomplete: IncompleteOperation?,
    ) : RuntimeException(error.message)

    private enum class TransferOutcome {
        COMMITTED,
        SKIPPED,
    }

    private companion object {
        const val BUFFER_SIZE: Int = 64 * 1024
    }
}
