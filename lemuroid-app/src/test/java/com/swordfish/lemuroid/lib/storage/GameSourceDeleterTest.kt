package com.swordfish.lemuroid.lib.storage

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GameSourceDeleterTest {
    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun plainFileIsDeletedFromDisk() {
        val file = File.createTempFile("game", ".gba").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(AndroidGameSourceDeleter(context).delete(Uri.fromFile(file)))
        assertFalse(file.exists())
    }

    @Test
    fun missingPlainFileCountsAsDeleted() {
        val missing = File(context.cacheDir, "never-existed.gba")
        assertTrue(AndroidGameSourceDeleter(context).delete(Uri.fromFile(missing)))
    }

    @Test
    fun directoryGameIsRefusedWithoutChangingItsFiles() {
        val directory = Files.createTempDirectory("folder-game").toFile()
        File(directory, "game.iso").writeBytes(byteArrayOf(4, 5))
        File(directory, "data").mkdirs()
        File(directory, "data/track.bin").writeBytes(byteArrayOf(6))
        assertFalse(AndroidGameSourceDeleter(context).delete(Uri.fromFile(directory)))
        assertTrue(File(directory, "game.iso").isFile)
        assertTrue(File(directory, "data/track.bin").isFile)
    }

    @Test
    fun symlinkedSourceIsRefused() {
        val real = File.createTempFile("real", ".gba").apply { writeBytes(byteArrayOf(7)) }
        val link = File(context.cacheDir, "linked.gba")
        Files.createSymbolicLink(link.toPath(), real.toPath())
        assertFalse(AndroidGameSourceDeleter(context).delete(Uri.fromFile(link)))
        assertTrue(real.exists())
        assertTrue(Files.isSymbolicLink(link.toPath()))
    }

    @Test
    fun contentUriIsRoutedToSafDelete() {
        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Agame.gba")
        var routed: Uri? = null
        val deleter =
            AndroidGameSourceDeleter(context) { candidate ->
                routed = candidate
                true
            }
        assertTrue(deleter.delete(uri))
        assertEquals(uri, routed)
    }

    @Test
    fun safRefusalIsPropagated() {
        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Areadonly.gba")
        val deleter = AndroidGameSourceDeleter(context) { false }
        assertFalse(deleter.delete(uri))
    }

    @Test
    fun unsupportedSchemeIsRefused() {
        assertFalse(AndroidGameSourceDeleter(context).delete(Uri.parse("http://example.com/game.gba")))
    }
}
