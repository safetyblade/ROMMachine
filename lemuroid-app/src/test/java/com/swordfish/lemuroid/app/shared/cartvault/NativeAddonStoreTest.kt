package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NativeAddonStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val store = NativeAddonStore(context)
    private val base = "native/xbox360/content/0000000000000000/12345678"
    private val paths = listOf("$base/00000002/fixture", "$base/Headers/00000002/fixture.header")

    private fun staged(): File =
        store.workspace().apply {
            File(this, "payload-0").mkdir()
            File(this, "payload-0/content").writeText("original data")
            File(this, "payload-1").writeText("original header")
        }

    @Test
    fun nativePairArchiveRestoreAndRestartRetainExactBytes() {
        val workspace = staged()
        val receipt = store.install(workspace, "xenia", "12345678", "DLC", paths)
        val reopened = NativeAddonStore(context)
        assertEquals(receipt, reopened.receipts().single())
        val data = File(context.filesDir, paths[0])
        val header = File(context.filesDir, paths[1])
        assertEquals("original data", File(data, "content").readText())
        assertEquals("original header", header.readText())
        val archived = reopened.archive(receipt)
        assertFalse(data.exists())
        assertFalse(header.exists())
        assertEquals(NativeAddonStore.Phase.ARCHIVED, archived.phase)
        val restored = NativeAddonStore(context).restore(archived)
        assertEquals(NativeAddonStore.Phase.INSTALLED, restored.phase)
        assertEquals("original data", File(data, "content").readText())
        assertEquals("original header", header.readText())
        header.writeText("changed")
        assertThrows(IllegalArgumentException::class.java) { reopened.archive(restored) }
        assertTrue(data.exists())
        assertEquals("changed", header.readText())
    }

    @Test
    fun refusesExistingContentAndNonAddonDestinations() {
        val original = File(context.filesDir, paths[0]).apply { mkdirs() }
        File(original, "content").writeText("keep")
        val workspace = staged()
        assertThrows(IllegalArgumentException::class.java) {
            store.install(workspace, "xenia", "12345678", "DLC", paths)
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.install(workspace, "xenia", "12345678", "DLC", listOf("native/xbox360/content/player/Account"))
        }
        assertEquals("keep", File(original, "content").readText())
    }

    @Test
    fun xeniaHeaderDistinguishesAddonFromSaveOrProfile() {
        val bytes = ByteArray(0x3ad)
        "LIVE".encodeToByteArray().copyInto(bytes)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0x344, 2)
        buffer.putInt(0x360, 0x12345678)
        assertEquals("DLC", XeniaAddonInstall.identify(bytes.inputStream())?.kind)
        buffer.putInt(0x344, 0xb0000)
        assertEquals("Title update", XeniaAddonInstall.identify(bytes.inputStream())?.kind)
        buffer.putInt(0x344, 1)
        assertNull(XeniaAddonInstall.identify(bytes.inputStream()))
    }

    @Test
    fun nintendoMetadataRejectsSystemTitleAndTruncation() {
        val bytes = ByteArray(0x1e4 + 36)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0, 0x10001)
        buffer.putLong(0x18c, 0x0001000141424344L)
        buffer.putShort(0x1dc, 7)
        buffer.putShort(0x1de, 1)
        val format = NintendoInstallEvidence.Format.WAD
        assertEquals("0001000141424344", NintendoInstallEvidence.tmd(bytes, format)?.id)
        assertNull(NintendoInstallEvidence.tmd(bytes.copyOf(100), format))
        buffer.putLong(0x18c, 0x0000000100000002L)
        assertNull(NintendoInstallEvidence.tmd(bytes, format))
    }

    @Test
    fun cemuMetadataRequiresBoundedTitleIdentity() {
        val xml = "<menu><title_id>0005000e12345678</title_id><title_version>0010</title_version></menu>"
        assertEquals("0005000e12345678", CemuAddonInstall.identity(xml.byteInputStream()).id)
        val malformed = "<menu><title_id>../../save</title_id><title_version>1</title_version></menu>"
        assertThrows(IllegalArgumentException::class.java) { CemuAddonInstall.identity(malformed.byteInputStream()) }
    }
}
