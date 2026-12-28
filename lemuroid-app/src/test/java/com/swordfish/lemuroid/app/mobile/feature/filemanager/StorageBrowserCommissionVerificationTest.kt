package com.swordfish.lemuroid.app.mobile.feature.filemanager

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.swordfish.lemuroid.app.mobile.feature.cartvault.OwnershipReview
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StorageManagerPanel
import com.swordfish.lemuroid.app.mobile.feature.main.MainRoute
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalStudioClock
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.feature.shelf.StudioClock
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.filemanager.SafFileStore
import com.swordfish.lemuroid.app.shared.filemanager.StorageCategoryId
import com.swordfish.lemuroid.app.shared.filemanager.StorageKind
import com.swordfish.lemuroid.app.shared.filemanager.StorageLocation
import com.swordfish.lemuroid.app.shared.filemanager.StorageManagementInventory
import com.swordfish.lemuroid.app.shared.library.LibraryHealth
import com.swordfish.lemuroid.app.shared.library.LibraryRefreshJournal
import com.swordfish.lemuroid.app.shared.library.prepareRefreshJournal
import com.swordfish.lemuroid.app.shared.library.replayRefreshJournal
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.MiniatureCartAvatar
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.dao.Migrations
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorageBrowserCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun reviewFollowsEvidenceAndNeverHidesChangedMedia() {
        val context = compose.activity.applicationContext
        val problem = "Example.cue" to "Incomplete disc"
        val items = listOf(problem)

        fun scan(key: String) = LibraryHealth.record(context, items, 0, 0, mapOf(problem to listOf(key)))
        scan("initial")
        LibraryHealth.toggle(context, problem, items)
        scan("initial")
        assertEquals(0, LibraryHealth.attention(context, items))
        scan("changed")
        assertEquals(1, LibraryHealth.attention(context, items))
        scan("initial")
        assertEquals(1, LibraryHealth.attention(context, items))
    }

    @Test
    @Config(qualifiers = "w390dp-h820dp-port")
    fun contourPreviews() {
        val clock = StudioClock()
        val a = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-ascension")
        compose.setContent {
            CartridgeLibraryTheme(a) {
                androidx.compose.runtime.CompositionLocalProvider(LocalStudioClock provides clock) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            CartdeckAppearancePreview(a, height = 206.dp)
                            CartdeckAppearancePreview(
                                CartdeckCuratedDesigns.apply(a, "c11-disco-dream"),
                                height = 206.dp,
                            )
                            CartdeckAppearancePreview(
                                CartdeckCuratedDesigns.apply(a, "c11-midnight-aurora"),
                                height = 206.dp,
                            )
                        }
                    }
                }
            }
        }
        listOf(0L, 1200L, 3100L).forEach { time ->
            compose.runOnIdle { clock.time.longValue = time }
            captureScreen("custom12-contours-$time.png")
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h820dp-port")
    fun customElevenFrames() {
        val clock = StudioClock()
        val page = androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent {
            val design = CartdeckCuratedDesigns.designerCollections.takeLast(5)[page.intValue]
            val a = CartdeckCuratedDesigns.apply(ShelfAppearance(), design.id)
            CartridgeLibraryTheme(a) {
                androidx.compose.runtime.CompositionLocalProvider(LocalStudioClock provides clock) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            androidx.compose.material3.Text(design.title)
                            MiniatureCartAvatar(CartProfileIdentity().cart, "Preview", Modifier.size(128.dp))
                            CartdeckAppearancePreview(a, height = 208.dp)
                            com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckApplicationUiPreview(a)
                        }
                    }
                }
            }
        }
        repeat(5) { i ->
            compose.runOnIdle {
                page.intValue = i
                clock.time.longValue = 1900L + i * 800
            }
            captureScreen("custom11-$i.png")
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h820dp-port")
    fun livingCollectionFrames() {
        val clock = StudioClock()
        val identity = CartProfileIdentity()
        val a = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-roxy-retro-lounge")
        compose.setContent {
            CartridgeLibraryTheme(a) {
                androidx.compose.runtime.CompositionLocalProvider(LocalStudioClock provides clock) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            MiniatureCartAvatar(identity.cart, "Motion sample", Modifier.size(180.dp))
                            CartdeckAppearancePreview(a)
                            CartdeckAppearancePreview(CartdeckCuratedDesigns.apply(a, "c06-ascension"))
                            CartdeckAppearancePreview(CartdeckCuratedDesigns.apply(a, "c06-phantom-spirit"))
                        }
                    }
                }
            }
        }
        listOf(0L, 380L, 2600L, 4700L).forEach { time ->
            compose.runOnIdle { clock.time.longValue = time }
            captureScreen("living-$time.png")
        }
    }

    private fun sampleGames(): List<Game> =
        listOf(
            Game(
                id = 1,
                fileName = "final-fire.gba",
                fileUri = "file:///roms/gba/final-fire.gba",
                title = "Final Fire",
                systemId = SystemID.GBA.dbname,
                developer = "Nintendo",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-gba-final-fire",
            ),
            Game(
                id = 2,
                fileName = "ape-escape.chd",
                fileUri = "file:///roms/psx/ape-escape.chd",
                title = "Ape Escape",
                systemId = SystemID.PSX.dbname,
                developer = "SCE Japan Studio",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-psx-ape-escape",
            ),
        )

    @Test
    @Config(qualifiers = "w390dp-h820dp-port")
    fun protectedLibraryPortrait() = verifyProtectedLibrary("portrait")

    @Test
    @Config(qualifiers = "w820dp-h390dp-land")
    fun protectedLibraryLandscape() = verifyProtectedLibrary("landscape")

    private fun verifyProtectedLibrary(orientation: String) {
        val context = compose.activity

        fun open() =
            Room.databaseBuilder(context, RetrogradeDatabase::class.java, "upgrade-$orientation")
                .addMigrations(Migrations.VERSION_14_15).allowMainThreadQueries().build()
        val games = sampleGames()
        val game = games.first()

        fun withOpenDatabase(block: (RetrogradeDatabase) -> Unit) {
            val database = open()
            try {
                block(database)
            } finally {
                database.close()
            }
        }
        withOpenDatabase { db ->
            val sql = db.openHelper.writableDatabase
            sql.execSQL("DROP TABLE retired_cartridges")
            Migrations.VERSION_12_13.migrate(sql)
            runBlocking { db.gameDao().insert(games) }
            sql.execSQL(
                "INSERT INTO retired_cartridges(cartridgeId,formerGameId,fileName,fileUri,title,systemId," +
                    "isFavorite,retiredAt) VALUES (?,42,'early.gba','file:///prior/early.gba','Early',?,1,2)",
                arrayOf(game.cartridgeId, game.systemId),
            )
            sql.version = 14
        }
        withOpenDatabase { db ->
            val live =
                runBlocking {
                    val journal = LibraryRefreshJournal(context)
                    db.prepareRefreshJournal(context, journal) { assertEquals(1, it.size) }
                    db.replayRefreshJournal(journal, ShelfStore(context))
                    db.gameDao().selectShelfGames().first()
                }
            val snapshot = StorageManagementInventory.inspect(context, emptyList(), 0)
            val manager = mutableStateOf(false)
            compose.setContent {
                CartridgeLibraryTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                            if (manager.value) {
                                StorageManagerPanel(snapshot, live, db, null, null, { false }, 0, {}, null) {}
                            } else {
                                OwnershipReview(db, true) { false }
                            }
                        }
                    }
                }
            }

            fun waitFor(label: String) {
                compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            }
            val review = "Review protected cartridges · 1"
            waitFor(review)
            compose.onNodeWithText(review).performClick()
            waitFor("These are the same cartridge")
            captureScreen("ownership-$orientation.png")
            compose.onNodeWithText("These are the same cartridge").performClick()
            waitFor("Confirm matching cartridge")
            compose.onNodeWithText("Confirm matching cartridge").performClick()
            waitFor("Manager approval required.")
            assertEquals(1, runBlocking { db.retiredCartridgeDao().selectAll().size })
            compose.runOnIdle { manager.value = true }
            val installed = "Installed library · 2 cartridges"
            waitFor(installed)
            captureScreen("storage-dashboard-$orientation.png")
            compose.onNodeWithText("Library health").performScrollTo().performClick()
            waitFor("Last library refresh")
            captureScreen("library-health-$orientation.png")
            compose.onNodeWithText("Library health ▾").performScrollTo().performClick()
            compose.onNodeWithText("Overview").performClick()
            waitFor(installed)
            compose.onNodeWithText(installed).performClick()
            waitFor("Search games or consoles")
            captureScreen("storage-upgrade-$orientation.png")
        }
    }

    private fun captureScreen(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView.rootView
        val width = root.width.coerceAtLeast(1)
        val height = root.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val outDir = File("build/reports/product-screens").apply { mkdirs() }
        File(outDir, name).outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun seedPopulatedStorage(context: android.content.Context): Map<String, File> {
        val dirs = DirectoriesManager(context)
        val saveFile =
            File(dirs.getSavesDirectory(), "final-fire.srm").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(32_768) { 0x33 })
            }
        val stateFile =
            File(dirs.getStatesDirectory(), "final-fire.state0").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(65_536) { 0x44 })
            }
        val backupFile =
            File(context.filesDir, "backups/final-fire-backup.cartsave").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(12_288) { 0x55 })
            }
        val ps2Native =
            File(context.filesDir, "native/ps2/armsx2/memcards/Mcd001.ps2").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(98_304) { 0x77 })
            }
        val ps3Native =
            File(context.filesDir, "native/ps3/armsx3/guest/dev_hdd0/game/NPUB30001/EBOOT.BIN").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(131_072) { 0x12 })
            }
        val biosFile =
            File(dirs.getSystemDirectory(), "scph5501.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(524_288) { 0x22 })
            }
        val coverFile =
            File(context.filesDir, "custom-covers/final-fire.png").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(8_192) { 0x19 })
            }
        val stagedRom =
            File(context.cacheDir, "storage-framework-games/psx/ape-escape/ape-escape-staged.chd").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(163_840) { 0x0A })
            }
        val imageCache =
            File(context.cacheDir, "image_cache/thumb-01.webp").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(24_576) { 0x0B })
            }
        val tempFile =
            File(context.filesDir, "file-manager/import.tmp").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4_096) { 0x0C })
            }
        return mapOf(
            "save" to saveFile,
            "state" to stateFile,
            "backup" to backupFile,
            "ps2" to ps2Native,
            "ps3" to ps3Native,
            "bios" to biosFile,
            "cover" to coverFile,
            "stagedRom" to stagedRom,
            "imageCache" to imageCache,
            "temp" to tempFile,
        )
    }

    @Test
    fun safFileStoreAcceptsSymlinkedAppPrivateDirectoryWithoutCrashing() {
        val context = compose.activity.applicationContext
        val realDir = File(context.filesDir, "real-app-workspace").apply { mkdirs() }
        val symlinkParent = File(context.cacheDir, "symlink-parent").apply { mkdirs() }
        val symlinkDir = File(symlinkParent, "linked-workspace")
        if (symlinkDir.exists()) symlinkDir.delete()
        Files.createSymbolicLink(symlinkDir.toPath(), realDir.toPath())

        val store = SafFileStore(context)
        store.registerAppPrivate("app-private", "Managed file workspace", symlinkDir)

        val location = store.location("app-private")
        assertNotNull("Expected symlinked app-private directory to register cleanly", location)
        assertTrue(location!!.readable)
        assertTrue(location.writable)
        assertNotNull(store.list("app-private", ""))
    }

    @Test
    fun installationRootsAreAccountedForAndSurviveCleanup() {
        val context = compose.activity.applicationContext
        val installedFiles =
            listOf(
                File(context.noBackupFilesDir, "riivolution/test/package/main"),
                File(context.filesDir, "cartdeck/vita-owner/vita/ux0/app/TEST/game"),
                File(context.filesDir, "cartdeck/vita-owner/vita/ux0/data/TEST/extra"),
                File(context.filesDir, "native/ps3/rpcs3-libretro/system/rpcs3/dev_hdd0/game/TEST/pkg"),
            )
        installedFiles.forEach {
            it.parentFile!!.mkdirs()
            it.writeText("keep")
        }
        val snapshot = StorageManagementInventory.inspect(context, emptyList(), 0)
        val entries = snapshot.categories.single { it.category == StorageCategoryId.NATIVE_CONSOLE_CONTENT }.entries
        for (part in listOf("Riivolution", "Vita · installed", "supplementary data", "PS3 · installed")) {
            assertTrue(entries.any { part in it.label && it.bytes >= 4 && it.reclaimableBytes == 0L })
        }
        runBlocking { StorageManagementInventory.cleanDisposableStorage(context).getOrThrow() }
        installedFiles.forEach { assertEquals("keep", it.readText()) }
    }

    @Test
    fun storageInventoryCountsWithoutDoubleCountingAndSafeCleanupProtectsUserData() {
        val context = compose.activity.applicationContext
        val seeded = seedPopulatedStorage(context)
        val saveBytesBefore = seeded.getValue("save").readBytes()
        val stateBytesBefore = seeded.getValue("state").readBytes()
        val biosBytesBefore = seeded.getValue("bios").readBytes()
        val ps2BytesBefore = seeded.getValue("ps2").readBytes()
        val ps3BytesBefore = seeded.getValue("ps3").readBytes()
        val coverBytesBefore = seeded.getValue("cover").readBytes()

        val externalLocations =
            listOf(
                StorageLocation(
                    id = "saf-tree-roms",
                    displayName = "SD Card ROMs",
                    kind = StorageKind.USER_SELECTED,
                    readable = true,
                    writable = true,
                ),
            )
        val snapshot = StorageManagementInventory.inspect(context, externalLocations, interruptedOperationCount = 1)

        val categorySum = snapshot.categories.sumOf { it.bytes }
        assertEquals(
            "Total managed bytes must equal exact sum of non-overlapping category bytes",
            snapshot.totalManagedBytes,
            categorySum,
        )
        assertEquals(1, snapshot.externalLocations.size)
        assertEquals("SD Card ROMs", snapshot.externalLocations.single().displayName)
        assertEquals(1, snapshot.interruptedOperationCount)

        val byId = snapshot.categories.associateBy { it.category }
        assertTrue(byId.getValue(StorageCategoryId.IN_GAME_SAVES).bytes >= 32_768L)
        assertTrue(byId.getValue(StorageCategoryId.SAVE_STATES).bytes >= 65_536L)
        assertTrue(byId.getValue(StorageCategoryId.BACKUP_SNAPSHOTS).bytes >= 12_288L)
        assertTrue(byId.getValue(StorageCategoryId.NATIVE_CONSOLE_CONTENT).bytes >= 98_304L + 131_072L)
        assertTrue(byId.getValue(StorageCategoryId.FIRMWARE_AND_BIOS).bytes >= 524_288L)
        assertTrue(byId.getValue(StorageCategoryId.ARTWORK_AND_IMAGES).bytes >= 8_192L + 24_576L)
        assertTrue(byId.getValue(StorageCategoryId.ARTWORK_AND_IMAGES).reclaimableBytes >= 24_576L)
        assertTrue(byId.getValue(StorageCategoryId.STAGED_ROM_COPIES).reclaimableBytes >= 163_840L)
        assertTrue(snapshot.totalReclaimableBytes >= 163_840L + 24_576L)

        val cleanup = runBlocking { StorageManagementInventory.cleanDisposableStorage(context) }
        assertTrue("Expected safe disposable cache cleanup to succeed", cleanup.isSuccess)
        assertTrue("Expected disposable cache bytes to be reclaimed", cleanup.getOrDefault(0L) > 0L)
        assertFalse("Staged ROM copy should be cleaned", seeded.getValue("stagedRom").exists())
        assertFalse("Image cache thumbnail should be cleaned", seeded.getValue("imageCache").exists())

        // Every protected file must remain intact byte-for-byte.
        assertArrayEquals(saveBytesBefore, seeded.getValue("save").readBytes())
        assertArrayEquals(stateBytesBefore, seeded.getValue("state").readBytes())
        assertArrayEquals(biosBytesBefore, seeded.getValue("bios").readBytes())
        assertArrayEquals(ps2BytesBefore, seeded.getValue("ps2").readBytes())
        assertArrayEquals(ps3BytesBefore, seeded.getValue("ps3").readBytes())
        assertArrayEquals(coverBytesBefore, seeded.getValue("cover").readBytes())
    }

    @Test
    fun settingsRouteNavigatesToStorageBrowserAndRendersBreakdownAndDrilldown() {
        val context = compose.activity.applicationContext
        seedPopulatedStorage(context)
        val dirs = DirectoriesManager(context)
        val biosManager = BiosManager(dirs)
        val games = sampleGames()
        val binding = CartridgeSaveBinding(dirs, installedGames = { games })
        val db = Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java).allowMainThreadQueries().build()
        try {
            compose.setContent {
                CartridgeLibraryTheme {
                    val navController = rememberNavController()
                    NavHost(
                        navController = navController,
                        startDestination = MainRoute.SETTINGS.route,
                    ) {
                        composable(MainRoute.SETTINGS.route) {
                            androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                                androidx.compose.foundation.layout.Column {
                                    androidx.compose.material3.Text("Shelf & library")
                                    androidx.compose.material3.Button(
                                        onClick = {
                                            navController.navigate("files/${FileManagerEntry.SETTINGS_STORAGE.name}")
                                        },
                                    ) {
                                        androidx.compose.material3.Text("Storage Browser")
                                    }
                                }
                            }
                        }
                        composable(MainRoute.FILE_MANAGER.route) { backStack ->
                            val raw = backStack.arguments?.getString("entry")
                            val entry =
                                FileManagerEntry.entries.firstOrNull { it.name == raw }
                                    ?: FileManagerEntry.SETTINGS_STORAGE
                            FileManagerDestination(
                                entry = entry,
                                biosManager = biosManager,
                                games = games,
                                binding = binding,
                                database = db,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            compose.onNodeWithText("Storage Browser").assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("Storage breakdown by category").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Storage Browser").assertIsDisplayed()
            compose.onNodeWithText("Total app storage:", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Storage breakdown by category").assertIsDisplayed()
            captureScreen("storage-browser-summary.png")

            compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
                .performScrollToNode(
                    androidx.compose.ui.test.hasText("Native console HDD, NAND & content", substring = true),
                )
            compose.onNodeWithText("Native console HDD, NAND & content", substring = true).performClick()
            compose.waitForIdle()
            compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
                .performScrollToNode(
                    androidx.compose.ui.test.hasText("PlayStation 2 (ARMSX2 / Play!)", substring = true),
                )
            compose.onNodeWithText("PlayStation 2 (ARMSX2 / Play!)", substring = true).assertIsDisplayed()
            captureScreen("storage-browser-category-drilldown.png")
        } finally {
            db.close()
        }
    }

    @Test
    fun storageBrowserEmptyStateNeverCrashes() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val biosManager = BiosManager(dirs)
        val binding = CartridgeSaveBinding(dirs, installedGames = { emptyList() })
        val db = Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java).allowMainThreadQueries().build()
        try {
            compose.setContent {
                CartridgeLibraryTheme {
                    FileManagerDestination(
                        entry = FileManagerEntry.SETTINGS_STORAGE,
                        biosManager = biosManager,
                        games = emptyList(),
                        binding = binding,
                        database = db,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("App-managed storage").fetchSemanticsNodes().isNotEmpty()
            }
            captureScreen("storage-browser-empty.png")
        } finally {
            db.close()
        }
    }

    @Test
    fun storageBrowserJuniorLockedStateRendersThemedNoticeWithoutCrashing() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val biosManager = BiosManager(dirs)
        val binding = CartridgeSaveBinding(dirs, installedGames = { emptyList() })
        val registryFile = File(context.filesDir, "cartdeck/profile-registry.txt")
        val store = ProfileRegistryStore(registryFile)
        val previous = store.read()
        try {
            store.write(
                ProfileRegistryState(
                    activeProfileId = "junior-test",
                    profiles =
                        listOf(
                            ManagedProfile(
                                profileId = "junior-test",
                                displayName = "Junior Player",
                                kind = ProfileKind.JUNIOR,
                                archived = false,
                            ),
                        ),
                ),
            )
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            try {
                compose.setContent {
                    CartridgeLibraryTheme {
                        FileManagerDestination(
                            entry = FileManagerEntry.SETTINGS_STORAGE,
                            biosManager = biosManager,
                            games = emptyList(),
                            binding = binding,
                            database = db,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                compose.onNodeWithText("Storage Browser is locked").assertIsDisplayed()
            } finally {
                db.close()
            }
        } finally {
            if (previous != null) {
                store.write(previous)
            } else {
                registryFile.delete()
                File(registryFile.path + ".bak").delete()
            }
        }
    }
}
