package com.swordfish.lemuroid.lib.saves.safesave

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * SAVE-A01: separately versioned SafeSave metadata database.
 *
 * This is intentionally NOT a migration of [com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase]:
 * the main database stays at Room v13 untouched, so rollback of this feature
 * never requires a main-database downgrade.
 *
 * PENDING ARCHITECTURE APPROVAL: Daniel's approval of the separate-database
 * decision is still outstanding (see SAVE-A01 PR). This class does not claim it.
 */
@Entity(tableName = "safesave_snapshots", indices = [Index("cartridgeUuid"), Index("groupName")])
data class SafeSaveSnapshotEntity(
    @androidx.room.PrimaryKey val snapshotId: String,
    val cartridgeUuid: String,
    val platform: String,
    val engineId: String,
    val engineVersion: String,
    val saveType: String,
    val groupName: String,
    val saveTimestamp: Long,
    val captureTime: Long,
    val verificationState: String,
    val totalBytes: Long,
    val fileCount: Int,
    // B3-10 persistence extension (database v2). All nullable: rows written by
    // v1 have no recorded origin, source import or aggregate hash, and the
    // migration adds the columns without back-filling invented values.
    val origin: String? = null,
    val sourceImportId: String? = null,
    val aggregateSha256: String? = null,
)

/** One completed import run (B3-10), recorded by the host import service at a terminal stage. */
@Entity(tableName = "safesave_imports", indices = [Index("cartridgeUuid")])
data class SafeSaveImportEntity(
    @androidx.room.PrimaryKey val importId: String,
    val cartridgeUuid: String,
    val fileName: String,
    val formatId: String?,
    val outcome: String,
    val completedAt: Long,
    val safetySnapshotId: String?,
    val candidateSha256: String,
    val targetProfileId: String,
)

@Entity(
    tableName = "safesave_files",
    primaryKeys = ["snapshotId", "relativePath"],
    indices = [Index("snapshotId")],
)
data class SafeSaveFileEntity(
    val snapshotId: String,
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
)

@Entity(tableName = "safesave_journal")
data class SafeSaveJournalEntity(
    @androidx.room.PrimaryKey val opId: String,
    val kind: String,
    val snapshotId: String?,
    val stage: String,
    val result: String,
    val timestamp: Long,
)

