package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerStudio
import com.swordfish.lemuroid.app.feature.cartmod.maker.MakerStudioStore
import com.swordfish.lemuroid.app.mobile.feature.cartmod.CartmodCreatorScreen
import com.swordfish.lemuroid.app.mobile.feature.filemanager.FileManagerDestination
import com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveRecordedLibrary
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.game.GameplayPerformanceProbe
import com.swordfish.lemuroid.app.shared.profile.JuniorAllowlistStore
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreen
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreenModel
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.PlayroomItemModel
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileLifecycleManager
import com.swordfish.lemuroid.app.shared.saves.BackupOrigin
import com.swordfish.lemuroid.app.shared.saves.BackupRecord
import com.swordfish.lemuroid.app.shared.saves.NativeApplyRequest
import com.swordfish.lemuroid.app.shared.saves.RestorePlan
import com.swordfish.lemuroid.app.shared.saves.SafeSaveRestoreAdapters
import com.swordfish.lemuroid.app.shared.saves.UnifiedSaveInventoryService
import com.swordfish.lemuroid.app.shared.saves.UnifiedSaveKind
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage3BTo3DVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sampleGames(): List<Game> =
        listOf(
            Game(
                id = 1,
                fileName = "ape-escape.chd",
                fileUri = "file:///roms/psx/ape-escape.chd",
                title = "Ape Escape",
                systemId = SystemID.PSX.dbname,
                developer = "SCE Japan Studio",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-psx-ape-escape",
            ),
            Game(
                id = 2,
                fileName = "demon-souls.iso",
                fileUri = "file:///roms/ps3/demon-souls.iso",
                title = "Demon's Souls",
                systemId = SystemID.PLAYSTATION_3.dbname,
                developer = "FromSoftware",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-ps3-demons-souls",
            ),
            Game(
                id = 3,
                fileName = "link-awakening.gbc",
                fileUri = "file:///roms/gbc/link-awakening.gbc",
                title = "Link's Awakening DX",
                systemId = SystemID.GBC.dbname,
                developer = "Nintendo",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-gbc-links-awakening",
            ),
        )

    @Test
    fun unifiedSaveInventoryAggregatesBoundSavesAndEnforcesEngineCompatibility() =
        runBlocking {
            val context = compose.activity.applicationContext
            val dirs = DirectoriesManager(context)
            val games = sampleGames()
            val binding = CartridgeSaveBinding(dirs, installedGames = { games })

            val batteryFile =
                File(dirs.getSavesDirectory(), "ape-escape.srm").apply {
                    parentFile?.mkdirs()
                    writeBytes(ByteArray(32_768) { 0x42 })
                }
            val ps3Save =
                File(
                    context.filesDir,
                    "native/ps3/armsx3/guest/dev_hdd0/home/00000001/savedata/NPUB30001/PARAM.SFO",
                ).apply {
                    parentFile?.mkdirs()
                    writeBytes(ByteArray(256) { 0x11 })
                }
            assertTrue(batteryFile.isFile)
            assertTrue(ps3Save.isFile)

            val summary = UnifiedSaveInventoryService.collect(context, binding, games)
            assertTrue("Expected unified save inventory to find bound or native saves", summary.records.isNotEmpty())
            assertTrue("Expected PS3 native savedata record", summary.nativeStorageCount >= 1)

            val stateRecord =
                summary.records.first().copy(
                    saveKind = UnifiedSaveKind.SAVE_STATE,
                    engineCompatibility = "swanstation",
                )
            val batteryRecord =
                summary.records.first().copy(
                    saveKind = UnifiedSaveKind.BATTERY_SAVE,
                    engineCompatibility = "Portable battery save",
                )
            assertNull(UnifiedSaveInventoryService.compatibilityRefusal(batteryRecord, "pcsx_rearmed"))
            assertNull(UnifiedSaveInventoryService.compatibilityRefusal(stateRecord, "swanstation"))
            assertNotNull(UnifiedSaveInventoryService.compatibilityRefusal(stateRecord, "pcsx_rearmed"))
        }

    @Test
    fun boundFileRestoreAdapterRestoresAtomicallyAndRefusesEngineMismatch() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val src = File(context.cacheDir, "safesave-src.srm").apply { writeBytes("NEW-SAVE-DATA".toByteArray()) }
        val dst =
            File(dirs.getSavesDirectory(), "cartridges/cart-psx-ape-escape/battery.srm").apply {
                parentFile?.mkdirs()
                writeBytes("OLD-SAVE-DATA".toByteArray())
            }
        val adapter =
            SafeSaveRestoreAdapters.boundFile(
                context = context,
                expectedEngineId = "swanstation",
                destinationFile = dst,
                saveKind = CartSaveArchive.Kind.GAME_SAVE,
                sourceFileProvider = { src },
            )
        val plan =
            RestorePlan(
                targetCartridgeId = "cart-psx-ape-escape",
                backup =
                    BackupRecord(
                        backupId = "backup-01",
                        cartridgeId = "cart-psx-ape-escape",
                        createdAt = 1_000L,
                        origin = BackupOrigin.MANUAL_CAPTURE,
                        sourceImportId = null,
                        sizeBytes = src.length(),
                        sha256 = "0".repeat(64),
                        verified = true,
                    ),
                steps = emptyList(),
            )
        val request =
            NativeApplyRequest(
                plan = plan,
                backupSnapshotId = "backup-01",
                safetySnapshotId = "safety-01",
                targetProfileId = "legacy-local",
                engineId = "swanstation",
                platform = "psx",
            )
        val ok = adapter.applyRestore(request)
        assertTrue(ok.message ?: "Expected restore success", ok.success)
        assertEquals("NEW-SAVE-DATA", dst.readText())

        val mismatch = adapter.applyRestore(request.copy(engineId = "pcsx_rearmed"))
        assertFalse(mismatch.success)
    }

    @Test
    fun juniorAllowlistPersistsAtomicallyAndDefaultsToDeny() {
        val context = compose.activity.applicationContext
        val store = JuniorAllowlistStore.open(context)
        assertEquals(emptySet<String>(), store.approvedFor("junior-1"))

        store.setApproved("junior-1", "cart-gbc-links-awakening", true)
        store.setApproved("junior-1", "cart-psx-ape-escape", true)
        store.setApproved("junior-2", "cart-gbc-links-awakening", true)

        val reopened = JuniorAllowlistStore.open(context)
        assertEquals(setOf("cart-gbc-links-awakening", "cart-psx-ape-escape"), reopened.approvedFor("junior-1"))
        assertEquals(setOf("cart-gbc-links-awakening"), reopened.approvedFor("junior-2"))

        reopened.setApproved("junior-1", "cart-psx-ape-escape", false)
        assertEquals(setOf("cart-gbc-links-awakening"), JuniorAllowlistStore.open(context).approvedFor("junior-1"))
        assertFalse("cart-psx-ape-escape" in JuniorAllowlistStore.open(context).approvedFor("junior-1"))
    }

    @Test
    fun gameplayPerformanceProbeMeasuresStartupSkippedFramesAndInputLatency() {
        val probe = GameplayPerformanceProbe()
        probe.markSessionCreated(1_000L)
        probe.recordCoreFrame(1_240L) // startup = 240ms
        probe.recordCoreFrame(1_256L) // 16ms normal
        probe.recordCoreFrame(1_273L) // 17ms normal
        probe.recordCoreFrame(1_330L) // 57ms gap -> skipped frames
        probe.onPause()
        probe.recordCoreFrame(9_330L) // resumed after 8s pause -> must NOT count as skipped
        probe.recordCoreFrame(9_346L) // 16ms normal
        probe.recordInputDispatchLatency(4L)
        probe.recordInputDispatchLatency(12L)

        val snap = probe.snapshot()
        assertEquals(240L, snap.startupToFirstFrameMs)
        assertEquals(6L, snap.framesObserved)
        assertEquals(2L, snap.framesSkipped)
        assertEquals(57L, snap.longestGapMs)
        assertEquals(2L, snap.inputSamples)
        assertEquals(12L, snap.maxInputLatencyMs)
        assertTrue(snap.summary().contains("startup=240ms"))
        assertTrue(snap.summary().contains("skipped=2"))
        assertTrue(snap.summary().contains("inputLat=8.0ms"))
    }

    @Test
    fun makerStudioFileStoragePersistsProjectsAcrossReopen() {
        val context = compose.activity.applicationContext
        val store = MakerStudioStore.open(context)
        val studio = MakerStudio(store.load())
        val first = studio.create("Vowmarked", 8, 6, "gbc", "11111111-1111-4111-8111-111111111111", 1_000L)
        val second = studio.create("Clockwork Quarry", 8, 6, "gb", "22222222-2222-4222-8222-222222222222", 2_000L)
        assertTrue(first.errors.joinToString(), first.succeeded)
        assertTrue(second.errors.joinToString(), second.succeeded)
        store.save(studio.projects())
        assertEquals(2, studio.projects().size)

        val reopened = MakerStudio(MakerStudioStore.open(context).load())
        val titles = reopened.projects().map { it.project.title }.toSet()
        assertTrue("Vowmarked" in titles)
        assertTrue("Clockwork Quarry" in titles)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3bCartVaultConsolesRendersCleanDarkSurface() {
        val context = compose.activity.applicationContext
        val profileHost = Wave3ProfileHost(context)
        val biosManager = BiosManager(DirectoriesManager(context))
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                CartVaultConsolesDestination(
                    profileHost = profileHost,
                    games = sampleGames(),
                    biosManager = biosManager,
                    onOpenStorageBrowser = {},
                    onOpenSafeSave = {},
                    onOpenFirmware = {},
                    onSupport = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("Firmware & BIOS:", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        capture("stage3b-cartvault-consoles", expectedSurface)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3bProfileManagerRendersJuniorAllowlistCleanly() {
        val context = compose.activity.applicationContext
        val profileHost = Wave3ProfileHost(context)
        val created =
            ProfileLifecycleManager(Wave3JuniorPolicyConfig) { true }.create(
                profileHost.state,
                ManagedProfile(
                    profileId = "junior-alex",
                    displayName = "Alex",
                    kind = ProfileKind.JUNIOR,
                ),
            )
        profileHost.persist(
            (created as com.swordfish.lemuroid.app.shared.profile.ProfileOperation.Applied).state,
        )
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                ProfileManagerDestination(
                    profileHost = profileHost,
                    games = sampleGames(),
                    managerVerified = true,
                    onVerifyManager = {},
                    onOpenPlayroom = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Junior Playroom allowlist", substring = true).assertIsDisplayed()
        capture("stage3b-profile-manager", expectedSurface)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3bSafeSaveLibraryRendersUnifiedInventoryCleanly() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val games = sampleGames()
        val binding = CartridgeSaveBinding(dirs, installedGames = { games })
        File(
            context.filesDir,
            "native/ps3/armsx3/guest/dev_hdd0/home/00000001/savedata/NPUB30001/PARAM.SFO",
        ).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(256) { 0x11 })
        }
        val expectedSurface =
            com.swordfish.lemuroid.app.mobile.feature.product
                .canonicalPurpleGoldCreamPalette()
                .backdrop
                .toArgb()
        compose.setContent {
            CartridgeLibraryTheme {
                SafeSaveRecordedLibrary(
                    games = games,
                    binding = binding,
                    modifier = Modifier.fillMaxSize(),
                    onBack = {},
                )
            }
        }
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("Unified save inventory", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        capture("stage3b-safesave-library", expectedSurface)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3bFileManagerRendersThemedDarkSurface() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val games = sampleGames()
        val binding = CartridgeSaveBinding(dirs, installedGames = { games })
        val db = Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java).allowMainThreadQueries().build()
        var expectedSurface = 0
        try {
            compose.setContent {
                CartridgeLibraryTheme {
                    val color = MaterialTheme.colorScheme.surface.toArgb()
                    SideEffect { expectedSurface = color }
                    FileManagerDestination(
                        entry = FileManagerEntry.CARTVAULT_STORAGE,
                        biosManager = BiosManager(dirs),
                        games = games,
                        binding = binding,
                        database = db,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            compose.waitForIdle()
            capture("stage3b-file-manager", expectedSurface)
        } finally {
            db.close()
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3cJuniorPlayroomRendersOneCartridgeAtATime() {
        val model =
            JuniorPlayroomScreenModel(
                available = true,
                unavailableText = null,
                shelf =
                    listOf(
                        PlayroomItemModel(cartridgeId = "cart-gbc-links-awakening", title = "Link's Awakening DX"),
                        PlayroomItemModel(cartridgeId = "cart-psx-ape-escape", title = "Ape Escape"),
                    ),
                recentlyPlayed = emptyList(),
                favourites = emptyList(),
                showManagerAffordances = true,
                sessionLimitText = null,
                firstUseNote = null,
            )
        var played: String? = null
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    JuniorPlayroomScreen(
                        model = model,
                        onPlay = { played = it },
                        onOpenManagerSettings = {},
                        onDismissFirstUseNote = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Cartridge 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Link's Awakening DX").assertIsDisplayed()
        capture("stage3c-junior-playroom", expectedSurface)

        compose.onNodeWithText("Next").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cartridge 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()
        assertEquals("cart-psx-ape-escape", played)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun stage3dMakerStudioRendersProjectStudioAndEditors() {
        val context = compose.activity.applicationContext
        val store = MakerStudioStore.open(context)
        val studio = MakerStudio(store.load())
        val created = studio.create("Vowmarked", 8, 6, "gbc", "33333333-3333-4333-8333-333333333333", 1_000L)
        assertTrue(created.errors.joinToString(), created.succeeded)
        store.save(studio.projects())
        var expectedSurface = 0
        compose.setContent {
            CartridgeLibraryTheme {
                val color = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { expectedSurface = color }
                CartmodCreatorScreen(
                    games = sampleGames(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("Vowmarked · GBC · 8×6").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        compose.onNodeWithText("CARTMOD Maker Project Studio").assertIsDisplayed()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        capture("stage3d-maker-studio", expectedSurface)
    }

    private fun capture(
        name: String,
        expectedSurface: Int? = null,
    ) {
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                val image = File("build/reports/product-screens", "$name.png")
                check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
                image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                if (expectedSurface != null) {
                    val corners =
                        listOf(
                            0 to 0,
                            bitmap.width - 1 to 0,
                            0 to bitmap.height - 1,
                            bitmap.width - 1 to bitmap.height - 1,
                        )
                    corners.forEach { (x, y) ->
                        assertEquals("Unpainted screen corner at $x,$y", expectedSurface, bitmap.getPixel(x, y))
                    }
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
