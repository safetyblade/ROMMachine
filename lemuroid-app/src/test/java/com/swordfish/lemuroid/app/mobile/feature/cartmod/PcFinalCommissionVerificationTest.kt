package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.GameplayPerformanceProbe
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.library.pc.PcWineCartridges
import com.swordfish.lemuroid.lib.library.pc.PcWineFolderBundle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

/**
 * Stage 3D.02 (PC-FINAL Folder-First Setup & Shandalar flow) and Section 10
 * (Cadence-aware GameplayPerformanceProbe) functional and visual verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PcFinalCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun minimalPe32(): ByteArray =
        ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x5a4d.toShort())
            putInt(60, 64)
            putInt(64, 0x00004550)
            putShort(68, 0x14c.toShort())
        }.array()

    @Test
    fun executableAutoSelectionHandlesSingleUtilityTitleMatchAndAmbiguousFolders() {
        val single = choosePreferredPcExecutable("Shandalar", listOf("MAGIC.EXE"))
        assertEquals("MAGIC.EXE", single.selectedExe)
        assertTrue(single.autoSelected)

        val withUtility = choosePreferredPcExecutable("Shandalar", listOf("MAGIC.EXE", "unins000.exe", "setup.exe"))
        assertEquals("MAGIC.EXE", withUtility.selectedExe)
        assertTrue(withUtility.autoSelected)

        val titleMatch = choosePreferredPcExecutable("Shandalar", listOf("DECK.EXE", "SHANDALAR.EXE"))
        assertEquals("SHANDALAR.EXE", titleMatch.selectedExe)
        assertTrue(titleMatch.autoSelected)

        val ambiguous = choosePreferredPcExecutable("Classic RPG", listOf("ALPHA.EXE", "BETA.EXE"))
        assertNull(ambiguous.selectedExe)
        assertFalse(ambiguous.autoSelected)
    }

    @Test
    fun shandalarFolderImportCreatesDurableCartridgeAndPreservesSavesAcrossColdReopen() {
        val root = Files.createTempDirectory("cartdeck-shandalar-test").toFile()
        try {
            val exeBytes = minimalPe32()
            val dllBytes = "SHANDALAR-DLL-DATA".toByteArray()
            val cardData = "BLACK-LOTUS-CARD-DB".toByteArray()
            val sources =
                listOf(
                    PcWineFolderBundle.Source("SHANDALAR.EXE") { exeBytes.inputStream() },
                    PcWineFolderBundle.Source("DECK.EXE") { exeBytes.inputStream() },
                    PcWineFolderBundle.Source("SHANDALAR.DLL") { dllBytes.inputStream() },
                    PcWineFolderBundle.Source("DATA/CARDS.DAT") { cardData.inputStream() },
                )

            val entry = PcWineFolderBundle.importFolder(root, "Shandalar", sources, "SHANDALAR.EXE")
            assertEquals("Shandalar", entry.title)
            assertTrue(PcWineCartridges.isWine(entry))

            // Durable reload from fresh PcCartridgeStore instance
            val reopenedStore = PcCartridgeStore(root)
            val persisted = reopenedStore.entries().single { it.id == entry.id }
            assertEquals("Shandalar", persisted.title)

            // First launch prepares workspace with full folder hierarchy
            val workspace = reopenedStore.workspace(persisted)
            val preparedExe = PcWineCartridges.prepareExecutable(persisted, workspace)
            assertArrayEquals(exeBytes, preparedExe.readBytes())
            val contentDir = File(workspace.runtime, "content")
            assertArrayEquals(cardData, File(contentDir, "DATA/CARDS.DAT").readBytes())

            // Simulate campaign save written during gameplay
            val campaignSave =
                File(contentDir, "SAVES/CAMPAIGN.SAV").apply {
                    parentFile?.mkdirs()
                    writeText("SHANDALAR-CAMPAIGN-DAY-12")
                }

            // Cold reopen must preserve campaign save byte-for-byte
            val coldReopenExe = PcWineCartridges.prepareExecutable(persisted, reopenedStore.workspace(persisted))
            assertEquals(preparedExe, coldReopenExe)
            assertEquals("SHANDALAR-CAMPAIGN-DAY-12", campaignSave.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun gameplayPerformanceProbeHonours30FpsAnd50HzPalCadencesWithoutFalseSkips() {
        // 30fps native game (33ms per frame) — must report 0 skipped frames on normal 33ms cadence!
        val probe30 = GameplayPerformanceProbe()
        probe30.markSessionCreated(1_000L)
        var t = 1_200L
        for (i in 0 until 10) {
            probe30.recordCoreFrame(t)
            t += 33L
        }
        val steady30 = probe30.snapshot()
        assertEquals(33L, steady30.effectiveFrameBudgetMs)
        assertEquals(0L, steady30.framesSkipped)

        // Genuine 105ms stall on 30fps stream -> 2 missed 33ms frames
        val last30Frame = t - 33L
        probe30.recordCoreFrame(last30Frame + 105L)
        val spiked30 = probe30.snapshot()
        assertEquals(2L, spiked30.framesSkipped)
        assertTrue(spiked30.summary().contains("cadence=33ms"))

        // 50Hz PAL game (20ms per frame) — must report 0 skipped frames on steady 20ms cadence!
        val probe50 = GameplayPerformanceProbe()
        probe50.markSessionCreated(2_000L)
        var p = 2_180L
        for (i in 0 until 10) {
            probe50.recordCoreFrame(p)
            p += 20L
        }
        val steady50 = probe50.snapshot()
        assertEquals(20L, steady50.effectiveFrameBudgetMs)
        assertEquals(0L, steady50.framesSkipped)
        assertTrue(steady50.summary().contains("cadence=20ms"))
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun cartvaultPcFolderFirstFlowRendersClearlyAndSupportsShandalarConfirmation() {
        // 1. Render CARTVAULT -> Add PC Game (Folder-First) entry view
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    CartvaultScreen(
                        enabled = true,
                        games = emptyList(),
                        onOpenGuest = {},
                        onOpenShelf = {},
                        initialPage = "pc",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Add PC Game").assertIsDisplayed()
        compose.onNodeWithText("Import an existing PC game folder").assertIsDisplayed()
        compose.onNodeWithText("Select Game Folder").assertIsDisplayed()
        compose.onNodeWithText("Disc Image or Installer (ISO)").assertIsDisplayed()
        capture("pc-add-game-folder-first")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun shandalarScannedFolderShowsExecutableAutoSelectionManualOverrideAndCartridgeConfirm() {
        val exeBytes = minimalPe32()
        val selection =
            PcWineFolderTree.Selection(
                title = "Shandalar",
                files =
                    listOf(
                        PcWineFolderBundle.Source("SHANDALAR.EXE") { exeBytes.inputStream() },
                        PcWineFolderBundle.Source("DECK.EXE") { exeBytes.inputStream() },
                        PcWineFolderBundle.Source("DATA/CARDS.DAT") { "cards".toByteArray().inputStream() },
                    ),
                exePaths = listOf("DECK.EXE", "SHANDALAR.EXE"),
            )
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    PcWineImportSettings(
                        enabled = true,
                        onImported = {},
                        initialSelection = selection,
                        onOpenShelf = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Folder selected: Shandalar").assertIsDisplayed()
        compose.onNodeWithText("Selected: SHANDALAR.EXE").assertIsDisplayed()
        compose.onNodeWithText("Select: DECK.EXE").assertIsDisplayed()
        compose.onNodeWithText("Confirm & Create Cartridge").assertIsDisplayed()
        capture("pc-add-game-shandalar-confirm")

        // Verify manual executable override works seamlessly
        compose.onNodeWithText("Select: DECK.EXE").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Selected: DECK.EXE").assertIsDisplayed()
        compose.onNodeWithText("Select: SHANDALAR.EXE").performClick()
        compose.onNodeWithText("Confirm & Create Cartridge").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Cartridge ready: Shandalar").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cartridge ready: Shandalar").assertIsDisplayed()
        val persisted = PcCartridgeStore(compose.activity.filesDir).entries().single()
        assertTrue(PcWineCartridges.isWine(persisted))
        assertEquals("Shandalar", persisted.title)
        capture("pc-add-game-cartridge-ready")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun cartvaultHomeHasNoDuplicateBannerAndPcFolderPickerStaysEnabledDuringBackgroundScan() {
        val samplePcGame =
            com.swordfish.lemuroid.lib.library.db.entity.Game(
                id = 77,
                fileName = "8b9c2d10-4e3f-4a12-9c88-1234567890ab.dosz",
                fileUri = "file:///pc/shandalar",
                title = "Shandalar",
                systemId = com.swordfish.lemuroid.lib.library.SystemID.DOS.dbname,
                developer = "MicroProse",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "pc-shandalar-01",
            )
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    // Simulate MainActivity with active background library scan (operationInProgress = true -> enabled = false!)
                    CartvaultScreen(
                        enabled = false,
                        librarySyncInProgress = true,
                        games = listOf(samplePcGame),
                        onOpenGuest = {},
                        onOpenShelf = {},
                        initialPage = "home",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        compose.waitForIdle()
        // CARTVAULT home must NOT show duplicated "Add PC Game (Folder-First)" banner!
        assertTrue(
            "Duplicated Folder-First banner must not appear on CARTVAULT home",
            compose.onAllNodesWithText("Folder-First", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        compose.onNodeWithText("PC Games").assertIsDisplayed()
        capture("cartvault-home-clean")

        // Tap PC Games tile -> verify Select Game Folder is ENABLED even while background scan is running!
        compose.onNodeWithText("PC Games").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Select Game Folder").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Library scan is running in the background.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Installed PC Games (1)").assertIsDisplayed()
        compose.onNodeWithText("Shandalar").assertIsDisplayed()
        assertTrue(
            "Raw UUID .dosz filenames must not be exposed in player-facing PC Games UI",
            compose.onAllNodesWithText("8b9c2d10", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        capture("pc-games-hub")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun vitaPortrait() = vitaLibrary("portrait")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun vitaLandscape() = vitaLibrary("landscape")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun pcLandscape() {
        compose.setContent {
            CartridgeLibraryTheme {
                CartvaultScreen(
                    enabled = true,
                    games = emptyList(),
                    onOpenGuest = {},
                    onOpenShelf = {},
                    initialPage = "pc",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.onNodeWithText("Add PC Game").assertIsDisplayed()
        capture("pc-landscape")
    }

    private fun vitaLibrary(orientation: String) {
        val title = VitaInstalledCatalogue.Title("TEST00001", "Demo cartridge")
        VitaInstalledCatalogue.publish(compose.activity, listOf(title))
        val game =
            Game(
                fileName = title.id,
                fileUri = requireNotNull(VitaLaunchContract.installedTitleUri(title.id)),
                title = title.name,
                systemId = "vita",
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 1,
            )
        var setup = false
        var opened = false
        compose.setContent {
            CartridgeLibraryTheme {
                CartvaultScreen(
                    enabled = true,
                    games = listOf(game),
                    onOpenGuest = {},
                    onOpenShelf = {},
                    initialPage = "vita",
                    modifier = Modifier.fillMaxSize(),
                    onOpenVitaFirmware = { setup = true },
                    onOpenCartridge = { opened = it.cartridgeId == game.cartridgeId },
                )
            }
        }
        compose.onNodeWithText("PlayStation Vita").assertIsDisplayed()
        compose.onNodeWithText("Installed games · 1").assertExists()
        compose.onNodeWithText("Demo cartridge").assertExists()
        capture("vita-$orientation")
        compose.onNodeWithText("Complete Setup").performScrollTo().performClick()
        compose.onNodeWithText("Open Cartridge").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(setup && opened) }
        capture("vita-library-$orientation")
    }

    private fun capture(name: String) {
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                val image = File("build/reports/product-screens", "$name.png")
                check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
                image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
