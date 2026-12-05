package com.swordfish.lemuroid.app.shared.filemanager

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SafFileStoreBoundaryTest {
    @Test
    fun workspaceCannotEscapeOrDeleteItsRegisteredRoot() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val workspace = File(context.filesDir.canonicalFile, "test-file-manager").apply { mkdirs() }
        val privateFile = File(workspace.parentFile, "private.dat").apply { writeText("protected") }
        val store = SafFileStore(context)
        store.registerAppPrivate("workspace", "Workspace", workspace)

        assertNull(store.openInput("workspace", "../private.dat"))
        assertNull(store.openOutput("workspace", "../private.dat"))
        assertFalse(store.createDirectory("workspace", "../escaped"))
        assertFalse(store.delete("workspace", ""))
        assertFalse(store.delete("workspace", "../private.dat"))
        assertTrue(store.createDirectory("workspace", "saves"))
        assertFalse(store.rename("workspace", "saves", "../escaped"))
        assertEquals("protected", privateFile.readText())
        assertTrue(workspace.isDirectory)
        assertTrue(File(workspace, "saves").isDirectory)
    }

    @Test
    fun persistentJournalRoundTripsAcrossInstances() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = File(context.noBackupFilesDir, "fm-tests/history.json")
        val error = FileOperationError(FileErrorCode.PROVIDER_FAILURE, "Interrupted")
        val incomplete =
            IncompleteOperation(
                "transfer-id",
                FileOperationKind.MOVE,
                TransferPhase.COMMITTING,
                "source",
                "game.iso",
                "destination",
                "game.iso.fm-partial-transfer-id",
                "game.iso",
                10L,
                "hash",
                error,
                "game.iso.fm-original-transfer-id",
                "old-hash",
            )
        val record =
            OperationRecord(
                "transfer-id",
                FileOperationKind.MOVE,
                "Interrupted",
                OperationOutcome.FAILED,
                1L,
                error,
                incomplete,
            )
        AtomicFileOperationJournal(file).save(listOf(record))
        assertEquals(listOf(record), AtomicFileOperationJournal(file).load())
        AtomicFileOperationJournal(file).save(emptyList())
        assertTrue(AtomicFileOperationJournal(file).load().isEmpty())
    }

    @Test
    fun indexedPrimaryAndContainingFolderCannotBeMutated() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val workspace = File(context.filesDir.canonicalFile, "indexed-workspace").apply { mkdirs() }
        val folder = File(workspace, "Games").apply { mkdirs() }
        val rom = File(folder, "game.gba").apply { writeText("original") }
        val store = SafFileStore(context)
        store.registerAppPrivate("workspace", "Workspace", workspace)
        store.protectIndexedSources(setOf(android.net.Uri.fromFile(rom).toString()))
        assertNull(store.openOutput("workspace", "Games/game.gba"))
        assertFalse(store.rename("workspace", "Games", "Moved"))
        assertFalse(store.delete("workspace", "Games/game.gba"))
        assertEquals("original", rom.readText())
    }
}
