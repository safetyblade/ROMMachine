package com.swordfish.lemuroid.app.shared.saves

import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveCaptureOrigin
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveFileRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveJournalRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveSnapshotRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveVerificationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

private class HostInMemoryIndex : SafeSaveIndex {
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

class SafeSaveHostAdapterTest {
    private val cartridge = "11111111-1111-1111-1111-111111111111"
    private val profileA = "profile-a"
    private val profileB = "profile-b"

    private fun fixture(): Triple<File, File, File> {
        val parent = Files.createTempDirectory("safesave-b310-host-").toFile()
        val saveRoot = File(parent, "modern").apply { mkdirs() }
        val group = File(saveRoot, "PSP/SAVEDATA/ULUS10001").apply { mkdirs() }
        File(group, "DATA.BIN").writeText("level-3-progress")
        val snapshotRoot = File(parent, "snapshots").apply { mkdirs() }
        return Triple(parent, saveRoot, snapshotRoot)
    }

    private fun legacySnapshot(id: String) =
        SafeSaveSnapshotRecord(
            snapshotId = id,
            cartridgeUuid = cartridge,
            platform = "PSP",
            engineId = "ppsspp_modern",
            engineVersion = "v1",
            saveType = "PSP_SAVEDATA",
            groupName = "ULUS10001",
            saveTimestamp = 10L,
            captureTime = 20L,
            verificationState = SafeSaveVerificationState.VERIFIED,
            totalBytes = 3L,
            fileCount = 1,
            files = listOf(SafeSaveFileRecord("DATA.BIN", 3L, "a".repeat(64))),
        )

    @Test
    fun adapterMapsRecordedFieldsFaithfully() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val captured =
                store
                    .capture(
                        saveRoot,
                        "ULUS10001",
                        cartridge,
                        "v1",
                        engineQuiesced = true,
                        origin = SafeSaveCaptureOrigin.IMPORT_SAFETY,
                        sourceImportId = "imp-1",
                    ).snapshot
            index.registerImport(
                SafeSaveImportRecord(
                    importId = "imp-1",
                    cartridgeUuid = cartridge,
                    fileName = "DATA.BIN",
                    formatId = "psp-savedata",
                    outcome = "COMMITTED",
                    completedAt = 50L,
                    safetySnapshotId = captured.snapshotId,
                    candidateSha256 = "c".repeat(64),
                    targetProfileId = profileA,
                ),
            )
            val library = SafeSaveHostAdapter(index).load()
            val backup = library.backup(captured.snapshotId)!!
            assertEquals(BackupOrigin.IMPORT_SAFETY, backup.origin)
            assertEquals("imp-1", backup.sourceImportId)
            assertEquals(captured.aggregateSha256, backup.sha256)
            assertTrue(backup.verified)
            val history = library.importHistory().single()
            assertEquals("imp-1", history.record.importId)
            assertTrue(history.rollbackAvailable)
            // And the screens' rows build over the same library (B3-03's
            // named roundtrip: capture through the store, read back as rows).
            val row = SafeSavePresentation.libraryRows(library).single()
            assertEquals(1, row.backupCount)
            assertEquals("Import safety: 1", row.originsLabel)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun adapterDegradesPreExtensionRecordsHonestly() {
        val index = HostInMemoryIndex()
        index.registerCapture(
            legacySnapshot("legacy-1"),
            SafeSaveJournalRecord("op", "CAPTURE", "legacy-1", "COMPLETE", "VERIFIED", 20L),
        )
        val library = SafeSaveHostAdapter(index).load()
        val backup = library.backup("legacy-1")!!
        assertEquals(BackupOrigin.UNRECORDED, backup.origin)
        assertEquals("", backup.sha256)
        assertNull(backup.sourceImportId)
        // Listed, but restore planning refuses it on the recorded evidence.
        val result = RestorePlanner().plan(library, "legacy-1")
        assertTrue(result is RestorePlanResult.Refused)
        assertTrue((result as RestorePlanResult.Refused).reason.contains("no valid recorded SHA-256"))
    }

    @Test
    fun legacyLibraryRestrictsCartridgesAndImportOwner() {
        val index = HostInMemoryIndex()
        index.registerCapture(
            legacySnapshot("allowed"),
            SafeSaveJournalRecord("op-a", "CAPTURE", "allowed", "COMPLETE", "VERIFIED", 20L),
        )
        index.registerCapture(
            legacySnapshot("other").copy(cartridgeUuid = "other-cartridge"),
            SafeSaveJournalRecord("op-b", "CAPTURE", "other", "COMPLETE", "VERIFIED", 20L),
        )
        index.registerImport(
            SafeSaveImportRecord("a", cartridge, "a.bin", null, "COMMITTED", 1L, null, "c".repeat(64), profileA),
        )
        index.registerImport(
            SafeSaveImportRecord("b", cartridge, "b.bin", null, "COMMITTED", 1L, null, "d".repeat(64), profileB),
        )
        val library = SafeSaveHostAdapter(index).loadLegacy(setOf(cartridge), profileA)
        assertEquals(listOf("allowed"), library.backupsFor(cartridge).map { it.backupId })
        assertNull(library.backup("other"))
        assertEquals(listOf("a"), library.imports.map { it.importId })
    }

