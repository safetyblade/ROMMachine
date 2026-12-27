package com.swordfish.lemuroid.app.shared.library

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.LemuroidLibrary
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.DataFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import com.swordfish.lemuroid.lib.library.metadata.GameMetadata
import com.swordfish.lemuroid.lib.library.metadata.GameMetadataProvider
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.GameSourceDeleteProbe
import com.swordfish.lemuroid.lib.storage.GameSourceDeleter
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.lemuroid.lib.storage.StorageFile
import com.swordfish.lemuroid.lib.storage.StorageProvider
import com.swordfish.lemuroid.lib.storage.StorageProviderRegistry
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GameDeleterTest {
    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test fun deliberateRemovalSurvivesRefreshAndCanRestoreTheExactCartridge() =
        runBlocking {
            withLibrary { library, db, provider ->
                provider.files = listOf(file("kept.gba", "kept"))
                library.indexLibrary()
                val game = db.gameDao().selectShelfGames().first().single()
                deleter(db, { error("registration only") }).removeRegistration(game)
                library.indexLibrary()
                assertTrue(db.gameDao().selectShelfGames().first().isEmpty())
                val record = db.retiredCartridgeDao().selectAll().single()
                GameDeleter.restoreRegistration(db, record)
                library.indexLibrary()
                assertEquals(game.cartridgeId, db.gameDao().selectShelfGames().first().single().cartridgeId)
                assertTrue(db.retiredCartridgeDao().selectAll().isEmpty())
            }
        }

    @Test fun archiveUninstallRemovesOnlyTheOwnedDirectory() =
        runBlocking {
            withLibrary { _, db, _ ->
                val id = UUID.randomUUID().toString()
                val folder = File(context.filesDir, "cartvault-installed/$id").apply { mkdirs() }
                val disc = File(folder, "one.cue").apply { writeText("test") }
                File(folder, "track.bin").writeText("track")
                val original = File(context.cacheDir, "one.zip").apply { writeText("original") }
                val game =
                    Game(
                        fileName = disc.name,
                        fileUri = Uri.fromFile(disc).toString(),
                        title = "One",
                        systemId = "psx",
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 1,
                        cartridgeId = id,
                    )
                val row = game.copy(id = db.gameDao().insert(listOf(game)).single().toInt())
                deleter(db, { error("managed") }).delete(row, deleteProgress = false)
                assertFalse(folder.exists())
                assertEquals("original", original.readText())
                assertEquals(id, db.retiredCartridgeDao().selectAll().single().cartridgeId)
            }
        }

    @Test
    fun verifiedGdiDeletionChecksEveryGrantBeforeRemovingTracksAndRetiresOnlySelectedCartridge() =
        runBlocking {
            withLibrary { _, db, _ ->
                val folder = File(context.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
                val disc =
                    File(folder, "Fighter.gdi").apply {
                        writeText("2\n1 0 4 2352 \"Track One.BIN\" 0\n2 4500 0 2352 track02.raw 0")
                    }
                val other = File(folder, "other.bin").apply { writeText("other") }
                val game =
                    Game(
                        fileName = disc.name,
                        fileUri = Uri.fromFile(disc).toString(),
                        title = "Fighter",
                        systemId = "dc",
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 1,
                    )
                val current = game.copy(id = db.gameDao().insert(listOf(game)).single().toInt())
                val tracks =
                    listOf(
                        "Track One.BIN",
                        "track02.raw",
                    ).map { File(folder, it).apply { writeText("track") } }
                db.dataFileDao().insert(
                    tracks.map {
                        DataFile(
                            gameId = current.id,
                            fileName = it.name,
                            fileUri = Uri.fromFile(it).toString(),
                            lastIndexedAt = 1,
                            path = null,
                        )
                    },
                )
                val delete = com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter(context)
                assertThrows(IllegalStateException::class.java) {
                    runBlocking {
                        deleter(
                            db,
                            delete,
                        ) { it != Uri.fromFile(tracks.last()) }.delete(current, deleteProgress = false)
                    }
                }
                assertTrue((tracks + disc).all { it.exists() })
                deleter(db, delete).delete(current, deleteProgress = false)
                assertTrue((tracks + disc).none { it.exists() })
                assertTrue(other.isFile)
                assertEquals(game.cartridgeId, db.retiredCartridgeDao().selectAll().single().cartridgeId)
                assertTrue(db.gameDao().selectByCartridgeId(game.cartridgeId) == null)
            }
        }

    @Test fun removedOwnerStillProtectsCueTrackAndRestoringRecoversDependencies() =
        runBlocking {
            withLibrary { _, db, _ ->
                val dir = File(context.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
                val track = File(dir, "a.bin").apply { writeText("track") }
                val rows =
                    listOf("one", "two").map { name ->
                        val cue = File(dir, "$name.cue").apply { writeText("FILE a.bin BINARY\n  TRACK 01 MODE1/2352") }
                        val game =
                            Game(
                                fileName = cue.name,
                                fileUri = Uri.fromFile(cue).toString(),
                                title = name,
                                systemId = "psx",
                                developer = null,
                                coverFrontUrl = null,
                                lastIndexedAt = 1,
                            )
                        val id = db.gameDao().insert(listOf(game)).single().toInt()
                        db.dataFileDao().insert(
                            DataFile(
                                gameId = id,
                                fileName = track.name,
                                fileUri = Uri.fromFile(track).toString(),
                                lastIndexedAt = 1,
                                path = null,
                            ),
                        )
                        game.copy(id = id)
                    }
                val service = deleter(db, com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter(context))
                service.removeRegistration(rows.first())
                assertTrue(runCatching { service.delete(rows.last(), deleteProgress = false) }.isFailure)
                assertTrue(track.isFile)
                GameDeleter.restoreRegistration(db, db.retiredCartridgeDao().selectAll().single())
                val restored = requireNotNull(db.gameDao().selectByCartridgeId(rows.first().cartridgeId))
                assertEquals("a.bin", db.dataFileDao().selectDataFilesForGame(restored.id).single().fileName)
                db.gameDao().delete(listOf(rows.last()))
                service.delete(restored, deleteProgress = false)
                assertFalse(track.exists())
                assertFalse(File(dir, "one.cue").exists())
            }
        }

    @Test
    fun sharedArchiveMembersDoNotConferPermissionToDeleteTheContainer() =
        runBlocking {
            withLibrary { _, db, _ ->
                val games =
                    listOf("one", "two").map { name ->
                        Game(
                            fileName = "$name.gba",
                            fileUri = "file:///set.7z#cartdeck-archive-entry:$name.gba",
                            title = name,
                            systemId = "gba",
                            developer = null,
                            coverFrontUrl = null,
                            lastIndexedAt = 1,
                        )
                    }
                val row = games.first().copy(id = db.gameDao().insert(games).first().toInt())
                assertThrows(IllegalStateException::class.java) {
                    runBlocking { deleter(db, { error("unexpected removal") }).delete(row, deleteProgress = false) }
                }
                assertEquals(2, db.gameDao().selectShelfGames().first().size)
            }
        }

    @Test
    fun managedRemovalDeletesOnlyItsOwnDirectory() =
        runBlocking {
            withLibrary { _, db, _ ->
                for (mod in listOf(true, false)) {
                    val id = UUID.randomUUID().toString()
                    val root = if (mod) "riivolution" else "cartpatch"
                    val dir = File(context.noBackupFilesDir.canonicalFile, "$root/$id").apply { mkdirs() }
                    val payload = File(dir, "edition-$id.gba").apply { writeText("edition") }
                    val game =
                        Game(
                            fileName = if (mod) "Mod.json" else payload.name,
                            fileUri = if (mod) "cartdeck-rii://installed/$id" else Uri.fromFile(payload).toString(),
                            title = root,
                            systemId = if (mod) "wii" else "gba",
                            developer = null,
                            coverFrontUrl = null,
                            lastIndexedAt = 1,
                            cartridgeId = id,
                        )
                    val row = game.copy(id = db.gameDao().insert(listOf(game)).single().toInt())
                    deleter(db, { error("unexpected source removal") }).delete(row, deleteProgress = false)
                    assertFalse(dir.exists())
                    assertTrue(db.gameDao().selectByCartridgeId(id) == null)
                }
            }
        }

    @Test
    fun deletedGameStaysGoneAcrossRescanAndIdentityIsNotResurrected() =
        runBlocking {
            withLibrary { library, db, provider ->
                val source = file("doomed.gba", "doomed")
                provider.files = listOf(source)
                library.indexLibrary()
                val game =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                val cartridgeId = game.cartridgeId
                // A stale retired record for the same identity must not survive either.
                db.retiredCartridgeDao().insert(listOf(RetiredCartridge.fromGame(game, 1L)))
                val visibility = VaultVisibility(context)
                assertTrue(visibility.setHidden(cartridgeId, true))
                val corrections = GemLocalCorrections(context)
                assertTrue(corrections.saveCustom(game, "My title", "RPG"))

                val deleter = deleter(db, sourceDeleter = { uri -> provider.remove(uri) })
                deleter.delete(game, visibility)

                assertTrue(
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .isEmpty(),
                )
                assertTrue(db.retiredCartridgeDao().selectAll().isEmpty())
                assertFalse(cartridgeId in visibility.hidden.value)
                assertNull(corrections.custom(game))

                // A rescan with the source gone must not bring anything back.
                library.indexLibrary()
                assertTrue(
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .isEmpty(),
                )
                assertTrue(db.retiredCartridgeDao().selectAll().isEmpty())

                // Re-importing the same source starts a new cartridge: the
                // deleted identity, its saves and its records stay deleted.
                provider.files = listOf(source)
                library.indexLibrary()
                val reimported =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                assertNotEquals(cartridgeId, reimported.cartridgeId)
                assertNull(corrections.custom(reimported))
            }
        }

    @Test
    fun deleteAbortsAndKeepsGameWhenStorageRefusesTheSourceFile() =
        runBlocking {
            withLibrary { library, db, provider ->
                provider.files = listOf(file("kept.gba", "kept"))
                library.indexLibrary()
                val game =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()

                val deleter = deleter(db, sourceDeleter = { false })
                assertThrows(IllegalStateException::class.java) {
                    runBlocking { deleter.delete(game) }
                }

                assertEquals(listOf(game), db.gameDao().selectShelfGames().first())
                library.indexLibrary()
                val refreshed =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                assertEquals(game.copy(lastIndexedAt = refreshed.lastIndexedAt), refreshed)
            }
        }

    @Test
    fun deletePreFlightRefusalAbortsBeforeAnyDeleteAttempt() =
        runBlocking {
            withLibrary { library, db, provider ->
                provider.files = listOf(file("preflight.gba", "preflight"))
                library.indexLibrary()
                val game =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()

                var deleteAttempted = false
                val deleter =
                    deleter(db, {
                        deleteAttempted = true
                        true
                    }, probe = { false })
                val error =
                    assertThrows(IllegalStateException::class.java) {
                        runBlocking { deleter.delete(game) }
                    }
                assertTrue(error.message.orEmpty().contains("grant write access"))
                assertFalse(deleteAttempted)
                assertEquals(listOf(game), db.gameDao().selectShelfGames().first())
            }
        }

    @Test
    fun mediaOnlyDeleteAllowsTheSameSourceToRecoverItsCartridgeIdentity() =
        runBlocking {
            withLibrary { library, db, provider ->
                val source =
                    BaseStorageFile(
                        "recoverable.gba",
                        100,
                        Uri.parse("content://com.android.externalstorage.documents/document/primary%3Arecoverable.gba"),
                    )
                provider.files = listOf(source)
                library.indexLibrary()
                val game =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                val corrections = GemLocalCorrections(context)
                assertTrue(corrections.saveCustom(game, "Keep this", "RPG"))

                deleter(db, sourceDeleter = { provider.remove(it) }).delete(game, deleteProgress = false)
                assertEquals(
                    game.cartridgeId,
                    db
                        .retiredCartridgeDao()
                        .selectAll()
                        .single()
                        .cartridgeId,
                )
                assertEquals(emptyList<Game>(), db.gameDao().selectShelfGames().first())

                provider.files = listOf(source)
                library.indexLibrary()
                val reimported =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                assertEquals(game.cartridgeId, reimported.cartridgeId)
                assertEquals(corrections.custom(game), corrections.custom(reimported))
            }
        }

    @Test
    fun automaticAdmissionSkipsNewDiscoveriesButPreservesMovedAndRecoveredCartridges() =
        runBlocking {
            withLibrary { library, db, provider ->
                val original =
                    BaseStorageFile(
                        "original.gba",
                        100,
                        Uri.parse("content://fixture.documents/tree/old/document/primary%3Aoriginal.gba"),
                    )
                val moved =
                    BaseStorageFile(
                        "original.gba",
                        100,
                        Uri.parse("content://fixture.documents/tree/new/document/primary%3Aoriginal.gba"),
                    )
                val fresh = file("fresh.gba", "fresh")
                provider.files = listOf(original)
                library.indexLibrary()
                val originalId = db.gameDao().selectShelfGames().first().single().cartridgeId
                provider.files = listOf(moved, fresh)
                val result = library.indexLibraryWithAdmission({ false })
                assertEquals(1, result.skipped)
                assertEquals(originalId, db.gameDao().selectShelfGames().first().single().cartridgeId)
                assertEquals(moved.uri.toString(), db.gameDao().selectShelfGames().first().single().fileUri)
                assertEquals(listOf(moved, fresh), provider.files)

                provider.files = emptyList()
                library.indexLibraryWithAdmission({ false })
                assertEquals(originalId, db.retiredCartridgeDao().selectAll().single().cartridgeId)
                provider.files = listOf(moved, fresh)
                library.indexLibraryWithAdmission({ false })
                assertEquals(originalId, db.gameDao().selectShelfGames().first().single().cartridgeId)
                library.indexLibrary()
                assertEquals(2, db.gameDao().selectShelfGames().first().size)
            }
        }

    @Test
    fun groupedSourceIsRefusedBeforeAnyProviderMutation() =
        runBlocking {
            withLibrary { library, db, provider ->
                provider.files = listOf(file("kept.gba", "kept"))
                library.indexLibrary()
                val game =
                    db
                        .gameDao()
                        .selectShelfGames()
                        .first()
                        .single()
                db.dataFileDao().insert(
                    DataFile(
                        gameId = game.id,
                        fileName = "track.bin",
                        fileUri = "content://fixture/track",
                        lastIndexedAt = game.lastIndexedAt,
                        path = null,
                    ),
                )
                var attempted = false
                val deleter =
                    deleter(
                        db,
                        sourceDeleter = {
                            attempted = true
                            false
                        },
                    )
                assertThrows(IllegalStateException::class.java) {
                    runBlocking { deleter.delete(game) }
                }
                assertEquals(listOf(game), db.gameDao().selectShelfGames().first())
                assertFalse(attempted)
                assertEquals(1, db.dataFileDao().selectDataFilesForGame(game.id).size)
            }
        }

    @Test
    fun saveTreesAreRemovedForTheDeletedCartridgeOnly() {
        val directories = DirectoriesManager(context)
        val binding =
            CartridgeSaveBinding(
                directories,
                { emptyList() },
                { emptyList() },
            )
        val doomed = UUID.randomUUID().toString()
        val kept = UUID.randomUUID().toString()
        val roots =
            listOf(
                directories.getSavesDirectory(),
                directories.getStatesDirectory(),
                directories.getStatesPreviewDirectory(),
            )
        roots.forEach { root ->
            File(root, "cartridges/$doomed/save.bin").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(1))
            }
            File(root, "cartridges/$kept/save.bin").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(2))
            }
        }
        File(directories.getSaveBindingsDirectory(), "$doomed/sram/shared.active").apply {
            parentFile?.mkdirs()
            writeText("savebinding-v1:$doomed:fresh")
        }
        File(directories.getSaveBindingsDirectory(), "$kept/sram/shared.active").apply {
            parentFile?.mkdirs()
            writeText("savebinding-v1:$kept:fresh")
        }

        binding.deleteCartridgeData(doomed)

        roots.forEach { root ->
            assertFalse(File(root, "cartridges/$doomed").exists())
            assertTrue(File(root, "cartridges/$kept/save.bin").exists())
        }
        assertFalse(File(directories.getSaveBindingsDirectory(), doomed).exists())
        assertTrue(File(directories.getSaveBindingsDirectory(), "$kept/sram/shared.active").exists())
    }

    private fun deleter(
        db: RetrogradeDatabase,
        sourceDeleter: GameSourceDeleter,
        probe: GameSourceDeleteProbe = GameSourceDeleteProbe { true },
    ): GameDeleter {
        val directories = DirectoriesManager(context)
        return GameDeleter(
            context,
            db,
            CartridgeSaveBinding(
                directories,
                { db.retiredCartridgeDao().selectAll() },
                { db.gameDao().selectShelfGames().first() },
            ),
            CustomCoverManager(context),
            sourceDeleter,
            probe,
        )
    }

    private suspend fun withLibrary(block: suspend (LemuroidLibrary, RetrogradeDatabase, FakeProvider) -> Unit) {
        val db =
            Room
                .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        val provider = FakeProvider()
        val metadata =
            object : GameMetadataProvider {
                override suspend fun retrieveMetadata(storageFile: StorageFile) =
                    GameMetadata(storageFile.extensionlessName, "gba", storageFile.name, null, null)
            }
        val library =
            LemuroidLibrary(
                db,
                Lazy { StorageProviderRegistry(context, setOf(provider)) },
                Lazy { metadata },
                BiosManager(DirectoriesManager(context)),
                CustomCoverManager(context),
            )
        try {
            block(library, db, provider)
        } finally {
            db.close()
        }
    }

    private fun file(
        name: String,
        document: String,
    ) = BaseStorageFile(name, 100, Uri.parse("content://test/$document"))

    private class FakeProvider : StorageProvider {
        var files = emptyList<BaseStorageFile>()
        val contents = mutableMapOf<String, String>()

        override val id = "delete-test"
        override val name = id
        override val uriSchemes = listOf("content")
        override val prefsFragmentClass = null
        override val enabledByDefault = true

        fun remove(uri: Uri): Boolean {
            val before = files.size
            files = files.filterNot { it.uri == uri }
            return files.size < before
        }

        override fun listBaseStorageFiles() = flow { emit(files) }

        override fun getStorageFile(baseStorageFile: BaseStorageFile) =
            StorageFile(baseStorageFile.name, baseStorageFile.size, uri = baseStorageFile.uri)

        override fun getInputStream(uri: Uri) = ByteArrayInputStream(contents[uri.toString()].orEmpty().toByteArray())

        override fun getGameRomFiles(
            game: Game,
            dataFiles: List<DataFile>,
            allowVirtualFiles: Boolean,
        ): RomFiles = error("Not used by indexing")
    }
}
