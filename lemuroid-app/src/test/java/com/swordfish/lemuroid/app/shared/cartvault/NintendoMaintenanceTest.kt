package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NintendoMaintenanceTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val title = 0x0001000141424344L
    private val evidence = NintendoInstallEvidence.Title(NintendoInstallEvidence.Format.WAD, "0001000141424344", 7, 1)

    private fun wiiTmd(): ByteArray =
        ByteBuffer.allocate(0x1e4 + 36).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0, 0x10001)
            putLong(0x18c, title)
            putShort(0x1dc, 7)
            putShort(0x1de, 1)
        }.array()

    private fun wad(): File {
        val bytes = ByteArray(1472)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0, 32).putShort(4, 0x4973)
        buffer.putInt(8, 64).putInt(16, 0x2a4).putInt(20, 0x208).putInt(24, 64)
        buffer.putInt(128, 0x10001).putLong(128 + 0x1dc, title)
        wiiTmd().copyInto(bytes, 832)
        return File.createTempFile("fixture-", ".wad", context.cacheDir).apply { writeBytes(bytes) }
    }

    private fun save(): File {
        val root = File(DirectoriesManager(context).getSavesDirectory(), "native/wii/User/Wii")
        return File(root, "title/00010001/41424344/data/progress").apply {
            parentFile!!.mkdirs()
            writeText("original progress")
        }
    }

    private fun mockNative(
        user: File,
        remove: Boolean,
    ): Boolean {
        val content = File(user, "Wii/title/00010001/41424344/content")
        content.mkdirs()
        File(content, "title.tmd").writeBytes(wiiTmd())
        if (remove) {
            File(content, "00000000.app").delete()
        } else {
            File(content, "00000000.app").writeText("fixture content")
        }
        return true
    }

    @Test
    fun channelArchiveRestoreKeepsPlayerProgress() {
        val save = save()
        val store = WiiChannelStore(context)
        val native: (File, File, Long, Boolean) -> Boolean = { user, _, _, remove -> mockNative(user, remove) }
        store.import(context, Uri.fromFile(wad()), evidence, native)
        assertTrue(store.channels().single().installed)
        store.setInstalled(evidence.id, false, native)
        assertFalse(store.channels().single().installed)
        assertEquals("original progress", save.readText())
        store.setInstalled(evidence.id, true, native)
        assertTrue(store.channels().single().installed)
        assertEquals("original progress", save.readText())
        assertFalse(store.needsRecovery())
    }

    @Test
    fun nativeMutationOfUnrelatedSaveIsRefusedBeforeActivation() {
        val save = save()
        val store = WiiChannelStore(context)
        assertThrows(IllegalArgumentException::class.java) {
            store.import(context, Uri.fromFile(wad()), evidence) { user, _, _, remove ->
                File(user, "Wii/title/00010001/41424344/data/progress").writeText("changed")
                mockNative(user, remove)
            }
        }
        assertEquals("original progress", save.readText())
        assertFalse(store.channels().single().installed)
        assertFalse(store.needsRecovery())
    }

    @Test
    fun ciaContentRequiresAllTmdHashesAndSizes() {
        val id = 0x0004000001234500L
        val content = "test CIA bytes".encodeToByteArray()
        val tmd =
            ByteBuffer.allocate(0x140 + 0x9c4 + 0x30).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(0, 0x10004)
                putLong(0x18c, id)
                putShort(0x1dc, 1)
                putShort(0x1de, 1)
                putInt(0xb04, 0)
                putLong(0xb04 + 8, content.size.toLong())
                position(0xb04 + 16)
                put(MessageDigest.getInstance("SHA-256").digest(content))
            }.array()
        val directory = File(context.cacheDir.canonicalFile, "cia-fixture").apply { mkdirs() }
        File(directory, "00000000.tmd").writeBytes(tmd)
        val app = File(directory, "00000000.app").apply { writeBytes(content) }
        val expected =
            NintendoInstallEvidence.Title(NintendoInstallEvidence.Format.CIA, "0004000001234500", 1, 1)
        CitraCiaInstall.verifyContent(directory, expected)
        app.writeBytes(content.reversedArray())
        assertThrows(IllegalArgumentException::class.java) { CitraCiaInstall.verifyContent(directory, expected) }
    }
}
