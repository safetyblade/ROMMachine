package com.swordfish.lemuroid.app.safesave

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.product.NativeSaveTarget
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.saves.safesave.PlayFolderCards
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BoundSaveRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun replacesManagedFilesAndRetainsAnOriginalCopy() {
        val destination = destination().apply { writeText("old state") }
        val source = source()
        val restore = BoundSaveRestore(context)
        restore.restore(listOf(replacement(destination, source)))
        assertEquals("restored state", destination.readText())
        assertFalse(BoundSaveRestore.recoveryPending(context))
        val history = File(context.noBackupFilesDir, "safesave/restore").listFiles().orEmpty()
        assertEquals("old state", File(history.single { it.name.startsWith("previous-") }, "original-0").readText())
    }

    @Test
    fun committedNativeImportCanRestoreOriginalOrUndoNewFile() {
        for (previous in listOf("prior battery", null)) {
            val destination = destination()
            previous?.let { destination.writeText(it) }
            val source = source()
            val transaction = UUID.randomUUID().toString()
            val restore = BoundSaveRestore(context)
            val replacement = replacement(destination, source)
            restore.restore(listOf(replacement), transactionId = transaction)
            assertTrue(restore.canRollbackCommitted(transaction, destination, replacement.artifact.sha256))
            restore.rollbackCommitted(transaction, destination, replacement.artifact.sha256)
            assertEquals(previous, destination.takeIf { it.exists() }?.readText())
            assertFalse(restore.canRollbackCommitted(transaction, destination, replacement.artifact.sha256))
        }
    }

    @Test
    fun committedRollbackRefusesChangedProgressWrongDestinationAndWrongHash() {
        val destination = destination().apply { writeText("old progress") }
        val other = destination().apply { writeText("restored state") }
        val source = source()
        val transaction = UUID.randomUUID().toString()
        val restore = BoundSaveRestore(context)
        val replacement = replacement(destination, source)
        restore.restore(listOf(replacement), transactionId = transaction)
        assertFalse(restore.canRollbackCommitted(transaction, other, replacement.artifact.sha256))
        assertFalse(restore.canRollbackCommitted(transaction, destination, "0".repeat(64)))
        destination.writeText("new gameplay progress")
        assertFalse(restore.canRollbackCommitted(transaction, destination, replacement.artifact.sha256))
        assertThrows(IllegalStateException::class.java) {
            restore.rollbackCommitted(transaction, destination, replacement.artifact.sha256)
        }
        assertEquals("new gameplay progress", destination.readText())
    }

    @Test
    fun nativeFormatsRejectWrongCardHeadersAndSizes() {
        val card = File.createTempFile("native-card-", ".tmp", context.cacheDir.canonicalFile)
        try {
            card.writeBytes(ByteArray(128 * 1024))
            assertTrue(NativeSaveTarget.GBA.validates(card))
            assertFalse(NativeSaveTarget.PS1_STANDARD.validates(card))
            RandomAccessFile(card, "rw").use { it.writeBytes("MC") }
            assertTrue(NativeSaveTarget.PS1_STANDARD.validates(card))
            assertTrue(NativeSaveTarget.PS1_MODERN.validates(card))
            assertFalse(NativeSaveTarget.PS2_SLOT1.validates(card))
            RandomAccessFile(card, "rw").use {
                it.setLength(8L * 1024 * 528 * 2)
                it.writeBytes("Sony PS2 Memory Card Format ")
            }
            assertTrue(NativeSaveTarget.PS2_SLOT1.validates(card))
            assertTrue(NativeSaveTarget.PS2_SLOT2.validates(card))
            assertFalse(NativeSaveTarget.PS1_MODERN.validates(card))
            RandomAccessFile(card, "rw").use { it.writeBytes("INVALID") }
            assertFalse(NativeSaveTarget.PS2_SLOT1.validates(card))
        } finally {
            card.delete()
        }
    }

    @Test
    fun playFolderImportPreservesOtherSharedCardGroupsAndRejectsIncompleteReplacement() {
        val root =
            File(DirectoriesManager(context).getSavesDirectory(), "native/ps2/Play Data Files/vfs/mc0")
                .apply { mkdirs() }
        val group = File(root, "BASLUS-12345").apply { mkdirs() }
        val other = File(root, "BASLUS-99999").apply { mkdirs() }
        File(other, "DATA").writeText("unrelated progress")
        File(group, "icon.sys").writeText("PS2D-old")
        File(group, "DATA").writeText("original")
        val zip = playZip(mapOf("icon.sys" to "PS2D-new", "DATA" to "replacement"))
        try {
            assertEquals(2, PlayFolderCards.importGroup(context, zip, 0, group.name))
            assertEquals("replacement", File(group, "DATA").readText())
            assertEquals("unrelated progress", File(other, "DATA").readText())
            val incomplete = playZip(mapOf("icon.sys" to "PS2D-incomplete"))
            try {
                assertThrows(IllegalArgumentException::class.java) {
                    PlayFolderCards.importGroup(context, incomplete, 0, group.name)
                }
                assertEquals("replacement", File(group, "DATA").readText())
            } finally {
                incomplete.delete()
            }
        } finally {
            zip.delete()
        }
    }

    @Test
    fun playFolderImportRejectsRawOrWrongFormatBeforeTouchingCard() {
        val zip = playZip(mapOf("icon.sys" to "wrong header", "DATA" to "not a save"))
        try {
            assertThrows(IllegalArgumentException::class.java) {
                PlayFolderCards.importGroup(context, zip, 0, "BASLUS-12345")
            }
            assertThrows(IllegalArgumentException::class.java) {
                PlayFolderCards.importGroup(context, zip, 0, "../unsafe")
            }
        } finally {
            zip.delete()
        }
    }

    private fun playZip(files: Map<String, String>): File =
        File.createTempFile("play-card-", ".zip", context.cacheDir.canonicalFile).apply {
            ZipOutputStream(outputStream()).use { zip ->
                files.forEach { (name, data) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data.toByteArray())
                    zip.closeEntry()
                }
            }
        }

    @Test
    fun refusesChangedPayloadBeforeWritingAnyDestination() {
        val first = destination().apply { writeText("original one") }
        val second = destination().apply { writeText("original two") }
        val source = source()
        val invalid = replacement(second, source)
        source.appendText("changed")
        val valid = replacement(first, source)
        assertThrows(IllegalArgumentException::class.java) {
            BoundSaveRestore(context).restore(listOf(valid, invalid))
        }
        assertEquals("original one", first.readText())
        assertEquals("original two", second.readText())
        assertFalse(BoundSaveRestore.recoveryPending(context))
    }

    @Test
    fun interruptedActivationRollsBackReplacedAndNewSlots() {
        val replaced = destination().apply { writeText("restored state") }
        val newSlot = destination().apply { writeText("new state") }
        val pending = File(context.noBackupFilesDir, "safesave/restore/pending").apply { mkdirs() }
        val original = File(pending, "original-0").apply { writeText("old state") }
        val originalArtifact = CartSaveArchive.artifact(CartSaveArchive.Kind.MANUAL_STATE, original)
        val replacedHash = CartSaveArchive.artifact(CartSaveArchive.Kind.MANUAL_STATE, replaced).sha256
        val newSlotHash = CartSaveArchive.artifact(CartSaveArchive.Kind.MANUAL_STATE, newSlot).sha256
        val journal =
            JSONArray()
                .put(
                    JSONObject()
                        .put("destination", replaced.path)
                        .put("priorHash", originalArtifact.sha256)
                        .put("priorSize", originalArtifact.byteLength)
                        .put("replacementHash", replacedHash),
                ).put(
                    JSONObject()
                        .put("destination", newSlot.path)
                        .put("priorHash", JSONObject.NULL)
                        .put("priorSize", 0L)
                        .put("replacementHash", newSlotHash),
                )
        File(pending, "journal.json").writeText(journal.toString())

        BoundSaveRestore(context).recover()

        assertEquals("old state", replaced.readText())
        assertFalse(newSlot.exists())
        assertFalse(BoundSaveRestore.recoveryPending(context))
    }

    private fun destination(): File =
        File(DirectoriesManager(context).getStatesDirectory().canonicalFile, "cartridges/${UUID.randomUUID()}/slot1")
            .apply { parentFile?.mkdirs() }

    private fun source(): File =
        File.createTempFile("state-", ".bin", context.cacheDir.canonicalFile).apply { writeText("restored state") }

    private fun replacement(
        destination: File,
        source: File,
    ): BoundSaveRestore.Replacement =
        BoundSaveRestore.Replacement(
            destination,
            source,
            CartSaveArchive.artifact(CartSaveArchive.Kind.MANUAL_STATE, source),
        )
}
