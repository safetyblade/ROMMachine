package com.swordfish.lemuroid.app.safesave

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class NativeStorageImportsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val saves = DirectoriesManager(context).getSavesDirectory().canonicalFile
    private val first = "11111111-1111-1111-1111-111111111111"
    private val second = "22222222-2222-2222-2222-222222222222"

    private fun file(
        root: File,
        relative: String,
        data: String,
    ): File =
        File(root, relative).apply {
            parentFile?.mkdirs()
            writeText(data)
        }

    private fun zip(vararg entries: Pair<String, String>): File =
        File.createTempFile("native-group-", ".zip", context.cacheDir.canonicalFile).apply {
            ZipOutputStream(outputStream()).use { stream ->
                entries.forEach { (name, data) ->
                    stream.putNextEntry(ZipEntry(name))
                    stream.write(data.toByteArray())
                    stream.closeEntry()
                }
            }
        }

    @Test
    fun discoversOnlyValidFlycastVmuAndRetainsSystemNvram() {
        val vmu = File(saves, "native/dc/MK123.A1.bin").apply { parentFile?.mkdirs() }

        fun writeVmu(
            destination: File,
            progress: Int,
        ) {
            RandomAccessFile(destination, "rw").use {
                it.setLength(131072L)
                it.write(progress)
                it.seek(255L * 512)
                it.write(ByteArray(16) { 0x55.toByte() })
            }
        }
        writeVmu(vmu, 1)
        val unrelated = file(saves, "native/dc/dc_nvmem.bin", "system")
        val targets = NativeStorageImports.discover(context, NativeStorageImports.Family.DREAMCAST)
        assertEquals(listOf("native/dc/MK123.A1.bin"), targets.map { it.relativePath })
        val source = File.createTempFile("vmu-", ".bin", context.cacheDir.canonicalFile)
        writeVmu(source, 2)
        assertEquals(1, NativeStorageImports.importExisting(context, targets.single(), source))
        assertEquals(2, vmu.inputStream().use { it.read() })
        assertEquals("system", unrelated.readText())
        source.writeBytes(ByteArray(131072))
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, targets.single(), source)
        }
        assertEquals(2, vmu.inputStream().use { it.read() })
    }

    @Test
    fun gameCubeGciRejectsDifferentGameCode() {
        val card = File(saves, "native/gc/User/GC/USA/Card A/progress.gci").apply { parentFile?.mkdirs() }

        fun writeGci(
            destination: File,
            code: String,
        ) {
            RandomAccessFile(destination, "rw").use {
                it.setLength(64L + 8192)
                it.writeBytes(code)
                it.seek(0x38)
                it.writeShort(1)
            }
        }
        writeGci(card, "GAME01")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.GAMECUBE).single()
        val source = File.createTempFile("gamecube-", ".gci", context.cacheDir.canonicalFile)
        writeGci(source, "OTHR01")
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, source)
        }
        writeGci(source, "GAME01")
        assertEquals(1, NativeStorageImports.importExisting(context, target, source))
    }

    @Test
    fun wiiTitleImportRequiresExactSaveFilesAndPreservesSystemContent() {
        val prefix = "native/wii/User/Wii/title/00010000/41424344"
        val progress = file(saves, "$prefix/data/save.bin", "old")
        val other = file(saves, "$prefix/content/title.tmd", "installed")
        file(saves, "native/wii/User/Wii/title/00000001/00000002/data/system.bin", "system")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.WII).single()
        val invalid = zip("save.bin" to "new", "foreign.bin" to "unexpected")
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, invalid)
        }
        assertEquals("old", progress.readText())
        assertEquals(1, NativeStorageImports.importExisting(context, target, zip("save.bin" to "new")))
        assertEquals("new", progress.readText())
        assertEquals("installed", other.readText())
    }

    @Test
    fun cemuTargetsOnlySelectedCartridgeAndExistingUserSaveDirectory() {
        val suffix = "saves/Cemu/mlc01/usr/save/00050000/12345678/user/80000001"
        val owned = file(context.filesDir, "native/wiiu/cartridges/$first/$suffix/main.dat", "old")
        val foreign = file(context.filesDir, "native/wiiu/cartridges/$second/$suffix/main.dat", "foreign")
        file(context.filesDir, "native/wiiu/cartridges/$first/saves/Cemu/mlc01/sys/data", "system")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.WII_U, first).single()
        assertEquals(first, target.cartridgeId)
        assertEquals(1, NativeStorageImports.importExisting(context, target, zip("main.dat" to "new")))
        assertEquals("new", owned.readText())
        assertEquals("foreign", foreign.readText())
    }

    @Test
    fun citraRestrictsImportToTitleDataAndExcludesExtdataAndMetadata() {
        val id = "0".repeat(32)
        val sd = "Citra/sdmc/Nintendo 3DS/$id/$id"
        val data = "$sd/title/00040000/00123400/data"
        val owned = file(saves, "$data/00000001/main", "old")
        val metadata = file(saves, "$data/00000001.metadata", "metadata")
        val extdata = file(saves, "$sd/extdata/00000000/00001234/main", "other")
        val targets = NativeStorageImports.discover(context, NativeStorageImports.Family.THREE_DS)
        assertEquals(1, targets.size)
        assertTrue(targets.single().relativePath.endsWith("/data/00000001"))
        assertFalse(targets.any { it.relativePath.contains("extdata") })
        assertEquals(1, NativeStorageImports.importExisting(context, targets.single(), zip("main" to "new")))
        assertEquals("new", owned.readText())
        assertEquals("metadata", metadata.readText())
        assertEquals("other", extdata.readText())
    }
}
