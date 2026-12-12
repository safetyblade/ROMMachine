package com.swordfish.lemuroid.app.safesave

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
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

    @Test
    fun xboxImportOnlyReplacesExistingUdataGroup() {
        val root = context.filesDir
        val group = "native/xbox/hdd/Partition1/UDATA/4d530001/000000000001"
        val save = file(root, "$group/save.bin", "old")
        val other = file(root, "native/xbox/hdd/Partition1/UDATA/4d530002/000000000001/save.bin", "other")
        val tdata = file(root, "native/xbox/hdd/Partition1/TDATA/4d530001/content.bin", "installed")
        val identity = file(root, "native/xbox/hdd/eeprom.bin", "identity")
        val target =
            NativeStorageImports.discover(context, NativeStorageImports.Family.XBOX)
                .single { it.relativePath == group }
        assertEquals(1, NativeStorageImports.importExisting(context, target, zip("save.bin" to "new")))
        assertEquals("new", save.readText())
        assertEquals("other", other.readText())
        assertEquals("installed", tdata.readText())
        assertEquals("identity", identity.readText())
    }

    @Test
    fun xeniaImportChecksSavedGameTypeTitleAndProfile() {
        val root = context.filesDir
        val xuid = "E030000000000001"
        val otherXuid = "E030000000000002"
        val base = "native/xbox360"
        file(root, "$base/profile/player-one.xuid", xuid)
        file(root, "$base/content/$xuid/FFFE07D1/00010000/$xuid/Account", "A".repeat(404))
        val destination =
            File(root, "$base/content/$xuid/454107D9/00000001/progress").apply { parentFile?.mkdirs() }
        val other =
            File(root, "$base/content/$otherXuid/454107D9/00000001/progress").apply { parentFile?.mkdirs() }

        fun writePackage(
            target: File,
            title: Int,
            profile: Long,
            kind: Int = 1,
        ) {
            RandomAccessFile(target, "rw").use {
                it.setLength(4096)
                it.writeBytes("CON ")
                it.seek(0x344)
                it.writeInt(kind)
                it.seek(0x360)
                it.writeInt(title)
                it.seek(0x371)
                it.writeLong(profile)
                it.seek(0x3A9)
                it.writeInt(0)
            }
        }
        writePackage(destination, 0x454107D9, 7L)
        writePackage(other, 0x454107D9, 8L)
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.XBOX_360).single()
        assertTrue(target.relativePath.contains(xuid))
        val source = File.createTempFile("xenia-", ".bin", context.cacheDir.canonicalFile)
        writePackage(source, 0x454107D9, 8L)
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, source)
        }
        writePackage(source, 0x454107DA, 7L)
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, source)
        }
        writePackage(source, 0x454107D9, 7L, kind = 0xD0000)
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, source)
        }
        writePackage(source, 0x454107D9, 7L)
        assertEquals(1, NativeStorageImports.importExisting(context, target, source))
    }

    @Test
    fun ps3OnlyDiscoversSelectedUserAndRejectsInvalidMetadata() {
        val storage = Ps3Storage(context.filesDir, "armsx3")
        val firstUser = storage.create("First")
        val secondUser = storage.create("Second")
        storage.select(firstUser.id)
        val firstSave = File(storage.guest, "dev_hdd0/home/${firstUser.id}/savedata/BLUS12345")
        val otherSave = File(storage.guest, "dev_hdd0/home/${secondUser.id}/savedata/BLUS12345")
        file(firstSave, "PARAM.SFO", "invalid")
        file(firstSave, "PARAM.PFD", "invalid")
        file(otherSave, "PARAM.SFO", "other")
        file(otherSave, "PARAM.PFD", "other")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.PS3).single()
        assertTrue(target.relativePath.contains("/${firstUser.id}/"))
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(
                context,
                target,
                zip("PARAM.SFO" to "invalid", "PARAM.PFD" to "invalid"),
            )
        }
        storage.select(secondUser.id)
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(
                context,
                target,
                zip("PARAM.SFO" to "invalid", "PARAM.PFD" to "invalid"),
            )
        }
        assertEquals("other", File(otherSave, "PARAM.SFO").readText())
    }

    @Test
    fun vitaBackupKeepsNativeUserAndSavedataIdentity() {
        val users = File(context.filesDir, "cartdeck/vita-owner/vita/ux0/user")
        val source = file(users, "00/savedata/PCSA00001/progress.dat", "first progress")
        val other = file(users, "01/savedata/PCSA00001/progress.dat", "other progress")
        val targets = NativeStorageImports.discover(context, NativeStorageImports.Family.VITA)
        val firstUser = targets.single { it.relativePath.contains("/00/savedata/") }
        val secondUser = targets.single { it.relativePath.contains("/01/savedata/") }
        val backup = File.createTempFile("vita-progress-", ".zip", context.cacheDir.canonicalFile)
        NativeStorageImports.exportExisting(context, firstUser, backup)
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, secondUser, backup)
        }
        assertEquals("other progress", other.readText())
        source.writeText("changed progress")
        assertEquals(1, NativeStorageImports.importExisting(context, firstUser, backup))
        assertEquals("first progress", source.readText())
    }

    @Test
    fun pcImportIsCartridgeBoundAndExcludesGuestDisks() {
        val store = PcCartridgeStore(context.filesDir)
        val iso = ByteArray(40000).apply { "CD001".toByteArray(Charsets.US_ASCII).copyInto(this, 32769) }
        val entry = store.importIso("First", iso.inputStream())
        val otherEntry = store.importIso("Second", iso.inputStream())
        val workspace = store.workspace(entry)
        val other = store.workspace(otherEntry)
        val save = file(workspace.progress, "game.sav", "old")
        val otherSave = file(other.progress, "game.sav", "other")
        val disk = file(workspace.guest, "guest.img", "os")
        val target =
            NativeStorageImports.discover(context, NativeStorageImports.Family.PC, entry.id.toString()).single()
        assertEquals(1, NativeStorageImports.importExisting(context, target, zip("game.sav" to "new")))
        assertEquals("new", save.readText())
        assertEquals("other", otherSave.readText())
        assertEquals("os", disk.readText())
        file(workspace.progress, "credential.dat", "private")
        val unsafe = zip("game.sav" to "newer", "credential.dat" to "replacement")
        assertThrows(IllegalArgumentException::class.java) {
            NativeStorageImports.importExisting(context, target, unsafe)
        }
        assertEquals("new", save.readText())
    }

    @Test
    fun nativeGroupHistoryRequiresOwnerAndUnchangedCompleteFileSet() {
        val prefix = "native/wii/User/Wii/title/00010000/41424344/data"
        val firstFile = file(saves, "$prefix/first.bin", "original one")
        val secondFile = file(saves, "$prefix/second.bin", "original two")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.WII).single()
        val source = zip("first.bin" to "import one", "second.bin" to "import two")
        NativeStorageImports.importExisting(context, target, source)
        val restore = BoundSaveRestore(context)
        val owner = PlayerProfile.LEGACY_OWNER_ID
        val transaction = restore.nativeHistory(owner).single()
        assertTrue(transaction.rollbackAvailable)
        assertTrue(restore.nativeHistory(first).isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            restore.rollbackNative(transaction.transactionId, first)
        }
        val extra = file(saves, "$prefix/extra.bin", "new progress")
        assertFalse(restore.nativeHistory(owner).single().rollbackAvailable)
        extra.delete()
        firstFile.writeText("changed")
        assertFalse(restore.nativeHistory(owner).single().rollbackAvailable)
        firstFile.writeText("import one")
        restore.rollbackNative(transaction.transactionId, owner)
        assertEquals("original one", firstFile.readText())
        assertEquals("original two", secondFile.readText())
        assertTrue(restore.nativeHistory(owner).isEmpty())
    }

    @Test
    fun nativeExportReopensThroughSameImportAdapter() {
        val prefix = "native/wii/User/Wii/title/00010000/41424344/data"
        val progress = file(saves, "$prefix/save.bin", "original")
        val target = NativeStorageImports.discover(context, NativeStorageImports.Family.WII).single()
        val backup = File.createTempFile("native-export-", ".zip", context.cacheDir.canonicalFile)
        try {
            NativeStorageImports.exportExisting(context, target, backup)
            progress.writeText("updated")
            NativeStorageImports.importExisting(context, target, backup)
            assertEquals("original", progress.readText())
        } finally {
            backup.delete()
        }
    }
}