    @Test
    fun legacyLibraryDoesNotExposeForeignOrUnlinkedImportSafetyBackups() {
        val index = HostInMemoryIndex()
        listOf("owned" to "a", "foreign" to "b", "unlinked" to "missing").forEach { (id, importId) ->
            index.registerCapture(
                legacySnapshot(id).copy(origin = SafeSaveCaptureOrigin.IMPORT_SAFETY, sourceImportId = importId),
                SafeSaveJournalRecord("op-$id", "CAPTURE", id, "COMPLETE", "VERIFIED", 20L),
            )
        }
        index.registerImport(
            SafeSaveImportRecord("a", cartridge, "a.bin", null, "COMMITTED", 1L, "owned", "c".repeat(64), profileA),
        )
        index.registerImport(
            SafeSaveImportRecord("b", cartridge, "b.bin", null, "COMMITTED", 1L, "foreign", "d".repeat(64), profileB),
        )
        val library = SafeSaveHostAdapter(index).loadLegacy(setOf(cartridge), profileA)
        assertEquals(listOf("owned"), library.backupsFor(cartridge).map { it.backupId })
        assertEquals(listOf("a"), library.imports.map { it.importId })
        assertNull(library.backup("foreign"))
        assertNull(library.backup("unlinked"))
    }

    @Test
    fun recordedNativeImportDoesNotInventRollbackSnapshot() {
        val index = HostInMemoryIndex()
        index.registerImport(
            SafeSaveImportRecord(
                importId = "gba-1",
                cartridgeUuid = cartridge,
                fileName = "GBA battery save",
                formatId = "gba-raw-battery",
                outcome = "COMMITTED",
                completedAt = 1L,
                safetySnapshotId = null,
                candidateSha256 = "c".repeat(64),
                targetProfileId = profileA,
            ),
        )
        val entry = SafeSaveHostAdapter(index).loadLegacy(setOf(cartridge), profileA).importHistory().single()
        assertEquals(SaveImportStage.COMMITTED, entry.record.outcome)
        assertFalse(entry.rollbackAvailable)
        assertNull(entry.safetyBackup)
    }

    @Test
    fun adapterSkipsImportRecordsWithUndecodableOutcome() {
        val index = HostInMemoryIndex()
        index.registerImport(
            SafeSaveImportRecord("imp-x", cartridge, "f.bin", null, "NOT_A_STAGE", 1L, null, "c".repeat(64), profileA),
        )
        assertTrue(SafeSaveHostAdapter(index).load().imports.isEmpty())
    }

    @Test
    fun ownershipGuardEnforcesProf01dIsolation() {
        val standard = SaveActor(profileA, SaveActorRole.STANDARD)
        val junior = SaveActor(profileA, SaveActorRole.JUNIOR)
        val manager = SaveActor(profileA, SaveActorRole.MANAGER)
        assertNull(SaveOwnershipGuard.refusal(standard, profileA))
        assertNull(SaveOwnershipGuard.refusal(junior, profileA))
        assertNull(SaveOwnershipGuard.refusal(manager, profileB))
        assertTrue(SaveOwnershipGuard.refusal(standard, profileB)!!.contains("Manager path"))
        assertTrue(SaveOwnershipGuard.refusal(junior, profileB)!!.contains("Manager path"))
    }

    @Test
    fun executorParksAtTheNativeCommitSeamAfterRealHostSteps() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val backup = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            File(saveRoot, "PSP/SAVEDATA/ULUS10001/DATA.BIN").writeText("newer-progress")
            val library = SafeSaveHostAdapter(index).load()
            val executor = SafeSaveRestoreExecutor(store, index)
            val actor = SaveActor(profileA, SaveActorRole.STANDARD)
            val begun = executor.begin(library, backup.snapshotId, actor, profileA)
            assertTrue(begun is BeginRestoreResult.Started)
            val session = (begun as BeginRestoreResult.Started).session
            // Pre-commitment display: incoming identity + target profile.
            assertEquals(backup.snapshotId, session.confirmation.backupId)
            assertEquals(backup.aggregateSha256, session.confirmation.sha256)
            assertEquals(profileA, session.confirmation.targetProfileId)

