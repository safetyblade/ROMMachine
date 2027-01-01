package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.swordfish.lemuroid.app.mobile.feature.filemanager.FileManagerDestination
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.CheatPanel
import com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveRecordedLibrary
import com.swordfish.lemuroid.app.mobile.feature.shelf.ClipPanel
import com.swordfish.lemuroid.app.mobile.feature.shelf.ClipPanelMode
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawClipPanel
import com.swordfish.lemuroid.app.mobile.feature.shelf.persistPlayerShelf
import com.swordfish.lemuroid.app.mobile.feature.shelf.resolvePlayerShelf
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.game.GameplayPerformanceProbe
import com.swordfish.lemuroid.app.shared.game.cheats.CheatEntry
import com.swordfish.lemuroid.app.shared.game.cheats.CheatSelection
import com.swordfish.lemuroid.app.shared.game.cheats.CheatSession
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

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun cheatPickerDraft() {
        val selection = CheatSelection(compose.activity.cacheDir, "fixture", "original", "ULUS12345")
        val rows = listOf("Fixture A", "Fixture B").map { CheatEntry(it, false, emptyList(), emptyList()) }
        val session = CheatSession("original", "fixture", selection, rows, false, false)
        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    CheatPanel(session) {}
                }
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Fixture A").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Fixture A").performClick()
        compose.onNodeWithText("Unsaved changes").assertIsDisplayed()
        capture("ux04m-cheats")
        compose.onNodeWithText("Disable all").performClick()
        compose.onNodeWithText("All off in draft.").assertExists()
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun clippedCartridgeActions() {
        val mounted = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(1f)) {
                    androidx.compose.foundation.layout.Box(Modifier.height(384.dp)) {
                        CartridgeDetail(
                            sampleGames().first(),
                            {},
                            {},
                            { _, _ -> },
                            {},
                            mounted = mounted.value,
                            onOpenIntelligence = {},
                        )
                    }
                }
            }
        }
        capture("ux04k-regular")
        compose.runOnIdle { mounted.value = true }
        compose.onNodeWithText("Full Setup").assertIsDisplayed()
        compose.onNodeWithText("Game Intelligence").assertIsDisplayed()
        capture("ux04k-mounted")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun compareClipColoursAndPhases() {
        val mode = androidx.compose.runtime.mutableStateOf(ClipPanelMode.PULSE)
        compose.setContent {
            CartridgeLibraryTheme {
                val key = mode.value.name
                val colours =
                    mapOf(
                        "$key.Primary" to 0xFF38BFFFL,
                        "$key.Highlight" to 0xFFFFB455L,
                        "$key.Background" to 0xFF111533L,
                    )
                androidx.compose.foundation.layout.Column {
                    for (custom in listOf(false, true)) {
                        val panel = ClipPanel(mode.value, colours = if (custom) colours else emptyMap())
                        val look =
                            rememberGameplayAppearance(
                                com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance(clipPanel = panel),
                            )
                        for (phase in listOf(0.12f, 0.62f)) {
                            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(198.dp)) {
                                drawClipPanel(look, phase)
                            }
                        }
                    }
                }
            }
        }
        for (variant in ClipPanelMode.entries.filter { it.animated }) {
            compose.runOnIdle { mode.value = variant }
            compose.waitForIdle()
            capture("ux04j-compare-${variant.name}")
        }
    }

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
                profileHost.ensureManagerBaseline(profileHost.state),
                ManagedProfile(
                    profileId = "junior-alex",
                    displayName = "Alex",
                    kind = ProfileKind.JUNIOR,
                ),
            )
        val first = (created as com.swordfish.lemuroid.app.shared.profile.ProfileOperation.Applied).state
        val second = ManagedProfile("junior-lee", "Lee", ProfileKind.JUNIOR)
        profileHost.persist(first.copy(profiles = first.profiles + second))
        val expectedSurface =
            com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials(
                com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns.defaultAppearance(),
            ).roomBackdrop.toArgb()
        compose.setContent {
            CartridgeLibraryTheme {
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
        compose.onNodeWithText("Junior Playroom allowlist", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Edit profile · Alex").performScrollTo().performClick()
        compose.onNodeWithText("Junior Playroom allowlist", substring = true).performScrollTo().assertIsDisplayed()
        capture("stage3b-profile-manager", expectedSurface)
        compose.onNodeWithText("Approve visible", substring = true).performScrollTo().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Clear all").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Back to players").performScrollTo().performClick()
        compose.onNodeWithText("Edit profile · Lee").performScrollTo().performClick()
        compose.onNodeWithText("Junior Playroom allowlist · Lee").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("0 of ", substring = true).assertExists()
        compose.onNodeWithText("Clear all").assertDoesNotExist()
        capture("ux04k-second-child")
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
            com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials(
                com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns.defaultAppearance(),
            ).roomBackdrop.toArgb()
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
        val expectedSurface =
            com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials(
                com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns.defaultAppearance(),
            ).roomBackdrop.toArgb()
        try {
            compose.setContent {
                CartridgeLibraryTheme {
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
        compose.setContent {
            CartridgeLibraryTheme {
                JuniorPlayroomScreen(
                    model = model,
                    onPlay = { played = it },
                    onOpenManagerSettings = {},
                    onDismissFirstUseNote = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Cartridge 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Link's Awakening DX").assertIsDisplayed()
        capture("stage3c-junior-playroom", expectedSurface = null)

        compose.onNodeWithText("Next").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cartridge 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()
        assertEquals("cart-psx-ape-escape", played)
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun cartvaultCompactEditor() = cartvaultEditor("landscape")

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun cartvaultPortraitEditor() = cartvaultEditor("portrait")

    private fun cartvaultEditor(layout: String) {
        val ctx = compose.activity
        val pad =
            com.swordfish.lemuroid.app.shared.input.SavedPad(
                "demo-gamepad",
                "Wireless Controller",
                com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile.Family.XBOX,
                mapOf(96 to 96, 97 to 97, 99 to 99, 100 to 100),
            )
        com.swordfish.lemuroid.app.shared.input.SavedPads(ctx).remember(pad)
        val system = com.swordfish.lemuroid.lib.library.GameSystem.findById("wii")
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.cartvault.ConsoleEditor(
                    system,
                    system.systemCoreConfigs.firstOrNull()?.controllerConfigs?.get(0)?.firstOrNull()?.touchControllerID
                        ?: com.swordfish.lemuroid.app.mobile.feature.gamemenu.nativePreviewController(
                            system.id,
                        ),
                    {
                    },
                    {},
                )
            }
        }
        compose.onNodeWithText("Inherited · Offline").assertExists()
        capture("cartvault-editor-$layout")
        compose.onNodeWithText("Guided mapping").performClick()
        compose.onNodeWithText("Stop mapping").assertExists()
        capture("cartvault-edit-$layout")
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-land")
    fun cartvaultNavigation() {
        val db =
            androidx.room.Room.inMemoryDatabaseBuilder(
                compose.activity,
                com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase::class.java,
            ).allowMainThreadQueries().build()
        try {
            compose.setContent {
                CartridgeLibraryTheme {
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                        enabled = true, games = sampleGames(), onOpenGuest = {
                        }, onOpenShelf = {
                        }, titleDatabase = db, onOpenVitaFirmware = {
                        }, onOpenDeviceFit = {
                        }, onOpenDeviceSetup = {
                        },
                        visibility =
                            com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility(
                                compose.activity,
                            ),
                    )
                }
            }
            capture("cartvault-tablet")
            compose.onNodeWithText("Game Library").performClick()
            capture("ux02-library-start")
            compose.onNodeWithText("Choose library folder").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Install from archive").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Modified games").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("CARTPATCH").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(
                "Add a complete modified game or patch an original.",
            ).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Additional content").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("PSP content").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Refresh library").performScrollTo().assertIsDisplayed()
            capture("ux02-library-end")
            compose.onNodeWithText("‹ Back to CARTVAULT").performScrollTo().performClick()

            compose.onNodeWithText("CARTPATCH").performClick()
            compose.onNodeWithText("Create patched cartridge").assertExists()
            capture("cartvault-patch")
            compose.onNodeWithText("Create patched cartridge").performClick()
            compose.onNodeWithText("Choose base file").assertExists()
            capture("cartvault-create")
            compose.onNodeWithText("‹ Back to CARTVAULT").performClick()
            compose.onNodeWithText("Controller Management").performClick()
            compose.onNodeWithText("Console List").assertExists()
            capture("cartvault-controllers")
        } finally {
            db.close()
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-port")
    fun cartvaultPatchPhone() = patchGallery("portrait")

    @Test
    @Config(qualifiers = "w780dp-h390dp-land")
    fun cartvaultPatchHandheld() = patchGallery("landscape")

    private fun patchGallery(layout: String) {
        val db =
            androidx.room.Room.inMemoryDatabaseBuilder(
                compose.activity,
                com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase::class.java,
            ).allowMainThreadQueries().build()
        try {
            val games =
                listOf("Super Smash Bros. (USA).z64", "Golden Sun.gba", "Super Mario World.sfc").mapIndexed { i, file ->
                    sampleGames().first().copy(
                        id = i + 1,
                        fileName = file,
                        fileUri = "file:///roms/$file",
                        title = file.substringBeforeLast('.'),
                        systemId = listOf("n64", "gba", "snes")[i],
                        cartridgeId = "sample-$i",
                    )
                }
            compose.setContent {
                CartridgeLibraryTheme {
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                        enabled = true, games = games, onOpenGuest = {}, onOpenShelf = {}, titleDatabase = db,
                        onOpenVitaFirmware = {}, onOpenDeviceFit = {}, onOpenDeviceSetup = {}, initialPage = "patch",
                        visibility =
                            com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility(
                                compose.activity,
                            ),
                    )
                }
            }
            compose.onNodeWithText("Create patched cartridge").performClick()
            compose.onNodeWithText("Super Smash Bros. (USA)").assertExists()
            compose.onNodeWithText("Choose base file").assertExists()
            capture("cartpatch-$layout")
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithText("Create patched cartridge").assertExists()
        } finally {
            db.close()
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun cartvaultHomeRetainsConsoleAndLibraryActions() {
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                    enabled = false,
                    games = sampleGames(),
                    onOpenGuest = {},
                    onOpenShelf = {},
                    onOpenVitaFirmware = {},
                    onOpenDeviceFit = {},
                    onOpenDeviceSetup = {},
                    visibility = com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility(compose.activity),
                )
            }
        }
        compose.onNodeWithText("Game Library").assertExists()
        compose.onNodeWithText("Controller Management").assertExists()
        compose.onNodeWithText("CARTPATCH").assertExists()
        compose.onNodeWithText("Device & Storage").assertExists()
        compose.onNodeWithText("PlayStation Vita").assertExists()
        compose.onNodeWithText("Supported").assertExists()
        compose.onNodeWithText("Experimental", substring = true).assertDoesNotExist()
        compose.onNodeWithText("PlayStation 3").assertDoesNotExist()
        compose.onNodeWithText("PC Games").assertDoesNotExist()
        capture("cartvault-home-clean")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun companionRequiresApproval() {
        var requests = 0
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.main.CartlinkManagement(
                    authorise = {
                        requests++
                        false
                    },
                )
            }
        }
        compose.onNodeWithText("Open PokeDesk").performClick()
        compose.waitForIdle()
        assertEquals(1, requests)
        compose.onNodeWithText("Approval required").assertExists()
        capture("cartlink-management")
    }

    @Test
    fun companionRejectsWrongChannelSchemaAndOversizedFields() {
        val raw = """{"v":1,"type":"pin","nonce":"session","title":"Eevee","body":"Normal"}"""
        assertEquals(ReferenceCard("Eevee", "Normal"), parseCard(raw, "session"))
        assertNull(parseCard(raw, "expired"))
        assertNull(parseCard(raw.replace("pin", "launch"), "session"))
        assertNull(parseCard(raw.replace("Normal", "x".repeat(321)), "session"))
        assertNull(parseCard(raw.replace("Normal", "x".repeat(4096)), "session"))
        assertNull(parseCard(raw.replace("1,", "2,"), "session"))
        assertNull(parseCard(raw.replace("1,", "1,\"path\":\"x\","), "session"))
        assertNull(parseCard("not json", "session"))
    }

    @Test
    fun appearanceSwitchKeepsPlayerChoicesAndSharedLayout() {
        val owner = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
        val base = ShelfLayout()
        val selected = base.copy(appearance = base.appearance.choosePreset("green"))
        val saved = persistPlayerShelf(null, selected, "guest")
        val updated = persistPlayerShelf(saved, base.copy(revision = 5), owner)
        assertEquals(selected.appearance, resolvePlayerShelf(updated, "guest").appearance)
        assertEquals(base.appearance, resolvePlayerShelf(updated, owner).appearance)
        assertEquals(5L, resolvePlayerShelf(updated, "guest").revision)
    }

    @Test
    @Config(qualifiers = "w1024dp-h640dp-land")
    fun companionPinsDocksHidesAndRestoresWithoutRecreatingPlay() {
        val game = sampleGames().first()
        com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.save(
            compose.activity,
            game,
            com.swordfish.lemuroid.app.mobile.feature.main.CartlinkCartridgePrefs()
                .withAssignedCompanion(com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRegistry.POKEDECK_ID),
        )
        val state = CompanionState()
        state.reference = ReferenceCard("Eevee", "Normal")
        var mounts = 0
        compose.setContent {
            CartridgeLibraryTheme {
                ReferenceOverlay(game, state, true, play = {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        mounts++
                        onDispose {}
                    }
                    androidx.compose.material3.Text("Playing")
                }) { }
            }
        }
        compose.onNodeWithText("Eevee").assertIsDisplayed()
        capture("cartlink-pinned")
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Right dock").performClick()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Float").assertIsDisplayed()
        capture("cartlink-docked")
        compose.onNodeWithText("Minimise to icon").assertIsDisplayed().performClick()
        compose.onNodeWithText("Show").performClick()
        compose.onNodeWithContentDescription("Card settings").performClick()
        compose.onNodeWithText("Lock position").performClick()
        compose.onNodeWithText("Eevee").assertIsDisplayed()
        compose.onNodeWithText("Playing").assertIsDisplayed()
        assertEquals(1, mounts)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun restartRequiresExplicitConfirmation() {
        var calls = 0
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.gamemenu.RestartGameLink { calls++ }
            }
        }
        compose.onNodeWithText("Restart game").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, calls)
        compose.onNodeWithText("Restart game").performClick()
        compose.onNodeWithText("Restart game?").assertIsDisplayed()
        compose.onNode(hasText("Restart game") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        assertEquals(1, calls)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun guidedFirmwareStepsHaveSeparateReceipts() {
        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column {
                        com.swordfish.lemuroid.app.mobile.feature.settings.bios.GuidedSetup(
                            "PlayStation 3",
                            "Select PS3UPDAT.PUP from PlayStation Support.",
                            "Option 1 · Installed\nOption 2 · Selected for native installation",
                            "Launch a cartridge to finish installation.",
                            false,
                        )
                        com.swordfish.lemuroid.app.mobile.feature.settings.bios.GuidedSetup(
                            "Vita",
                            "Install system firmware and fonts in BIOS.",
                            "Firmware · Ready   Fonts · Missing",
                            "Select the fonts PUP.",
                            false,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Select the fonts PUP.").assertIsDisplayed()
        capture("guided-console-receipts")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun independentGlobalSettingsEntries() {
        var selected = ""
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage {
                    com.swordfish.lemuroid.app.mobile.feature.settings.general.GlobalSettingsMenu { selected = it }
                }
            }
        }
        capture("global-settings")
        for (name in listOf(
            "Appearance",
            "Display",
            "Graphics",
            "Controllers",
            "Audio",
            "Shelf & Library",
            "System & Advanced",
            "Help Centre",
        )) {
            compose.onNodeWithText(name).performScrollTo().assertIsDisplayed().performClick()
            compose.runOnIdle { check(selected == name) }
        }
    }

    @Test
    @Config(qualifiers = "w780dp-h390dp-land")
    fun bothArchiveRoutesUseSameInstaller() {
        val db = Room.inMemoryDatabaseBuilder(compose.activity, RetrogradeDatabase::class.java).build()
        try {
            // Observe both asynchronous Room reads before navigating away or closing the fixture.
            runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                val row =
                    com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
                        .fromGame(sampleGames().first(), 1L).copy(removedFiles = "[]")
                db.retiredCartridgeDao().insert(listOf(row))
            }

            fun awaitLibrary() {
                compose.waitUntil(15000) {
                    compose.onAllNodesWithText("Removed games · 1").fetchSemanticsNodes().size == 1
                }
            }
            compose.setContent {
                CartridgeLibraryTheme {
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                        enabled = true,
                        games = emptyList(),
                        onOpenGuest = {},
                        onOpenShelf = {},
                        titleDatabase = db,
                    )
                }
            }
            compose.onNodeWithText("Install from archive").assertDoesNotExist()
            compose.onNodeWithText("Game Library").performScrollTo().performClick()
            awaitLibrary()
            compose.onNodeWithText("Install from archive").performScrollTo().performClick()
            compose.onNodeWithText("Choose ZIP or 7z").assertIsDisplayed()
            compose.onNodeWithText("ORIGINAL ARCHIVE").assertIsDisplayed()
            capture("graphics-archive")
            compose.onNodeWithText("‹ Library").performClick()
            awaitLibrary()
            compose.onNodeWithText("Install from archive").performScrollTo().assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun graphicsDetail() {
        val game = sampleGames().first().copy(systemId = "gc", title = "Pokémon XD")
        val config =
            com.swordfish.lemuroid.lib.library.GameSystem.findById("gc").systemCoreConfigs.first()
                .copy(coreID = com.swordfish.lemuroid.lib.library.CoreID.DOLPHIN_MODERN)
        compose.setContent {
            CartridgeLibraryTheme {
                com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen(
                    game,
                    libretroHost = true,
                    coreConfig = config,
                    initialSection = "Graphics",
                )
            }
        }
        compose.onNodeWithText("Graphics quality").performScrollTo().assertIsDisplayed()
        capture("graphics-quality")
        compose.onNodeWithText("Edit console defaults").performScrollTo().performClick()
        compose.onNodeWithText("Enhanced detail").performScrollTo().performClick()
        val store = com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore(compose.activity)
        val key = "gc:DOLPHIN_MODERN:dolphin_efb_scale"
        compose.waitUntil(5000) { store.read(null).own.engineOptions[key] == "2" }
        compose.onNodeWithText("Edit this game").performScrollTo().performClick()
        compose.onNodeWithText("Original detail").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).own.engineOptions[key] == "1" }
        assertTrue(store.read(null).own.engineOptions[key] == "2")
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Use console graphics defaults").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Use console graphics defaults").performScrollTo().performClick()
        compose.waitUntil(5000) { store.read(game.cartridgeId).effective.engineOptions[key] == "2" }
    }

    @Test
    fun extraContentKeepsCartridgeIdentity() {
        val record = sampleGames().first().copy(systemId = "wiiu")
        var routed = ""
        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.foundation.layout.Column {
                    MainGameContextActions(
                        record, "Cartridge management", {}, {}, emptyList(), { _, _ -> },
                        false, {}, { _, _ -> }, {}, { _, _ -> }, {},
                        onGameContent = { routed = it.cartridgeId },
                    )
                }
            }
        }
        compose.onNodeWithText("Manage extra content").assertIsDisplayed().performClick()
        assertTrue(routed == record.cartridgeId)
        capture("ux02-extra-content")
    }

    @Test
    fun distinctRemovalActions() {
        val game = androidx.compose.runtime.mutableStateOf(sampleGames().first())
        var action = ""
        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Column {
                        MainGameContextActions(
                            game.value, "More actions", {}, {}, emptyList(), { _, _ -> },
                            false, {}, { _, _ -> }, {}, { _, _ -> }, {}, onHideFromShelf = { action = "hide" },
                            onRemoveRegistration = { action = "remove" }, onDeleteGame = { action = "uninstall" },
                        )
                    }
                }
            }
        }
        capture("graphics-removal")
        compose.onNodeWithText("Hide from Shelf").performClick()
        assertTrue(action == "hide")
        compose.onNodeWithText("Remove from library").performClick()
        assertTrue(action == "remove")
        compose.onNodeWithText("Uninstall").assertDoesNotExist()
        compose.onNodeWithText("Delete game files").performClick()
        assertTrue(action == "uninstall")
        compose.runOnIdle {
            action = ""
            game.value = game.value.copy(fileUri = "file:///private/cartvault-installed/edition/game.chd")
        }
        compose.onNodeWithText("Delete game files").assertDoesNotExist()
        compose.onNodeWithText("Uninstall").performClick()
        assertTrue(action == "uninstall")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun storageManagerPortrait() = storageManager("portrait")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun storageManagerLandscape() = storageManager("landscape")

    private fun storageManager(layout: String) {
        val db =
            androidx.room.Room.inMemoryDatabaseBuilder(
                compose.activity,
                com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase::class.java,
            ).allowMainThreadQueries().build()
        try {
            val demo =
                sampleGames().filterNot { it.systemId == "ps3" }.mapIndexed { index, game ->
                    val id = java.util.UUID.randomUUID().toString()
                    val file = File(compose.activity.filesDir, "cartvault-installed/$id/" + game.fileName)
                    file.parentFile!!.mkdirs()
                    java.io.RandomAccessFile(file, "rw").use { it.setLength((3 - index) * 1024L * 1024) }
                    game.copy(
                        cartridgeId = id,
                        fileUri = android.net.Uri.fromFile(file).toString(),
                        lastIndexedAt = 1700000000000,
                    )
                }
            db.gameDao().insert(demo)
            val app = compose.activity
            val deleter =
                com.swordfish.lemuroid.app.shared.library.GameDeleter(
                    app,
                    db,
                    CartridgeSaveBinding(DirectoriesManager(app), installedGames = { demo }),
                    com.swordfish.lemuroid.lib.library.covers.CustomCoverManager(app),
                )
            compose.setContent {
                CartridgeLibraryTheme {
                    com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                        enabled = true,
                        games = demo,
                        storageDeleter = deleter,
                        onOpenGuest = {},
                        onOpenShelf = {},
                        titleDatabase = db,
                        initialPage = "managed",
                    )
                }
            }
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("Installed library ·", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            capture("storage-overview-$layout")
            compose.onNodeWithText("Installed library ·", substring = true).performScrollTo().performClick()
            compose.onNodeWithText("Ape Escape").performScrollTo()
            capture("storage-library-$layout")
            compose.onNodeWithText("Filters and sort", substring = true).performScrollTo().performClick()

            compose.onNodeWithText("Hide filters", substring = true).performScrollTo().assertIsDisplayed()
            capture("ux02-filters-$layout")
            compose.onNodeWithText("Hide filters", substring = true).performClick()
            compose.onNodeWithText("Ape Escape").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Ape Escape").performClick()
            compose.onNodeWithText("Files").performScrollTo()
            capture("storage-detail-$layout")
        } finally {
            db.close()
        }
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
