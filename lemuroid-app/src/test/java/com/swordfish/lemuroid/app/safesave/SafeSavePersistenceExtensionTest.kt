package com.swordfish.lemuroid.app.safesave

import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveCaptureOrigin
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveFileRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveJournalRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveSnapshotRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveVerificationState
import com.swordfish.lemuroid.lib.saves.safesave.aggregateSha256
import com.swordfish.lemuroid.lib.saves.safesave.decodeCaptureOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

private class ExtendedInMemoryIndex : SafeSaveIndex {
    val snapshots = linkedMapOf<String, SafeSaveSnapshotRecord>()
    val journal = mutableListOf<SafeSaveJournalRecord>()
    val imports = mutableListOf<SafeSaveImportRecord>()

    override fun registerCapture(
        snapshot: SafeSaveSnapshotRecord,
        completion: SafeSaveJournalRecord,
    ) {
        snapshots[snapshot.snapshotId] = snapshot
        journal += completion
    }

    override fun snapshot(snapshotId: String) = snapshots[snapshotId]

    override fun snapshotsForCartridge(cartridgeUuid: String) =
        snapshots.values.filter { it.cartridgeUuid == cartridgeUuid }

    override fun snapshotsForGroup(groupName: String) = snapshots.values.filter { it.groupName == groupName }

    override fun appendJournal(record: SafeSaveJournalRecord) {
        journal += record
    }

    override fun journal() = journal.toList()

    override fun allSnapshots() = snapshots.values.toList()

    override fun registerImport(record: SafeSaveImportRecord) {
        imports.removeAll { it.importId == record.importId }
        imports += record
    }

    override fun imports() = imports.toList()
}

/**
 * B3-10 step 1: the persistence extension — origin, source import id and a
 * recorded aggregate SHA-256 on snapshots, plus recorded import runs.
 */
class SafeSavePersistenceExtensionTest {
    private val cartridge = "11111111-1111-1111-1111-111111111111"

    private fun fixture(): Triple<File, File, File> {
        val parent = Files.createTempDirectory("safesave-b310-").toFile()
        val saveRoot = File(parent, "modern").apply { mkdirs() }
        val group = File(saveRoot, "PSP/SAVEDATA/ULUS10001").apply { mkdirs() }
        File(group, "DATA.BIN").writeText("level-3-progress")
        File(group, "ICON0.PNG").writeText("icon-bytes")
        val snapshotRoot = File(parent, "snapshots").apply { mkdirs() }
        return Triple(parent, saveRoot, snapshotRoot)
    }

    @Test
    fun captureRecordsOriginSourceImportAndAggregate() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = ExtendedInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val result =
                store.capture(
                    saveRoot,
                    "ULUS10001",
                    cartridge,
                    "v1",
                    engineQuiesced = true,
                    origin = SafeSaveCaptureOrigin.IMPORT_SAFETY,
                    sourceImportId = "imp-42",
                )
            val snapshot = result.snapshot
            assertEquals(SafeSaveCaptureOrigin.IMPORT_SAFETY, snapshot.origin)
            assertEquals("imp-42", snapshot.sourceImportId)
            assertEquals(aggregateSha256(snapshot.files), snapshot.aggregateSha256)
            assertEquals(64, snapshot.aggregateSha256!!.length)
            assertEquals(snapshot, index.snapshot(snapshot.snapshotId))
            assertTrue(store.verify(snapshot.snapshotId))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun captureDefaultsToManualCaptureWithAggregate() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val store = SafeSaveStore(ExtendedInMemoryIndex(), snapshotRoot)
            val snapshot = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            assertEquals(SafeSaveCaptureOrigin.MANUAL_CAPTURE, snapshot.origin)
            assertNull(snapshot.sourceImportId)
            assertEquals(aggregateSha256(snapshot.files), snapshot.aggregateSha256)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun aggregateIsDeterministicAndOrderIndependent() {
        val a = SafeSaveFileRecord("B.BIN", 3L, "b".repeat(64))
        val b = SafeSaveFileRecord("A.BIN", 5L, "a".repeat(64))
        assertEquals(aggregateSha256(listOf(a, b)), aggregateSha256(listOf(b, a)))
        val changed = SafeSaveFileRecord("A.BIN", 5L, "c".repeat(64))
        assertFalse(aggregateSha256(listOf(a, b)) == aggregateSha256(listOf(a, changed)))
    }

    @Test
    fun tamperedRecordedAggregateFailsVerification() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = ExtendedInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val snapshot = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val tampered = snapshot.copy(aggregateSha256 = "0".repeat(64))
            index.registerCapture(tampered, SafeSaveJournalRecord("op", "CAPTURE", snapshot.snapshotId, "X", "Y", 0L))
            assertFalse(store.verify(snapshot.snapshotId))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun originDecodingIsMigrationSafe() {
        assertEquals(SafeSaveCaptureOrigin.PRE_RESTORE, decodeCaptureOrigin("PRE_RESTORE"))
        assertNull(decodeCaptureOrigin(null))
        assertNull(decodeCaptureOrigin("NOT_A_REAL_ORIGIN"))
        assertNull(decodeCaptureOrigin(""))
    }

    @Test
    fun preExtensionRecordLoadsWithUnrecordedFields() {
        // A record shaped exactly as v1 wrote it: the extension fields are
        // absent (null) and nothing about them is fabricated on read.
        val legacy =
            SafeSaveSnapshotRecord(
                snapshotId = "legacy-1",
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
            )
        val index = ExtendedInMemoryIndex()
        index.registerCapture(legacy, SafeSaveJournalRecord("op", "CAPTURE", "legacy-1", "COMPLETE", "VERIFIED", 20L))
        val loaded = index.snapshot("legacy-1")!!
        assertNull(loaded.origin)
        assertNull(loaded.sourceImportId)
        assertNull(loaded.aggregateSha256)
        assertEquals(listOf(legacy), index.allSnapshots())
    }
}