            val result = executor.execute(session, saveRoot, engineQuiesced = true)
            assertTrue(result is RestoreExecutionResult.ParkedAtNativeCommit)
            val parked = result as RestoreExecutionResult.ParkedAtNativeCommit
            assertEquals("ppsspp_modern", parked.engineId)
            assertTrue(parked.missingCapability.contains("ENG-02"))
            // The safety backup is real and registered as PRE_RESTORE.
            val safety = index.snapshot(parked.safetySnapshotId)!!
            assertEquals(SafeSaveCaptureOrigin.PRE_RESTORE, safety.origin)
            // Nothing was overwritten and no restore is claimed.
            assertEquals("newer-progress", File(saveRoot, "PSP/SAVEDATA/ULUS10001/DATA.BIN").readText())
            val state = session.flow.state
            assertTrue(state is RestoreFlowState.AwaitingAdapter)
            assertTrue((state as RestoreFlowState.AwaitingAdapter).waitingForAdapter)
            assertTrue(state.safetyBackupCompleted)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun executorReachesRestoredOnlyThroughTheAdapterEvent() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val backup = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val library = SafeSaveHostAdapter(index).load()
            var seenRequest: NativeApplyRequest? = null
            val adapter =
                EngineSaveAdapter { request ->
                    seenRequest = request
                    EngineApplyResult(success = true)
                }
            val executor = SafeSaveRestoreExecutor(store, index, adapters = mapOf("ppsspp_modern" to adapter))
            val begun =
                executor.begin(library, backup.snapshotId, SaveActor(profileA, SaveActorRole.STANDARD), profileA)
            val session = (begun as BeginRestoreResult.Started).session
            val result = executor.execute(session, saveRoot, engineQuiesced = true)
            assertTrue(result is RestoreExecutionResult.AdapterCompleted)
            assertTrue(session.flow.state is RestoreFlowState.Restored)
            assertEquals(backup.snapshotId, seenRequest!!.backupSnapshotId)
            assertEquals(session.safetySnapshotId, seenRequest!!.safetySnapshotId)
            assertTrue(index.journal().any { it.stage == "APPLY_BACKUP" && it.result == "COMMITTED" })
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun executorSurfacesAdapterFailureWithRollbackAvailable() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val backup = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val library = SafeSaveHostAdapter(index).load()
            val adapter = EngineSaveAdapter { EngineApplyResult(success = false, message = "engine refused") }
            val executor = SafeSaveRestoreExecutor(store, index, adapters = mapOf("ppsspp_modern" to adapter))
            val begun =
                executor.begin(library, backup.snapshotId, SaveActor(profileA, SaveActorRole.STANDARD), profileA)
            val session = (begun as BeginRestoreResult.Started).session
            executor.execute(session, saveRoot, engineQuiesced = true)
            val state = session.flow.state
            assertTrue(state is RestoreFlowState.ApplyFailed)
            assertTrue((state as RestoreFlowState.ApplyFailed).rollbackAvailable)
            assertEquals("engine refused", state.adapterMessage)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun executorRefusesCrossProfileBeforeAnyCapture() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val backup = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val library = SafeSaveHostAdapter(index).load()
            val executor = SafeSaveRestoreExecutor(store, index)
            val begun =
                executor.begin(
                    library,
                    backup.snapshotId,
                    SaveActor(profileA, SaveActorRole.STANDARD),
                    profileB,
                )
            assertTrue(begun is BeginRestoreResult.Refused)
            assertTrue((begun as BeginRestoreResult.Refused).reason.contains("Manager path"))
            assertTrue(begun.flow.state is RestoreFlowState.Refused)
            // Only the original capture exists: the refusal happened first.
            assertEquals(1, index.allSnapshots().size)
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun importService(
        index: HostInMemoryIndex,
        store: SafeSaveStore,
    ): SafeSaveImportService {
        val format = SaveFormat("psp-savedata", "psp", setOf("bin"), null)
        return SafeSaveImportService(
            index = index,
            store = store,
            registry = SaveFormatRegistry(listOf(format)),
            existingSaveSha256 = { "e".repeat(64) },
            stageWrite = { candidate -> candidate.sha256 },
            idGenerator = { "imp-run-1" },
        )
    }

    private fun candidate() = SaveCandidate("DATA.BIN", 16L, ByteArray(4), "d".repeat(64))

