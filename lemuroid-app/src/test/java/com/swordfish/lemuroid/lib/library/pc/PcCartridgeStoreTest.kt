package com.swordfish.lemuroid.lib.library.pc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

class PcCartridgeStoreTest {
    private fun iso(): ByteArray =
        ByteArray(40000).apply { "CD001".toByteArray(Charsets.US_ASCII).copyInto(this, 32769) }

    @Test
    fun explicitImportCreatesImmutableArchiveAndIsolatedGuest() {
        val root = Files.createTempDirectory("pc-cartridge").toFile()
        try {
            val store = PcCartridgeStore(root)
            val original = iso()
            val first = store.importIso("Shandalar", original.inputStream(), original.inputStream())
            val second = store.importIso("Shandalar", original.inputStream())
            assertEquals(setOf(first.id, second.id), store.entries().map { it.id }.toSet())
            assertEquals(first, store.resolve(first.content))
            assertNotEquals(first.id, second.id)
            assertNotEquals(store.workspace(first).guest, store.workspace(second).guest)
            ZipFile(first.content).use { zip ->
                assertEquals(listOf("00-windows.iso", "01-game.iso"), zip.entries().toList().map { it.name })
                assertArrayEquals(original, zip.getInputStream(zip.getEntry("01-game.iso")).use { it.readBytes() })
            }
            assertNull(store.resolve(File(root, "outside.iso")))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun windowsShortcutIsPackagedWithoutDosAutoExecutable() {
        val root = Files.createTempDirectory("pc-shortcut").toFile()
        try {
            val recipe = PcWindowsLaunchRecipe("C:\\MAGIC\\MAGIC.EXE")
            val entry = PcCartridgeStore(root).importIso("Magic", iso().inputStream(), launchRecipe = recipe)
            ZipFile(entry.content).use { zip ->
                assertEquals(listOf("01-game.iso", "CARTPLAY.LNK"), zip.entries().toList().map { it.name })
                val startup = zip.getInputStream(zip.getEntry("CARTPLAY.LNK")).use { it.readBytes() }
                assertArrayEquals(recipe.startupShortcut(), startup)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun executableRecipeCanChangeWithoutChangingMediaOrGuest() {
        val root = Files.createTempDirectory("pc-recipe").toFile()
        try {
            val store = PcCartridgeStore(root)
            val original = PcWindowsLaunchRecipe("""C:\MAGIC\MAGIC.EXE""")
            val entry = store.importIso("Magic", iso().inputStream(), launchRecipe = original)
            val archive = entry.content.readBytes()
            val workspace = store.workspace(entry)
            workspace.prepareWritableDirectories()
            val disk = File(workspace.guest, "guest.img").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertEquals(original.executable, store.launchRecipe(entry)?.executable)
            val updated = PcWindowsLaunchRecipe("""D:\GAME\START.EXE""")
            store.setLaunchRecipe(entry, updated)
            val reopened = PcCartridgeStore(root)
            assertEquals(updated.executable, reopened.launchRecipe(entry)?.executable)
            assertArrayEquals(archive, entry.content.readBytes())
            assertArrayEquals(byteArrayOf(1, 2, 3), disk.readBytes())
            assertNotEquals(workspace.guest, store.workspace(entry, java.util.UUID.randomUUID()).guest)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun quarantineDirectory(
        root: File,
        id: java.util.UUID,
    ): File = File(root, "pc-cartridges-v1/.recently-deleted/$id")

    @Test
    fun removeQuarantinesAndRestoreRoundTrips() {
        val root = Files.createTempDirectory("pc-remove-restore").toFile()
        try {
            val store = PcCartridgeStore(root)
            val entry = store.importIso("Quarantined", iso().inputStream())
            store.removeMedia(entry)
            assertTrue(store.entries().isEmpty())
            assertTrue(quarantineDirectory(root, entry.id).isDirectory)
            val removed = store.removedMedia().single()
            assertEquals(entry.id, removed.id)
            assertEquals("Quarantined", removed.title)
            assertTrue(removed.verified)
            store.restoreMedia(entry.id)
            assertEquals(entry, store.entries().single())
            assertTrue(store.removedMedia().isEmpty())
            assertFalse(quarantineDirectory(root, entry.id).exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun purgePermanentlyDeletesQuarantinedMediaAndPreservesWorkspace() {
        val root = Files.createTempDirectory("pc-purge").toFile()
        try {
            val store = PcCartridgeStore(root)
            val entry = store.importIso("Purged", iso().inputStream())
            val workspace = store.workspace(entry)
            workspace.prepareWritableDirectories()
            val save = File(workspace.guest, "save.dat").apply { writeText("progress") }
            store.removeMedia(entry)
            store.purgeMedia(entry.id)
            assertFalse(quarantineDirectory(root, entry.id).exists())
            assertTrue(store.removedMedia().isEmpty())
            assertTrue(store.entries().isEmpty())
            // Purge follows the remove/restore boundary: workspace and saves stay.
            assertEquals("progress", save.readText())
            assertTrue(runCatching { store.purgeMedia(entry.id) }.isFailure)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun purgeRefusesIdsThatAreNotVerifiedQuarantinedEntries() {
        val root = Files.createTempDirectory("pc-purge-refusal").toFile()
        try {
            val store = PcCartridgeStore(root)
            val live = store.importIso("Still live", iso().inputStream())
            // A live (not quarantined) entry and an unknown id are both refused.
            assertTrue(runCatching { store.purgeMedia(live.id) }.isFailure)
            assertTrue(runCatching { store.purgeMedia(java.util.UUID.randomUUID()) }.isFailure)
            assertEquals(live, store.entries().single())
            assertTrue(live.content.isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun purgeLeavesOtherQuarantinedEntriesUntouched() {
        val root = Files.createTempDirectory("pc-purge-others").toFile()
        try {
            val store = PcCartridgeStore(root)
            val first = store.importIso("First", iso().inputStream())
            val second = store.importIso("Second", iso().inputStream())
            store.removeMedia(first)
            store.removeMedia(second)
            store.purgeMedia(first.id)
            assertFalse(quarantineDirectory(root, first.id).exists())
            assertTrue(quarantineDirectory(root, second.id).isDirectory)
            assertEquals(second.id, store.removedMedia().single().id)
            store.restoreMedia(second.id)
            assertEquals(second, store.entries().single())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun unverifiedRecoveryRecordIsListedButCannotBeRestoredOrPurged() {
        val root = Files.createTempDirectory("pc-unverified").toFile()
        try {
            val store = PcCartridgeStore(root)
            val entry = store.importIso("Verified", iso().inputStream())
            store.removeMedia(entry)
            val bogusId = java.util.UUID.randomUUID()
            val bogus = quarantineDirectory(root, bogusId)
            assertTrue(bogus.mkdir())
            File(bogus, "title.txt").writeText("No archive here")
            val removed = store.removedMedia()
            assertEquals(2, removed.size)
            val unverified = removed.single { it.id == bogusId }
            assertFalse(unverified.verified)
            assertTrue(removed.single { it.id == entry.id }.verified)
            assertTrue(runCatching { store.purgeMedia(bogusId) }.isFailure)
            assertTrue(runCatching { store.restoreMedia(bogusId) }.isFailure)
            assertTrue(bogus.isDirectory)
            assertEquals(entry.id, store.removedMedia().single { it.verified }.id)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun invalidMediaAndCancelledImportNeverPublish() {
        val root = Files.createTempDirectory("pc-cartridge").toFile()
        try {
            val store = PcCartridgeStore(root)
            assertTrue(runCatching { store.importIso("Invalid", ByteArray(40000).inputStream()) }.isFailure)
            assertTrue(runCatching { store.importIso("Cancelled", iso().inputStream()) { error("cancel") } }.isFailure)
            assertTrue(store.entries().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