@Dao
interface SafeSaveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSnapshot(entity: SafeSaveSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertFiles(files: List<SafeSaveFileEntity>)

    @Transaction
    fun registerSnapshot(
        snapshot: SafeSaveSnapshotEntity,
        files: List<SafeSaveFileEntity>,
        completion: SafeSaveJournalEntity,
    ) {
        check(!conflictingOwner(snapshot.groupName, snapshot.cartridgeUuid)) {
            "Savedata group is already bound to a different cartridge"
        }
        insertSnapshot(snapshot)
        insertFiles(files)
        insertJournal(completion)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM safesave_snapshots WHERE groupName = :group AND cartridgeUuid != :owner)")
    fun conflictingOwner(
        group: String,
        owner: String,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertJournal(entity: SafeSaveJournalEntity)

    @Query("SELECT * FROM safesave_snapshots WHERE snapshotId = :snapshotId")
    fun snapshot(snapshotId: String): SafeSaveSnapshotEntity?

    @Query("SELECT * FROM safesave_files WHERE snapshotId = :snapshotId ORDER BY relativePath")
    fun files(snapshotId: String): List<SafeSaveFileEntity>

    @Query("SELECT * FROM safesave_snapshots WHERE cartridgeUuid = :cartridgeUuid ORDER BY captureTime")
    fun snapshotsForCartridge(cartridgeUuid: String): List<SafeSaveSnapshotEntity>

    @Query("SELECT * FROM safesave_snapshots WHERE groupName = :groupName ORDER BY captureTime")
    fun snapshotsForGroup(groupName: String): List<SafeSaveSnapshotEntity>

    @Query("SELECT * FROM safesave_snapshots ORDER BY captureTime")
    fun allSnapshots(): List<SafeSaveSnapshotEntity>

    @Query("SELECT * FROM safesave_journal ORDER BY timestamp")
    fun journal(): List<SafeSaveJournalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertImport(entity: SafeSaveImportEntity)

    @Query("SELECT * FROM safesave_imports ORDER BY completedAt")
    fun imports(): List<SafeSaveImportEntity>
}

@Database(
    entities = [
        SafeSaveSnapshotEntity::class,
        SafeSaveFileEntity::class,
        SafeSaveJournalEntity::class,
        SafeSaveImportEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class SafeSaveDatabase : RoomDatabase() {
    abstract fun safeSaveDao(): SafeSaveDao

    companion object {
        const val DB_NAME = "safesave"

        /**
         * v1 → v2 (B3-10): additive only. The three snapshot columns are
         * nullable and stay NULL on pre-extension rows — no origin, source
         * import or aggregate hash is invented for them — and the imports
         * table starts empty.
         */
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE safesave_snapshots ADD COLUMN origin TEXT")
                    db.execSQL("ALTER TABLE safesave_snapshots ADD COLUMN sourceImportId TEXT")
                    db.execSQL("ALTER TABLE safesave_snapshots ADD COLUMN aggregateSha256 TEXT")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `safesave_imports` (`importId` TEXT NOT NULL, " +
                            "`cartridgeUuid` TEXT NOT NULL, `fileName` TEXT NOT NULL, `formatId` TEXT, " +
                            "`outcome` TEXT NOT NULL, `completedAt` INTEGER NOT NULL, " +
                            "`safetySnapshotId` TEXT, `candidateSha256` TEXT NOT NULL, " +
                            "`targetProfileId` TEXT NOT NULL, PRIMARY KEY(`importId`))",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_safesave_imports_cartridgeUuid` " +
                            "ON `safesave_imports` (`cartridgeUuid`)",
                    )
                }
            }

        fun create(context: Context): SafeSaveDatabase =
            Room
                .databaseBuilder(context, SafeSaveDatabase::class.java, DB_NAME)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}

/** Room-backed [SafeSaveIndex]. Stores metadata only; save bytes stay on disk. */
class RoomSafeSaveIndex(
    private val dao: SafeSaveDao,
) : SafeSaveIndex {
    override fun registerCapture(
        snapshot: SafeSaveSnapshotRecord,
        completion: SafeSaveJournalRecord,
    ) {
        dao.registerSnapshot(
            SafeSaveSnapshotEntity(
                snapshotId = snapshot.snapshotId,
                cartridgeUuid = snapshot.cartridgeUuid,
                platform = snapshot.platform,
                engineId = snapshot.engineId,
                engineVersion = snapshot.engineVersion,
                saveType = snapshot.saveType,
                groupName = snapshot.groupName,
                saveTimestamp = snapshot.saveTimestamp,
                captureTime = snapshot.captureTime,
                verificationState = snapshot.verificationState.name,
                totalBytes = snapshot.totalBytes,
                fileCount = snapshot.fileCount,
                origin = snapshot.origin?.name,
                sourceImportId = snapshot.sourceImportId,
                aggregateSha256 = snapshot.aggregateSha256,
            ),
            snapshot.files.map {
                SafeSaveFileEntity(snapshot.snapshotId, it.relativePath, it.sizeBytes, it.sha256)
            },
            completion.toEntity(),
        )
    }

    override fun snapshot(snapshotId: String): SafeSaveSnapshotRecord? {
        val entity = dao.snapshot(snapshotId) ?: return null
        return entity.toRecord(dao.files(snapshotId))
    }

    override fun snapshotsForCartridge(cartridgeUuid: String): List<SafeSaveSnapshotRecord> =
        dao.snapshotsForCartridge(cartridgeUuid).map { it.toRecord(dao.files(it.snapshotId)) }

    override fun snapshotsForGroup(groupName: String): List<SafeSaveSnapshotRecord> =
        dao.snapshotsForGroup(groupName).map { it.toRecord(dao.files(it.snapshotId)) }

    override fun appendJournal(record: SafeSaveJournalRecord) {
        dao.insertJournal(record.toEntity())
    }

    override fun allSnapshots(): List<SafeSaveSnapshotRecord> =
        dao.allSnapshots().map { it.toRecord(dao.files(it.snapshotId)) }

    override fun registerImport(record: SafeSaveImportRecord) {
        dao.insertImport(
            SafeSaveImportEntity(
                importId = record.importId,
                cartridgeUuid = record.cartridgeUuid,
                fileName = record.fileName,
                formatId = record.formatId,
                outcome = record.outcome,
                completedAt = record.completedAt,
                safetySnapshotId = record.safetySnapshotId,
                candidateSha256 = record.candidateSha256,
                targetProfileId = record.targetProfileId,
            ),
        )
    }

    override fun imports(): List<SafeSaveImportRecord> =
        dao.imports().map {
            SafeSaveImportRecord(
                importId = it.importId,
                cartridgeUuid = it.cartridgeUuid,
                fileName = it.fileName,
                formatId = it.formatId,
                outcome = it.outcome,
                completedAt = it.completedAt,
                safetySnapshotId = it.safetySnapshotId,
                candidateSha256 = it.candidateSha256,
                targetProfileId = it.targetProfileId,
            )
        }

    private fun SafeSaveJournalRecord.toEntity() =
        SafeSaveJournalEntity(opId, kind, snapshotId, stage, result, timestamp)

    override fun journal(): List<SafeSaveJournalRecord> =
        dao.journal().map { SafeSaveJournalRecord(it.opId, it.kind, it.snapshotId, it.stage, it.result, it.timestamp) }

    private fun SafeSaveSnapshotEntity.toRecord(files: List<SafeSaveFileEntity>) =
        SafeSaveSnapshotRecord(
            snapshotId = snapshotId,
            cartridgeUuid = cartridgeUuid,
            platform = platform,
            engineId = engineId,
            engineVersion = engineVersion,
            saveType = saveType,
            groupName = groupName,
            saveTimestamp = saveTimestamp,
            captureTime = captureTime,
            verificationState = SafeSaveVerificationState.valueOf(verificationState),
            totalBytes = totalBytes,
            fileCount = fileCount,
            files = files.map { SafeSaveFileRecord(it.relativePath, it.sizeBytes, it.sha256) },
            // Migration-safe decode: v1 rows carry NULLs here, and an
            // unrecognised stored origin decodes to null (unrecorded) rather
            // than crashing the read or being guessed into a real origin.
            origin = decodeCaptureOrigin(origin),
            sourceImportId = sourceImportId,
            aggregateSha256 = aggregateSha256,
        )
}