    @Test
    fun importRunRecordsTheCommittedImportEndToEnd() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val run = importService(index, store).start(SaveActor(profileA, SaveActorRole.STANDARD))
            val candidate = candidate()
            assertEquals("psp-savedata", run.detect(candidate)?.id)
            val preview = run.preview(cartridge, profileA, "psp")!!
            assertTrue(preview.willOverwrite)
            val captureRequest = SafetyCaptureRequest(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true)
            assertTrue(run.backupStageValidate(captureRequest))
            assertTrue(run.commit("OVERWRITE-" + candidate.sha256.take(8)))
            val recorded = index.imports().single()
            assertEquals("COMMITTED", recorded.outcome)
            assertEquals("imp-run-1", recorded.importId)
            assertEquals(profileA, recorded.targetProfileId)
            val safety = index.snapshot(recorded.safetySnapshotId!!)!!
            assertEquals(SafeSaveCaptureOrigin.IMPORT_SAFETY, safety.origin)
            assertEquals("imp-run-1", safety.sourceImportId)
            // Library: the import shows with rollback available off the live index.
            val history = SafeSaveHostAdapter(index).load().importHistory().single()
            assertTrue(history.rollbackAvailable)
            // Rollback is recorded against the same run.
            assertTrue(run.rollback())
            assertEquals("ROLLED_BACK", index.imports().single().outcome)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun importRunRefusesCrossProfileAtPreviewAndRecordsIt() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val run = importService(index, store).start(SaveActor(profileA, SaveActorRole.JUNIOR))
            run.detect(candidate())
            assertNull(run.preview(cartridge, profileB, "psp"))
            assertTrue(run.refusalReason!!.contains("Manager path"))
            assertEquals(SaveImportStage.DETECTED, run.stage)
            val recorded = index.imports().single()
            assertEquals("REJECTED", recorded.outcome)
            assertEquals(profileB, recorded.targetProfileId)
            // No safety snapshot was captured for a refused run.
            assertTrue(index.allSnapshots().isEmpty())
            assertFalse(run.commit("OVERWRITE-dddddddd"))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun pspModernAdapterExecutesFullVerifiedRestoreWithSafetyBackupAndJournal() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val original = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val liveFile = File(saveRoot, "PSP/SAVEDATA/ULUS10001/DATA.BIN")
            liveFile.writeText("level-9-unsaved-progress")

            val library = SafeSaveHostAdapter(index).load()
            val executor =
                SafeSaveRestoreExecutor(
                    store = store,
                    index = index,
                    adapters = mapOf("ppsspp_modern" to SafeSaveRestoreAdapters.pspModern(store, saveRoot)),
                )
            val actor = SaveActor(profileA, SaveActorRole.STANDARD)
            val begun = executor.begin(library, original.snapshotId, actor, profileA)
            assertTrue(begun is BeginRestoreResult.Started)
            val session = (begun as BeginRestoreResult.Started).session

            val result = executor.execute(session, saveRoot, engineQuiesced = true)
            assertTrue(result is RestoreExecutionResult.AdapterCompleted)
            assertTrue(session.flow.state is RestoreFlowState.Restored)
            assertEquals("level-3-progress", liveFile.readText())
            val safety = index.snapshot(session.safetySnapshotId!!)!!
            assertEquals(SafeSaveCaptureOrigin.PRE_RESTORE, safety.origin)
            assertTrue(store.verify(safety.snapshotId))
            assertTrue(
                index.journal().any { it.stage == "SAFETY_BACKUP_CURRENT_STATE" && it.result == safety.snapshotId },
            )
            assertTrue(index.journal().any { it.stage == "VALIDATE_BACKUP" && it.result == "VERIFIED" })
            assertTrue(index.journal().any { it.stage == "APPLY_BACKUP" && it.result == "COMMITTED" })
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun pspModernAdapterRestoresCleanlyWhenLiveDirectoryWasDeleted() {
        val (parent, saveRoot, snapshotRoot) = fixture()
        try {
            val index = HostInMemoryIndex()
            val store = SafeSaveStore(index, snapshotRoot)
            val original = store.capture(saveRoot, "ULUS10001", cartridge, "v1", engineQuiesced = true).snapshot
            val liveDir = File(saveRoot, "PSP/SAVEDATA/ULUS10001")
            assertTrue(liveDir.deleteRecursively())

            val library = SafeSaveHostAdapter(index).load()
            val executor =
                SafeSaveRestoreExecutor(
                    store = store,
                    index = index,
                    adapters = mapOf("ppsspp_modern" to SafeSaveRestoreAdapters.pspModern(store, saveRoot)),
                )
            val begun =
                executor.begin(library, original.snapshotId, SaveActor(profileA, SaveActorRole.STANDARD), profileA)
            val session = (begun as BeginRestoreResult.Started).session
            val result = executor.execute(session, saveRoot, engineQuiesced = true)

            assertTrue(result is RestoreExecutionResult.AdapterCompleted)
            assertTrue(session.flow.state is RestoreFlowState.Restored)
            assertEquals("level-3-progress", File(liveDir, "DATA.BIN").readText())
            assertTrue(
                index.journal().any {
                    it.stage == "SAFETY_BACKUP_CURRENT_STATE" && it.result == "NO_EXISTING_LIVE_SAVE"
                },
            )
        } finally {
            parent.deleteRecursively()
        }
    }
}
