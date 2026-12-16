package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NativeConsoleInventoryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val storage = Ps3Storage(context.filesDir.canonicalFile, "armsx3")

    private fun sfo(): ByteArray {
        val entries = listOf("TITLE_ID" to "BLUS12345", "TITLE" to "Fixture", "CATEGORY" to "HG")
        val keys = entries.joinToString("") { it.first + "\u0000" }.toByteArray()
        val values = entries.joinToString("") { it.second + "\u0000" }.toByteArray()
        val keyStart = 20 + 16 * entries.size
        val valueStart = keyStart + keys.size
        val buffer = ByteBuffer.allocate(valueStart + values.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x46535000).putInt(0x101).putInt(keyStart).putInt(valueStart).putInt(entries.size)
        var keyOffset = 0
        var valueOffset = 0
        entries.forEach { (key, value) ->
            buffer.putShort(keyOffset.toShort()).putShort(0x204)
                .putInt(value.length + 1).putInt(value.length + 1).putInt(valueOffset)
            keyOffset += key.length + 1
            valueOffset += value.length + 1
        }
        return buffer.put(keys).put(values).array()
    }

    private fun installed(): File {
        val root = File(storage.guest, "dev_hdd0/game/BLUS12345").apply { mkdirs() }
        File(root, "PARAM.SFO").writeBytes(sfo())
        File(root, "USRDIR").mkdirs()
        File(root, "USRDIR/EBOOT.BIN").writeText("original")
        return root
    }

    private fun file(
        relative: String,
        value: String,
    ): File =
        File(storage.guest, relative).apply {
            parentFile!!.mkdirs()
            writeText(value)
        }

    private fun packageFile(): File {
        val header = ByteBuffer.allocate(256).order(ByteOrder.BIG_ENDIAN)
        header.putInt(0x7f504b47).putShort(0).putShort(1)
        header.putLong(24, 256).putLong(32, 128).putLong(40, 128)
        header.position(48)
        header.put("UP0001-BLUS12345_00-FIXTURE000000000".encodeToByteArray())
        return File.createTempFile("test-package-", ".pkg", context.cacheDir).apply { writeBytes(header.array()) }
    }

    @Test
    fun installedTitleArchiveAndRestorePreserveUserDataAndFirmware() {
        val root = installed()
        val save = file("dev_hdd0/home/00000001/savedata/progress", "save")
        val flash = file("dev_flash/sys/external/liblv2.sprx", "firmware")
        val title = NativeConsoleInventory.ps3Titles(context.filesDir).single()
        assertEquals("BLUS12345", title.id)
        NativeConsoleInventory.archivePs3Title(context.filesDir, title)
        assertFalse(root.exists())
        assertEquals("save", save.readText())
        assertEquals("firmware", flash.readText())
        val archive = NativeConsoleInventory.archivedPs3Titles(context.filesDir).single()
        NativeConsoleInventory.restorePs3Title(context.filesDir, archive)
        assertEquals("original", File(root, "USRDIR/EBOOT.BIN").readText())
    }

    @Test
    fun rejectedNativePackageRestoresExactOriginalTitle() {
        val root = installed()
        val save = file("dev_hdd0/home/00000001/savedata/progress", "save")
        file("dev_flash/sys/external/liblv2.sprx", "firmware")
        val source = packageFile()
        assertThrows(IllegalStateException::class.java) {
            Ps3PackageInstall.install(context, storage, Uri.fromFile(source), "BLUS12345") {
                File(root, "USRDIR/EBOOT.BIN").writeText("partial update")
                false
            }
        }
        assertFalse(Ps3PackageInstall.pending(storage))
        assertEquals("original", File(root, "USRDIR/EBOOT.BIN").readText())
        assertEquals("save", save.readText())
    }

    @Test
    fun verifiedNativeAcceptanceRecordsTitleWithoutLaunchingGuest() {
        val root = installed()
        file("dev_flash/sys/external/liblv2.sprx", "firmware")
        val source = packageFile()
        val result =
            Ps3PackageInstall.install(context, storage, Uri.fromFile(source), "BLUS12345") {
                File(root, "USRDIR/EBOOT.BIN").writeText("updated")
                true
            }
        assertTrue(result.installedTitleObserved)
        assertFalse(Ps3PackageInstall.pending(storage))
        assertEquals("updated", File(root, "USRDIR/EBOOT.BIN").readText())
        assertTrue(File(storage.root, "installed-packages/${result.packageSha256}").isFile)
    }

    @Test
    fun unverifiedBiosCannotBeImportedOrRemoveExistingFile() {
        val directories = DirectoriesManager(context)
        val manager = BiosManager(directories)
        val target = File(directories.getSystemDirectory(), "scph5501.bin").apply { writeText("unverified") }
        assertThrows(IllegalStateException::class.java) {
            "unverified".byteInputStream().use { manager.importVerified(it) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            manager.archiveVerified("scph5501.bin", "490F666E1AFB15B7362B406ED1CEA246")
        }
        assertEquals("unverified", target.readText())
    }
}
