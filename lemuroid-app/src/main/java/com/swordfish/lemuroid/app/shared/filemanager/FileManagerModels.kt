package com.swordfish.lemuroid.app.shared.filemanager

import kotlinx.serialization.Serializable

/**
 * FM-01 shared File Manager — storage model (pure, no Android imports).
 *
 * One file-management capability for the whole product: CARTVAULT, Cartridge
 * Management, SafeSave, Firmware/BIOS, Settings/Storage and PC-FINAL all browse
 * and operate through this model and the [FileOperationEngine], never through
 * per-screen file browsers.
 *
 * Storage is classified honestly. A location is one of:
 * - [StorageKind.USER_SELECTED]: reached through a user grant (SAF tree/document
 *   URI with a persisted permission). Readable/writable only as the grant allows.
 * - [StorageKind.APP_PRIVATE]: app-managed private storage.
 * - [StorageKind.ENGINE_VIRTUAL]: engine-managed virtual storage, exposed only
 *   through the responsible engine adapter — never raw filesystem access.
 * - [StorageKind.PROTECTED]: visible for context, never a source for destructive
 *   operations and never a destination.
 *
 * No hard-coded device paths exist in this layer: locations are opaque ids the
 * hosting provider resolves.
 */
enum class StorageKind {
    USER_SELECTED,
    APP_PRIVATE,
    ENGINE_VIRTUAL,
    PROTECTED,
}

data class StorageLocation(
    val id: String,
    val displayName: String,
    val kind: StorageKind,
    val readable: Boolean,
    val writable: Boolean,
    /** Null when the provider cannot report free space; space checks are skipped, never faked. */
    val availableBytes: Long? = null,
) {
    val destructiveSourceAllowed: Boolean
        get() = kind != StorageKind.PROTECTED && kind != StorageKind.ENGINE_VIRTUAL

    val destinationAllowed: Boolean
        get() = writable && kind != StorageKind.PROTECTED
}

/** A file or folder inside a [StorageLocation]. [path] is provider-relative, never a device path. */
data class FileNode(
    val locationId: String,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()

    fun childPath(childName: String): String = if (path.isEmpty()) childName else "$path/$childName"

    fun parentPath(): String = path.substringBeforeLast('/', "")
}

@Serializable
enum class FileOperationKind {
    COPY,
    MOVE,
    RENAME,
    CREATE_FOLDER,
    DELETE,
    IMPORT,
}

/** Structured failure: screens render [code] + [message]; nothing fails as a bare boolean. */
@Serializable
enum class FileErrorCode {
    SOURCE_NOT_FOUND,
    SOURCE_NOT_READABLE,
    DESTINATION_NOT_WRITABLE,
    DESTINATION_PROTECTED,
    DESTINATION_INSIDE_SOURCE,
    NAME_COLLISION,
    INSUFFICIENT_SPACE,
    CONFIRMATION_REQUIRED,
    CONFIRMATION_MISMATCH,
    VERIFICATION_FAILED,
    CANCELLED,
    PROVIDER_FAILURE,
    UNSUPPORTED_CONTENT,
}

@Serializable
data class FileOperationError(
    val code: FileErrorCode,
    val message: String,
)

/**
 * Delete is destructive: the engine refuses to run it without a
 * [DeleteConfirmation] whose token was issued for exactly these targets
 * (the W3-00 confirmation pattern; adopting the literal W3-00 components is an
 * integration step recorded in DELIVERABLE-FM-01).
 */
data class DeleteConfirmation(
    val token: String,
    val targetPaths: List<String>,
)

/** Phase of a staged transfer at the moment it stopped; drives resume/rollback. */
@Serializable
enum class TransferPhase {
    STAGING,
    VERIFYING,
    COMMITTING,
    REMOVING_SOURCE,
}

/**
 * Record of an operation that stopped before safe commit. The original data is
 * preserved by construction (a source is removed only after its staged copy is
 * verified and committed); this record describes how to finish or undo the rest.
 */
@Serializable
data class IncompleteOperation(
    val operationId: String,
    val kind: FileOperationKind,
    val phase: TransferPhase,
    val sourceLocationId: String,
    val sourcePath: String,
    /** Location holding the staging file and the destination (staging is a sibling of the target). */
    val destinationLocationId: String,
    val stagingPath: String?,
    val destinationPath: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String?,
    val error: FileOperationError,
    val displacedPath: String? = null,
    val displacedSha256: String? = null,
)

@Serializable
enum class OperationOutcome {
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

/** One entry in the recent-operations log shown by File Manager Home. */
@Serializable
data class OperationRecord(
    val operationId: String,
    val kind: FileOperationKind,
    val summary: String,
    val outcome: OperationOutcome,
    val finishedAtMs: Long,
    val error: FileOperationError? = null,
    val incomplete: IncompleteOperation? = null,
)

/** How an [IncompleteOperation] can be recovered. */
sealed interface RecoveryPlan {
    /** The staged copy is intact and verified: commit it, then finish the source removal for moves. */
    data class ResumeCommit(
        val incomplete: IncompleteOperation,
    ) : RecoveryPlan

    /** The staged copy is missing or unverified: discard it and re-run the transfer from the preserved source. */
    data class RestartTransfer(
        val incomplete: IncompleteOperation,
    ) : RecoveryPlan

    /** Discard the staged copy; the destination keeps no trace and the source stays untouched. */
    data class Rollback(
        val incomplete: IncompleteOperation,
    ) : RecoveryPlan
}
