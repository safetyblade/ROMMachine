package com.swordfish.lemuroid.app.shared.library

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StorageAction
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StorageLifecycle
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StorageOrigin
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.app.mobile.feature.cartvault.storageLibrary
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.LemuroidLibrary
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.dao.Migrations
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
import java.security.MessageDigest
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GameDeleterTest {
    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test fun storageActionsRecheckIdentityAndKeepDetachedMediaAcrossRefresh() =
        runBlocking {
            withLibrary { library, db, provider ->
                provider.files = listOf(file("first.gba", "a"), file("second.gba", "b"))
                library.indexLibrary()
                val games = db.gameDao().selectShelfGames().first()
                val inventory = storageLibrary(context, db, games)
                val first = inventory.first()
                val second = inventory.last()
                assertEquals(StorageOrigin.LINK, first.origin)
                assertEquals("Linked folder", first.location)
                val storage = StorageLifecycle(context, db, deleter(db, { provider.remove(it) }))
                val stale = first.copy(game = first.game.copy(fileUri = second.game.fileUri))
                assertTrue(runCatching { storage.removeOne(stale, StorageAction.DELETE_SOURCE) }.isFailure)
                assertEquals(2, provider.files.size)
                storage.removeOne(first, StorageAction.DETACH)
                assertEquals(2, provider.files.size)
                storage.removeOne(second, StorageAction.DELETE_SOURCE)
                assertEquals(first.game.fileUri, provider.files.single().uri.toString())
                repeat(2) { createLibrary(db, provider).indexLibrary() }
                assertTrue(db.gameDao().selectShelfGames().first().isEmpty())
                assertTrue(db.retiredCartridgeDao().selectAll().any { it.cartridgeId == first.game.cartridgeId })
            }
        }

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
                val away = File(folder.parentFile, "disconnected")
                assertTrue(folder.renameTo(away))
                val refusal =
                    runCatching {
                        deleter(db, { error("managed") }).delete(row, deleteProgress = false)
                    }.exceptionOrNull()
                assertTrue(refusal is InstallationUnavailable)
                assertEquals(row, db.gameDao().selectByCartridgeId(id))
                assertTrue(away.renameTo(folder))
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
                val sibling = File(folder, "alternate.cue").apply { writeText("FILE track02.raw BINARY") }
                assertTrue(runCatching { deleter(db, delete).delete(current, deleteProgress = false) }.isFailure)
                assertTrue((tracks + disc).all { it.exists() })
                assertTrue(sibling.delete())
                val interrupted = GameSourceDeleter { uri -> uri != Uri.fromFile(disc) && delete.delete(uri) }
                assertTrue(runCatching { deleter(db, interrupted).delete(current, deleteProgress = false) }.isFailure)
                assertTrue(tracks.none { it.exists() } && disc.exists())
                assertTrue(db.gameDao().selectByCartridgeId(game.cartridgeId) != null)
                deleter(db, delete).delete(current, deleteProgress = false)
                assertTrue((tracks + disc).none { it.exists() })
                assertTrue(other.isFile)
                assertEquals(game.cartridgeId, db.retiredCartridgeDao().selectAll().single().cartridgeId)
                assertTrue(db.gameDao().selectByCartridgeId(game.cartridgeId) == null)
            }
        }

    @Test
    fun healthSeparatesInformationFilesFromDiscProblems() {
        val notes = List(34) { "readme.txt" to "No supported cartridge match · check file type" }
        val report = notes + ("disc.cue" to "Disc family incomplete or invalid")
        assertEquals(34, report.count(LibraryHealth::ignored))
        assertEquals(1, report.count(LibraryHealth::needsAttention))
        assertEquals("Incomplete discs", LibraryHealth.group(report.last()))
        assertFalse(LibraryHealth.ignored("game.bin" to "No supported cartridge match"))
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
                assertTrue(runCatching { service.delete(restored, deleteProgress = false) }.isFailure)
                assertTrue(track.isFile)
                assertTrue(File(dir, "two.cue").delete())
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
                    val item = storageLibrary(context, db, listOf(row)).single()
                    assertEquals(if (mod) StorageOrigin.RII else StorageOrigin.PATCH, item.origin)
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

    @Test
    fun populatedUpgradeWithRenamedManagedReinstall() =
        runBlocking {
            val name = UUID.randomUUID().toString()

            fun open() =
                Room.databaseBuilder(context, RetrogradeDatabase::class.java, name)
                    .addMigrations(Migrations.VERSION_14_15).allowMainThreadQueries().build()
            val bytes = "owned fixture".toByteArray()
            val hash = MessageDigest.getInstance("SHA-256")
            val id = UUID.nameUUIDFromBytes(hash.digest("gba".toByteArray() + hash.digest(bytes))).toString()
            val folder = File(context.filesDir, "cartvault-installed/$id").apply { mkdirs() }

            fun entry(leaf: String) =
                Game(
                    fileName = leaf, fileUri = Uri.fromFile(File(folder, leaf)).toString(), title = "Game",
                    systemId = "gba", developer = null, coverFrontUrl = null, lastIndexedAt = 10,
                    legacyFileName = "installed-$id.gba", cartridgeId = id,
                )
            val previous = entry("old.gba")
            val current = entry("new.gba")
            File(folder, current.fileName).writeBytes(bytes)
            // Construct the pre-removedFiles schema on this new, private fixture before adding records.
            var db = open()
            try {
                val sql = db.openHelper.writableDatabase
                sql.execSQL("DROP TABLE retired_cartridges")
                Migrations.VERSION_12_13.migrate(sql)
                sql.execSQL(
                    "INSERT INTO retired_cartridges(cartridgeId,formerGameId,fileName,fileUri,title,systemId," +
                        "isFavorite,customName,retiredAt,legacyFileName) " +
                        "VALUES (?,17,?,?,?, 'gba',1,'Player title',11,?)",
                    arrayOf(id, previous.fileName, previous.fileUri, previous.title, previous.legacyFileName),
                )
                db.gameDao().insert(listOf(current))
                sql.version = 14
            } finally {
                db.close()
            }
            db = open()
            try {
                val journal = LibraryRefreshJournal(context)
                val shelf = ShelfStore(context)
                val existing = db.gameDao().selectShelfGames().first()
                val prior = db.retiredCartridgeDao().selectAll()
                val conflict = runCatching { journal.prepare(existing, prior) }.exceptionOrNull()
                assertEquals(JournalProblem.RETIRED_CONFLICT, (conflict as JournalFailure).problem)
                assertFalse(journal.pending())
                db.prepareRefreshJournal(context, journal)
                assertTrue(journal.pending())
                val provider = FakeProvider()
                provider.files = listOf(file("other.gba", "other"))
                createLibrary(db, provider).indexLibrary()
                // Kill the DB connection after the index commit. A fresh opener must
                // finish replay without issuing a second install or losing progress.
                db.close()
                db = open()
                val after = db.gameDao().selectShelfGames().first()
                LibraryRefreshJournal(context).reconcile(after, shelf, db.retiredCartridgeDao().selectAll())
                assertFalse(journal.pending())
                val recovered = after.single { it.cartridgeId == id }
                assertEquals("Player title", recovered.customName)
                assertTrue(recovered.isFavorite)
                assertTrue(after.size >= 2)
                val inventory = storageLibrary(context, db, after)
                val installed = inventory.single { it.game.cartridgeId == id }
                assertTrue(installed.managed)
                assertEquals(bytes.size.toLong(), installed.bytes)
                db.prepareRefreshJournal(context, journal)
                journal.reconcile(after, shelf, db.retiredCartridgeDao().selectAll())
                assertFalse(journal.pending())
                assertTrue(File(folder, current.fileName).readBytes().contentEquals(bytes))
                val linked = inventory.single { it.game.fileUri == provider.files.single().uri.toString() }
                val storage = StorageLifecycle(context, db, deleter(db, { error("must keep source") }))
                storage.removeOne(linked, StorageAction.DETACH)
                db.close()
                db = open()
                createLibrary(db, provider).indexLibrary()
                assertEquals(null, db.gameDao().selectByCartridgeId(linked.game.cartridgeId))
                assertEquals(id, db.gameDao().selectByCartridgeId(id)?.cartridgeId)
                assertTrue(File(folder, current.fileName).readBytes().contentEquals(bytes))
                assertEquals(1, provider.files.size)
            } finally {
                db.close()
            }
        }

    @Test
    fun detachedAndUnverifiedCollisionsStayProtected() =
        runBlocking {
            withLibrary { _, db, _ ->
                val id = UUID.randomUUID().toString()
                val base = File(context.filesDir, "cartvault-installed/$id")
                val live =
                    Game(
                        fileName = "private.gba",
                        fileUri = Uri.fromFile(File(base, "private.gba")).toString(),
                        title = "Secret",
                        systemId = "gba",
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 1,
                        cartridgeId = id,
                    )
                db.gameDao().insert(listOf(live))
                val previous =
                    live.copy(
                        fileName = "prior.gba",
                        fileUri = Uri.fromFile(File(base, "prior.gba")).toString(),
                    )
                val ordinary = RetiredCartridge.fromGame(previous, 2)
                for (record in listOf(ordinary, ordinary.copy(removedFiles = "[]"))) {
                    db.retiredCartridgeDao().insert(listOf(record))
                    val journal = LibraryRefreshJournal(context)
                    val error = runCatching { db.prepareRefreshJournal(context, journal) }.exceptionOrNull()
                    val report = LibraryRefreshFailure.report("run", "journal_prepare", requireNotNull(error))
                    val category = if (record.removedFiles == null) "retired" else "detached"
                    assertTrue(report.contains("journal_${category}_conflict"))
                    assertFalse(report.contains("Secret") || report.contains("private") || report.contains(id))
                    assertFalse(journal.pending())
                    assertEquals(record, db.retiredCartridgeDao().selectAll().single())
                    assertEquals(live.title, db.gameDao().selectByCartridgeId(id)?.title)
                    db.retiredCartridgeDao().delete(listOf(record))
                }
            }
        }

    @Test
    fun upgradedMixedOwnershipReplaysWithDeferredPairsAndStorage() =
        runBlocking {
            val databaseName = UUID.randomUUID().toString()

            fun open() =
                Room.databaseBuilder(context, RetrogradeDatabase::class.java, databaseName)
                    .addMigrations(Migrations.VERSION_14_15).allowMainThreadQueries().build()

            fun row(uri: String) =
                Game(
                    fileUri = uri,
                    fileName = "private.gba",
                    title = "Secret",
                    systemId = "gba",
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 1,
                )
            val source = row("content://test/exact")
            val grant = row("content://example.documents/tree/new/document/item")
            val mismatch = row("content://test/new-name")
            val detached = row("content://test/detached")
            val system = row("content://test/other-console")
            val member = row("content://example.documents/document/archive#one")
            val owners = listOf(source, grant, mismatch, detached, system, member)
            val missing = row("content://test/gone")
            val old =
                listOf(
                    source,
                    grant.copy(fileUri = "content://example.documents/tree/old/document/item"),
                    mismatch.copy(fileUri = "content://test/old-name"),
                    system.copy(systemId = "psp"),
                    member.copy(fileUri = "content://example.documents/document/archive#two"),
                )
            var db = open()
            try {
                val sql = db.openHelper.writableDatabase
                sql.execSQL("DROP TABLE retired_cartridges")
                Migrations.VERSION_12_13.migrate(sql)
                db.gameDao().insert(owners + missing)
                old.forEachIndexed { index, game ->
                    sql.execSQL(
                        "INSERT INTO retired_cartridges(cartridgeId,formerGameId,fileName,fileUri,title,systemId," +
                            "isFavorite,customName,retiredAt,legacyFileName) VALUES (?,?,?,?,?,?,1,'Recovered',2,?)",
                        arrayOf(
                            game.cartridgeId,
                            50 + index,
                            game.fileName,
                            game.fileUri,
                            game.title,
                            game.systemId,
                            "prior.gba",
                        ),
                    )
                }
                sql.version = 14
            } finally {
                db.close()
            }
            db = open()
            try {
                val removed = RetiredCartridge.fromGame(detached, 3).copy(removedFiles = "[]")
                db.retiredCartridgeDao().insert(listOf(removed))
                val shelf = ShelfStore(context)
                val provider = FakeProvider()
                provider.files = listOf(
                    file("exact.gba", "exact"), file("new.gba", "new"), file("other.gba", "old-name"),
                    file("detached.gba", "detached"),
                ) + BaseStorageFile("renamed.gba", 100, Uri.parse(grant.fileUri))
                val before = db.gameDao().selectShelfGames().first()
                val failure =
                    runCatching {
                        LibraryRefreshJournal(context).prepare(before, db.retiredCartridgeDao().selectAll())
                    }.exceptionOrNull()
                assertEquals(JournalProblem.RETIRED_CONFLICT, (failure as JournalFailure).problem)
                val phases = mutableListOf<String>()
                val journal = LibraryRefreshJournal(context)
                var held = emptyList<OwnershipPair>()
                db.prepareRefreshJournal(context, journal, { phases += it }) { held = it }
                assertEquals("journal_prepare", phases.last())
                assertTrue(journal.pending())
                assertEquals(
                    setOf(OwnershipKind.DETACHED, OwnershipKind.CHANGED, OwnershipKind.SYSTEM, OwnershipKind.MEMBER),
                    held.map { it.kind }.toSet(),
                )
                val report = LibraryRefreshFailure.protectedReport("run", held)
                assertTrue("detached=1" in report && "member=1" in report)
                assertFalse(
                    "Secret" in report || "private" in report || "content:" in report || mismatch.cartridgeId in report,
                )
                // Simulate an interrupted scan before Room commit, then replay from the reopened database.
                db.close()
                db = open()

                suspend fun replay() {
                    db.replayRefreshJournal(LibraryRefreshJournal(context), shelf)
                    assertFalse(journal.pending())
                }
                replay()
                repeat(2) {
                    db.prepareRefreshJournal(context, journal) { assertEquals(4, it.size) }
                    createLibrary(db, provider).indexLibrary()
                    db.close()
                    db = open()
                    replay()
                    val live = db.gameDao().selectShelfGames().first()
                    assertEquals(owners.size + 1, live.size)
                    assertTrue(live.any { it.fileUri == "content://test/new" })
                    assertNull(db.gameDao().selectByCartridgeId(missing.cartridgeId))
                    for (owner in owners) {
                        val current = live.single { it.cartridgeId == owner.cartridgeId }
                        assertEquals(before.single { it.cartridgeId == owner.cartridgeId }.id, current.id)
                        if (owner in listOf(source, grant)) {
                            assertEquals("Recovered", current.customName)
                            assertEquals("prior.gba", current.legacyFileName)
                        }
                    }
                    assertEquals(held.toSet(), db.ownershipPairs(context).toSet())
                    assertTrue(removed in db.retiredCartridgeDao().selectAll())
                    assertEquals(live.size, storageLibrary(context, db, live).size)
                }
                val chosen = held.single { it.live.cartridgeId == mismatch.cartridgeId }
                assertTrue(runCatching { db.confirmOwnership(context, held.single { it.old == removed }) }.isFailure)
                assertTrue(runCatching { db.confirmOwnership(context, chosen.copy(live = mismatch)) }.isFailure)
                db.confirmOwnership(context, chosen)
                assertEquals("Recovered", db.gameDao().selectByCartridgeId(mismatch.cartridgeId)?.customName)
                assertEquals(3, db.ownershipPairs(context).size)
                db.prepareRefreshJournal(context, journal) { assertEquals(3, it.size) }
                replay()
            } finally {
                db.close()
            }
        }

    @Test
    fun protectedReplayRefusesChangedOwnershipAndRetainsTheJournal() =
        runBlocking {
            withLibrary { _, db, _ ->
                val owner =
                    Game(
                        fileUri = "content://test/now",
                        fileName = "now.gba",
                        title = "Private",
                        systemId = "gba",
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 1,
                    )
                val old = RetiredCartridge.fromGame(owner.copy(fileUri = "content://test/old"), 3)
                db.gameDao().insert(listOf(owner))
                db.retiredCartridgeDao().insert(listOf(old))
                val journal = LibraryRefreshJournal(context)
                db.prepareRefreshJournal(context, journal) { assertEquals(1, it.size) }
                val games = db.gameDao().selectShelfGames().first()
                val shelf = ShelfStore(context)
                val failure =
                    runCatching {
                        journal.reconcile(games, shelf, listOf(old.copy(removedFiles = "[]")))
                    }.exceptionOrNull()
                assertEquals(JournalProblem.OWNERSHIP_CHANGED, (failure as JournalFailure).problem)
                assertTrue(journal.pending())
                assertTrue(runCatching { db.confirmOwnership(context, db.ownershipPairs(context).single()) }.isFailure)
                journal.reconcile(games, shelf, listOf(old))
                assertFalse(journal.pending())
            }
        }

    private suspend fun withLibrary(block: suspend (LemuroidLibrary, RetrogradeDatabase, FakeProvider) -> Unit) {
        val db =
            Room
                .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        val provider = FakeProvider()
        val library = createLibrary(db, provider)
        try {
            block(library, db, provider)
        } finally {
            db.close()
        }
    }

    private fun createLibrary(
        db: RetrogradeDatabase,
        provider: FakeProvider,
    ): LemuroidLibrary {
        val metadata =
            object : GameMetadataProvider {
                override suspend fun retrieveMetadata(storageFile: StorageFile) =
                    GameMetadata(storageFile.extensionlessName, "gba", storageFile.name, null, null)
            }
        return LemuroidLibrary(
            db,
            Lazy { StorageProviderRegistry(context, setOf(provider)) },
            Lazy { metadata },
            BiosManager(DirectoriesManager(context)),
            CustomCoverManager(context),
        )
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
