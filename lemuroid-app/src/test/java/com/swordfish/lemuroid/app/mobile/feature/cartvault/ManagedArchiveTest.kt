package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.room.Room
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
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
                val all = session.install(choices) {}
                assertEquals(3, all.map { it.cartridgeId }.distinct().size)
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
                write(mapOf("../bad.gba" to "bad"))
                assertTrue(runCatching { session.inspect(Uri.fromFile(file)) {} }.isFailure)
                assertTrue(File(context.cacheDir, "archive-review").listFiles()!!.isEmpty())
            } finally {
                session.close()
                db.close()
            }
        }
}
