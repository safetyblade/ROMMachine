package com.swordfish.lemuroid.app.safesave

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveCaptureOrigin
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveFileEntity
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveFileRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveJournalRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveSnapshotEntity
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveSnapshotRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveVerificationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * B3-10 step 1 at the Room layer: the v2 fields round-trip, rows shaped as
 * v1 wrote them (extension columns NULL) decode with the fields unrecorded,
 * and an unrecognised stored origin decodes to null instead of crashing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class SafeSaveRoomExtensionTest {
    private val cartridge = "11111111-1111-1111-1111-111111111111"

    private fun index(): Pair<SafeSaveDatabase, RoomSafeSaveIndex> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db =
            Room
                .inMemoryDatabaseBuilder(context, SafeSaveDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        return db to RoomSafeSaveIndex(db.safeSaveDao())
    }

    private fun snapshot(
        id: String,
        origin: SafeSaveCaptureOrigin?,
        aggregate: String?,
    ) = SafeSaveSnapshotRecord(
        snapshotId = id,
        cartridgeUuid = cartridge,
        platform = "psp",
        engineId = "ppsspp",
        engineVersion = "v1",
        saveType = "savedata",
        groupName = "ULUS10001",
        saveTimestamp = 10L,
        captureTime = 20L,
        verificationState = SafeSaveVerificationState.VERIFIED,
        totalBytes = 3L,
        fileCount = 1,
        files = listOf(SafeSaveFileRecord("DATA.BIN", 3L, "a".repeat(64))),
        origin = origin,
        sourceImportId = "imp-1",
        aggregateSha256 = aggregate,
    )

    @Test
    fun extensionFieldsRoundTripThroughRoom() {
        val (db, index) = index()
        try {
            val record = snapshot("snap-1", SafeSaveCaptureOrigin.PRE_RESTORE, "b".repeat(64))
            index.registerCapture(record, SafeSaveJournalRecord("op", "CAPTURE", "snap-1", "COMPLETE", "VERIFIED", 20L))
            assertEquals(record, index.snapshot("snap-1"))
            assertEquals(listOf(record), index.allSnapshots())
        } finally {
            db.close()
        }
    }

    @Test
    fun v1ShapedRowDecodesWithUnrecordedFields() {
        val (db, index) = index()
        try {
            // Exactly the columns v1 wrote: the extension fields default to
            // NULL, as they do on every row the 1→2 migration touches.
            db.safeSaveDao().insertSnapshot(
                SafeSaveSnapshotEntity(
                    snapshotId = "snap-legacy",
                    cartridgeUuid = cartridge,
                    platform = "psp",
                    engineId = "ppsspp",
                    engineVersion = "v1",
                    saveType = "savedata",
                    groupName = "ULUS10001",
                    saveTimestamp = 10L,
                    captureTime = 20L,
                    verificationState = "VERIFIED",
                    totalBytes = 3L,
                    fileCount = 1,
                ),
            )
            db.safeSaveDao().insertFiles(listOf(SafeSaveFileEntity("snap-legacy", "DATA.BIN", 3L, "a".repeat(64))))
            val loaded = index.snapshot("snap-legacy")!!
            assertNull(loaded.origin)
            assertNull(loaded.sourceImportId)
            assertNull(loaded.aggregateSha256)
        } finally {
            db.close()
        }
    }

    @Test
    fun unrecognisedStoredOriginDecodesToUnrecorded() {
        val (db, index) = index()
        try {
            db.safeSaveDao().insertSnapshot(
                SafeSaveSnapshotEntity(
                    snapshotId = "snap-bogus",
                    cartridgeUuid = cartridge,
                    platform = "psp",
                    engineId = "ppsspp",
                    engineVersion = "v1",
                    saveType = "savedata",
                    groupName = "ULUS10001",
                    saveTimestamp = 10L,
                    captureTime = 20L,
                    verificationState = "VERIFIED",
                    totalBytes = 3L,
                    fileCount = 1,
                    origin = "WRITTEN_BY_SOMETHING_ELSE",
                ),
            )
            db.safeSaveDao().insertFiles(listOf(SafeSaveFileEntity("snap-bogus", "DATA.BIN", 3L, "a".repeat(64))))
            assertNull(index.snapshot("snap-bogus")!!.origin)
        } finally {
            db.close()
        }
    }

    @Test
    fun importRecordsRoundTripThroughRoom() {
        val (db, index) = index()
        try {
            val record =
                SafeSaveImportRecord(
                    importId = "imp-1",
                    cartridgeUuid = cartridge,
                    fileName = "save.srm",
                    formatId = "psp-savedata",
                    outcome = "COMMITTED",
                    completedAt = 99L,
                    safetySnapshotId = "snap-1",
                    candidateSha256 = "c".repeat(64),
                    targetProfileId = "profile-a",
                )
            index.registerImport(record)
            assertEquals(listOf(record), index.imports())
        } finally {
            db.close()
        }
    }
}
