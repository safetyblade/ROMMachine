package com.swordfish.lemuroid.lib.saves.safesave

import java.security.MessageDigest
import java.util.UUID

/**
 * SAVE-A01 first activation — local SafeSave metadata model.
 *
 * Identity rule (from JR01 architecture and issue #290): a save group is bound
 * only to an immutable cartridge UUID supplied explicitly by the caller.
 * Ownership is never inferred from a bare filename, a game title, or a
 * savedata directory name.
 */
enum class SafeSaveVerificationState {
    STAGED,
    VERIFIED,
    FAILED,
}

/**
 * Why a snapshot was captured, recorded at capture time (B3-10 persistence
 * extension). The names deliberately mirror the app layer's BackupOrigin so
 * the host adapter's mapping is by name and total. A snapshot written before
 * this extension existed records no origin (null) — consumers must surface
 * that honestly rather than guess one.
 */
enum class SafeSaveCaptureOrigin {
    IMPORT_SAFETY,
    MANUAL_CAPTURE,
    PRE_RESTORE,
}

/** Decode a persisted origin name. Unknown or absent names decode to null, never to a guessed origin. */
fun decodeCaptureOrigin(name: String?): SafeSaveCaptureOrigin? =
    SafeSaveCaptureOrigin.entries.firstOrNull { it.name == name }

data class SafeSaveFileRecord(
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
)

/**
 * The single aggregate SHA-256 recorded for a snapshot (B3-10): SHA-256 over
 * the snapshot's file records in relative-path order, each contributing its
 * path, size and per-file hash. A pure function of the recorded file list, so
 * verification can recompute it from the record alone.
 */
fun aggregateSha256(files: List<SafeSaveFileRecord>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    files.sortedBy { it.relativePath }.forEach { file ->
        digest.update("${file.relativePath}\n${file.sizeBytes}\n${file.sha256}\n".toByteArray(Charsets.UTF_8))
    }
    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

data class SafeSaveSnapshotRecord(
    val snapshotId: String,
    val cartridgeUuid: String,
    val platform: String,
    val engineId: String,
    val engineVersion: String,
    val saveType: String,
    val groupName: String,
    val saveTimestamp: Long,
    val captureTime: Long,
    val verificationState: SafeSaveVerificationState,
    val totalBytes: Long,
    val fileCount: Int,
    val files: List<SafeSaveFileRecord>,
    // B3-10 persistence extension. All three are null on records written
    // before the extension: origin unrecorded, no source import, and no
    // recorded aggregate hash. They are never back-filled by guessing.
    val origin: SafeSaveCaptureOrigin? = null,
    val sourceImportId: String? = null,
    val aggregateSha256: String? = null,
)

/**
 * One completed save-import run, recorded by the host import service when a
 * run reaches a terminal stage (B3-10). [outcome] is the terminal
 * SaveImportStage name from the app layer's workflow, stored as a string so
 * this layer stays free of app dependencies; the host adapter decodes it and
 * refuses to surface a record whose outcome it cannot decode.
 */
data class SafeSaveImportRecord(
    val importId: String,
    val cartridgeUuid: String,
    val fileName: String,
    val formatId: String?,
    val outcome: String,
    val completedAt: Long,
    val safetySnapshotId: String?,
    val candidateSha256: String,
    val targetProfileId: String,
)

data class SafeSaveJournalRecord(
    val opId: String,
    val kind: String,
    val snapshotId: String?,
    val stage: String,
    val result: String,
    val timestamp: Long,
)

/** Metadata index. Save bytes never live in index rows; they live on disk. */
interface SafeSaveIndex {
    fun registerCapture(
        snapshot: SafeSaveSnapshotRecord,
        completion: SafeSaveJournalRecord,
    )

    fun snapshot(snapshotId: String): SafeSaveSnapshotRecord?

    fun snapshotsForCartridge(cartridgeUuid: String): List<SafeSaveSnapshotRecord>

    fun snapshotsForGroup(groupName: String): List<SafeSaveSnapshotRecord>

    fun appendJournal(record: SafeSaveJournalRecord)

    fun journal(): List<SafeSaveJournalRecord>

    /**
     * Every recorded snapshot, any cartridge. Defaulted so indexes written
     * before the B3-10 extension keep compiling and behaving as before (they
     * enumerate nothing); the Room index overrides this with a real query.
     */
    fun allSnapshots(): List<SafeSaveSnapshotRecord> = emptyList()

    /**
     * Record one completed import run. Defaulted no-op for pre-extension
     * indexes; the Room index overrides this with real persistence. Callers
     * that need the record to survive must use an index that overrides it.
     */
    fun registerImport(record: SafeSaveImportRecord) = Unit

    /** Every recorded import run. Defaulted empty for pre-extension indexes. */
    fun imports(): List<SafeSaveImportRecord> = emptyList()
}

fun requireCartridgeUuid(value: String): String {
    val parsed =
        try {
            UUID.fromString(value)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Cartridge identity must be an immutable UUID", error)
        }
    require(parsed.toString() == value.lowercase()) { "Cartridge UUID must be canonical" }
    return value.lowercase()
}
