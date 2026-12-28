package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.room.Room
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.library.GameDeleter
import com.swordfish.lemuroid.app.shared.library.LibraryRefreshJournal
import com.swordfish.lemuroid.app.shared.library.repairManagedIdentities
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManagedArchiveTest {
    @Test fun wrappedMultiAndDiscInstallation() =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            val session = ManagedArchive(context, db)
            val file = File(context.cacheDir, "opaque")

            fun write(entries: Map<String, String>) {
                ZipOutputStream(file.outputStream()).use { zip ->
                    entries.forEach { (name, content) ->
                        zip.putNextEntry(ZipEntry(name))
                        zip.write(content.toByteArray())
                        zip.closeEntry()
                    }
                }
            }
            try {
                write(
                    mapOf(
                        "first/one.gba" to "game1",
                        "other/two.gbc" to "game2",
                        "disc/three.cue" to "FILE \"data.bin\" BINARY\n  TRACK 01 MODE2/2352\n INDEX 01 00:00:00",
                        "disc/data.bin" to "track",
                        "broken/four.cue" to "FILE \"absent.bin\" BINARY",
                    ),
                )
                val original = file.readBytes()
                val options = session.inspect(Uri.fromFile(file)) {}
                assertEquals(3, options.size)
                assertEquals(1, session.skipped)
                val choices = options.associateWith { it.systems.first().id.dbname }
                val cancelled =
                    runCatching {
                        session.install(choices) {
                            if (it.startsWith("Extracting")) throw kotlinx.coroutines.CancellationException()
                        }
                    }
                assertTrue(cancelled.exceptionOrNull() is kotlinx.coroutines.CancellationException)
                assertTrue(File(context.filesDir, "cartvault-installed").listFiles()!!.isEmpty())
                StoragePolicy(context).prefs.edit().putBoolean("retain", true).commit()
                val all = session.install(choices) {}
                assertEquals(3, all.map { it.cartridgeId }.distinct().size)
                val copies = RetainedInstallers(StoragePolicy(context))
                val item = copies.list().single()
                assertEquals(3, item.ids.size)
                assertEquals(file.length(), item.bytes)
                file.writeText("changed")
                assertTrue(runCatching { copies.removeDuplicate(item, db) }.isFailure)
                assertTrue(item.file.isFile)
                file.writeBytes(original)
                copies.removeDuplicate(item, db)
                assertTrue(!item.file.exists() && file.isFile)
                val disc = all.single { it.fileName == "three.cue" }
                assertEquals("data.bin", db.dataFileDao().selectDataFilesForGame(disc.id).single().fileName)
                for (game in all) {
                    assertTrue(File(requireNotNull(Uri.parse(game.fileUri).path)).isFile)
                    assertEquals(game, db.gameDao().selectByCartridgeId(game.cartridgeId))
                }
                assertTrue(file.readBytes().contentEquals(original))
                session.inspect(Uri.fromFile(file)) {}
                assertTrue(runCatching { session.install(choices) {} }.isFailure)
                assertEquals(3, File(context.filesDir, "cartvault-installed").listFiles()!!.size)
                val binding = CartridgeSaveBinding(DirectoriesManager(context), { emptyList() }, { emptyList() })
                val deleter = GameDeleter(context, db, binding, CustomCoverManager(context))
                val storage = StorageLifecycle(context, db, deleter)
                val policy = StoragePolicy(context)
                val backup = File(context.filesDir, "saves/kept.srm")
                backup.parentFile!!.mkdirs()
                backup.writeText("progress")
                val rows = storageLibrary(context, db, all)
                assertEquals(3, rows.count { it.removable && it.recoverable > 0 })
                assertEquals(1, storageResults(rows, "one", "", StorageOrder.NAME, 0, 0).size)
                assertEquals(disc, storageResults(rows, "", "", StorageOrder.LARGE, 0, 0).first().game)
                val today = System.currentTimeMillis()
                for (period in listOf(30, 60, 90, 180)) {
                    val older = rows.first().copy(played = today - period * 86400000L)
                    assertTrue(older.inactive(period, today))
                    assertTrue(!older.inactive(period+1, today))
                    assertTrue(!older.copy(played=null, installed=null).inactive(period, today))
                }
                val duplicated = storageLibrary(context, db, listOf(disc, disc.copy(id = 99)))
                assertTrue(duplicated.all { it.shared && !it.removable })
                val missing = "missing-location"
                policy.prefs.edit().putString("location." + disc.systemId, missing).commit()
                assertTrue(runCatching { policy.destination(listOf(disc.systemId)) }.isFailure)
                val dir = requireNotNull(archiveDirectory(context, disc))
                policy.prefs.edit().putBoolean("protect." + disc.cartridgeId, true).commit()
                assertTrue(runCatching { storage.run(disc, StorageAction.OFFLOAD) }.isFailure)
                policy.prefs.edit().clear().commit()
                storage.run(disc, StorageAction.LINK, Uri.fromFile(file))
                val extra = File(dir, "untouched")
                extra.writeText("unknown")
                assertTrue(runCatching { storage.run(disc, StorageAction.REMOVE) }.isFailure)
                assertTrue(extra.delete())
                storage.run(disc, StorageAction.OFFLOAD)
                assertTrue(!dir.exists())
                assertEquals(disc, db.gameDao().selectByCartridgeId(disc.cartridgeId))
                assertTrue(StoragePolicy(context).offline(disc.cartridgeId))
                write(mapOf("new.gba" to "unrelated"))
                assertTrue(runCatching { storage.run(disc, StorageAction.RESTORE) }.isFailure)
                assertTrue(!dir.exists())
                file.writeBytes(original)
                StorageLifecycle(context, db, deleter).run(disc, StorageAction.RESTORE)
                val alias = disc.copy(fileUri = File(dir, disc.fileName).toURI().toASCIIString())
                assertEquals(dir, archiveDirectory(context, alias))
                assertEquals(null, archiveDirectory(context, disc.copy(fileUri = disc.fileUri + "?wrong")))
                assertEquals(null, archiveDirectory(context, disc.copy(fileName = "wrong")))
                assertEquals(null, archiveDirectory(context, disc, emptyList()))
                val displaced = File(dir.parentFile, "disconnected")
                assertTrue(dir.renameTo(displaced))
                val disconnected = storageLibrary(context, db, all).single { it.game == disc }
                assertTrue(disconnected.missingFolder && !disconnected.removable)
                assertTrue(displaced.renameTo(dir))
                assertTrue(storageLibrary(context, db, all).single { it.game == disc }.ready)
                assertTrue(dir.renameTo(File(dir.parentFile, "verified-backup")))
                storage.run(disc, StorageAction.RESTORE, Uri.fromFile(file))
                assertTrue(!policy.offline(disc.cartridgeId))
                assertEquals("track", File(dir, "data.bin").readText())
                assertEquals(disc, db.gameDao().selectByCartridgeId(disc.cartridgeId))
                storage.run(disc, StorageAction.REMOVE)
                assertEquals(null, db.gameDao().selectByCartridgeId(disc.cartridgeId))
                assertEquals("progress", backup.readText())
                assertTrue(file.readBytes().contentEquals(original))
                val match = session.inspect(Uri.fromFile(file)) {}.single { it.name.endsWith("three.cue") }
                val again = session.install(mapOf(match to disc.systemId)) {}.single()
                assertEquals(again.cartridgeId, disc.cartridgeId)
                assertTrue(db.retiredCartridgeDao().selectAll().isEmpty())
                // Reproduce a pre-upgrade publication that left an ordinary retirement behind.
                val old = RetiredCartridge.fromGame(disc.copy(customName = "Restored name"), 10)
                db.retiredCartridgeDao().insert(listOf(old))
                val journal = LibraryRefreshJournal(context)
                assertTrue(runCatching { journal.prepare(listOf(again), listOf(old)) }.isFailure)
                db.repairManagedIdentities(context)
                assertEquals("Restored name", db.gameDao().selectByCartridgeId(disc.cartridgeId)?.customName)
                assertTrue(db.retiredCartridgeDao().selectAll().isEmpty())
                val title = "PCSE00001"
                val vita =
                    again.copy(
                        id = 0,
                        systemId = "vita",
                        fileUri = requireNotNull(VitaLaunchContract.installedTitleUri(title)),
                        fileName = title,
                        cartridgeId = java.util.UUID.randomUUID().toString(),
                    )
                db.gameDao().insert(listOf(vita))
                val ux = File(context.filesDir, "cartdeck/vita-owner/vita/ux0")
                val app = File(ux, "app/$title")
                app.mkdirs()
                File(app, "eboot.bin").writeText("fixture")
                val progress = File(ux, "user/00/savedata/$title/save")
                progress.parentFile!!.mkdirs()
                progress.writeText("retained")
                for ((part, bytes) in listOf("patch" to 13, "addcont" to 17)) {
                    val component = File(ux, "$part/$title/content")
                    component.parentFile!!.mkdirs()
                    component.writeBytes(ByteArray(bytes))
                }
                val snapshot =
                    com.swordfish.lemuroid.app.shared.filemanager.StorageManagementInventory
                        .inspect(context, emptyList(), 0)
                val sizes = snapshot.titleBytes + ("vita/OTHER/app" to 2000L)
                val missingApp = storageLibrary(context, db, listOf(vita), sizes - "vita/$title/app").single()
                assertEquals(30L, missingApp.bytes)
                assertTrue(!missingApp.ready && !missingApp.removable && missingApp.recovery != null)
                val mixed = storageLibrary(context, db, listOf(again, vita), sizes)
                assertEquals(37L, mixed.last().bytes)
                assertTrue(!mixed.last().shared && mixed.last().ready && !mixed.last().removable)
                assertEquals(0L, mixed.last().recoverable)
                val mirrored = vita.copy(id = 90, cartridgeId = java.util.UUID.randomUUID().toString())
                val sharedTitle = storageLibrary(context, db, listOf(vita, mirrored), sizes)
                assertTrue(sharedTitle.all { it.shared })
                assertEquals(37L, sharedTitle.flatMap { it.files.entries }.distinctBy { it.key }.sumOf { it.value!! })
                journal.prepare(listOf(again, vita))
                assertEquals(null, VitaInstalledCatalogue.read(context))
                VitaInstalledCatalogue.uninstall(context, db, title)
                assertTrue(!journal.pending() && !app.exists())
                assertEquals(null, db.gameDao().selectByCartridgeId(vita.cartridgeId))
                assertEquals("retained", progress.readText())
                assertTrue(dir.isDirectory)
                write(mapOf("../bad.gba" to "bad"))
                assertTrue(runCatching { session.inspect(Uri.fromFile(file)) {} }.isFailure)
                assertTrue(File(context.cacheDir, "archive-review").listFiles()!!.isEmpty())
            } finally {
                session.close()
                db.close()
            }
        }
}
