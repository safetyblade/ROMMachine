package com.swordfish.lemuroid.app.shared.saves

// B2-10 SafeSave Manager: the product layer over PREP-04's SaveImportWorkflow and
// the SafeSave store records. This file is pure logic over recorded data: it
// indexes the backups and imports the workflow/store layer already recorded, and
// it plans restores. It performs no file IO and no native work.
//
// Adapter boundary: the PSP savedata NATIVE adapter is Codex ENG-02 work and is
// NOT implemented here. Nothing in this layer knows how a console's savedata is
// read or written — a restore plan is data (an ordered step list plus the backup
// identity), and whichever adapter ENG-02 delivers executes the APPLY step behind
// the BackupValidator seam. Validation here runs against the recorded metadata
// (hash, size, verification flag) exactly as the store recorded it.

/** Where a backup came from. PRE_RESTORE backups are the mandatory safety snapshot taken before a restore. */
enum class BackupOrigin {
    IMPORT_SAFETY,
    MANUAL_CAPTURE,
    PRE_RESTORE,

    /**
     * The store record predates origin recording (B3-10): its origin was
     * never recorded and is not guessed. Such backups stay listed, but with
     * no recorded aggregate hash the recorded-evidence validator refuses
     * restore planning for them until a re-verification pass records one.
     */
    UNRECORDED,
}

/**
 * One recorded backup / restore point, derived from the workflow's and store's
 * records: which cartridge, when, from which import (null for manual captures),
 * and the size/hash exactly as recorded at capture time.
 */
data class BackupRecord(
    val backupId: String,
    val cartridgeId: String,
    val createdAt: Long,
    val origin: BackupOrigin,
    val sourceImportId: String?,
    val sizeBytes: Long,
    val sha256: String,
    val verified: Boolean,
)

/** One recorded import attempt and its outcome, mirroring the workflow's terminal stage. */
data class ImportHistoryRecord(
    val importId: String,
    val cartridgeId: String,
    val fileName: String,
    val formatId: String?,
    val outcome: SaveImportStage,
    val completedAt: Long,
    val safetyBackupId: String?,
)

/** All backups for one cartridge, newest first. */
data class CartridgeBackups(
    val cartridgeId: String,
    val backups: List<BackupRecord>,
    val totalBytes: Long,
    val latestBackupAt: Long?,
)

/** One import-history row as the product surface shows it: the record plus its live rollback availability. */
data class ImportHistoryEntry(
    val record: ImportHistoryRecord,
    val safetyBackup: BackupRecord?,
    val rollbackAvailable: Boolean,
)

/** The backup library: a per-cartridge index over every recorded backup and import. */
data class BackupLibrary(
    val cartridges: List<CartridgeBackups>,
    val imports: List<ImportHistoryRecord>,
) {
    fun backupsFor(cartridgeId: String): List<BackupRecord> =
        cartridges.firstOrNull { it.cartridgeId == cartridgeId }?.backups ?: emptyList()

    fun backup(backupId: String): BackupRecord? =
        cartridges.asSequence().flatMap { it.backups.asSequence() }.firstOrNull { it.backupId == backupId }

    /**
     * Import history view model, newest first. Rollback is available only when the
     * import's safety backup is still in the library — availability is derived
     * from the live index, never stored on the history record itself.
     */
    fun importHistory(): List<ImportHistoryEntry> =
        imports.map { record ->
            val safety = record.safetyBackupId?.let { backup(it) }
            ImportHistoryEntry(
                record = record,
                safetyBackup = safety,
                rollbackAvailable = record.outcome == SaveImportStage.COMMITTED && safety != null,
            )
        }
}

object SafeSaveLibrary {
    fun build(
        backups: List<BackupRecord>,
        imports: List<ImportHistoryRecord>,
    ): BackupLibrary {
        val cartridges =
            backups
                .groupBy { it.cartridgeId }
                .map { (cartridgeId, cartridgeBackups) ->
                    val sorted = cartridgeBackups.sortedByDescending { it.createdAt }
                    CartridgeBackups(
                        cartridgeId = cartridgeId,
                        backups = sorted,
                        totalBytes = sorted.sumOf { it.sizeBytes },
                        latestBackupAt = sorted.firstOrNull()?.createdAt,
                    )
                }.sortedBy { it.cartridgeId }
        return BackupLibrary(cartridges, imports.sortedByDescending { it.completedAt })
    }
}

/** Returns null when the backup passes, or the refusal reason when it does not. */
fun interface BackupValidator {
    fun validate(backup: BackupRecord): String?
}

/**
 * The recorded-evidence validator: a backup is restorable only when the store
 * recorded it verified, with a full SHA-256 and a non-empty payload. An adapter
 * (ENG-02) may add on-disk re-verification behind the same seam later.
 */
object RecordedBackupValidator : BackupValidator {
    override fun validate(backup: BackupRecord): String? =
        when {
            !backup.verified -> "Backup ${backup.backupId} is not recorded as verified"
            backup.sha256.length != SHA256_HEX_LENGTH || !backup.sha256.all { it in '0'..'9' || it in 'a'..'f' } ->
                "Backup ${backup.backupId} has no valid recorded SHA-256"
            backup.sizeBytes <= 0 -> "Backup ${backup.backupId} records an empty payload"
            else -> null
        }

    private const val SHA256_HEX_LENGTH = 64
}

enum class RestoreStep {
    /** Mandatory first step (PREP-04's rule): snapshot current state before anything is overwritten. */
    SAFETY_BACKUP_CURRENT_STATE,
    VALIDATE_BACKUP,
    APPLY_BACKUP,
    VERIFY_RESTORED,
}

/** A validated restore plan. Executing APPLY_BACKUP is the native adapter's job (ENG-02), not this layer's. */
data class RestorePlan(
    val targetCartridgeId: String,
    val backup: BackupRecord,
    val steps: List<RestoreStep>,
)

sealed interface RestorePlanResult {
    data class Planned(
        val plan: RestorePlan,
    ) : RestorePlanResult

    data class Refused(
        val reason: String,
    ) : RestorePlanResult
}

class RestorePlanner(
    private val validator: BackupValidator = RecordedBackupValidator,
) {
    fun plan(
        library: BackupLibrary,
        backupId: String,
    ): RestorePlanResult {
        val backup = library.backup(backupId) ?: return RestorePlanResult.Refused("No backup with id $backupId")
        validator.validate(backup)?.let { return RestorePlanResult.Refused(it) }
        return RestorePlanResult.Planned(
            RestorePlan(
                targetCartridgeId = backup.cartridgeId,
                backup = backup,
                // The safety backup of current state always precedes the apply step:
                // a restore can itself be rolled back, exactly as PREP-04 requires
                // for imports.
                steps =
                    listOf(
                        RestoreStep.SAFETY_BACKUP_CURRENT_STATE,
                        RestoreStep.VALIDATE_BACKUP,
                        RestoreStep.APPLY_BACKUP,
                        RestoreStep.VERIFY_RESTORED,
                    ),
            ),
        )
    }
}
