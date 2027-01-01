package com.swordfish.lemuroid.app.mobile.feature.console

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.help.HelpActionTarget
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCategory
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreCatalog
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreScreen
import com.swordfish.lemuroid.app.mobile.feature.main.MainRoute
import com.swordfish.lemuroid.app.mobile.feature.main.contextualHelpArticleFor
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaDataAction
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaDocument
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagement
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagementPreviewState
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.selectInstallSet
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.selectVitaPackage
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3EngineStatusSnapshot
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3ManagementPreviewState
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.library.db.entity.Game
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class FinishQa02VerificationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val screenshotDir = File("build/reports/finish-qa-02")

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val root: View = compose.activity.window.decorView.rootView
        val width = root.width.coerceAtLeast(1)
        val height = root.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        screenshotDir.mkdirs()
        File(screenshotDir, "$name.png").outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun appearanceFor(id: String) =
        CartdeckCuratedDesigns.byId(id)?.let {
            CartdeckCuratedDesigns.apply(CartdeckCuratedDesigns.defaultAppearance(), it.id)
        } ?: CartdeckCuratedDesigns.defaultAppearance()

    @Test
    fun vitaOverviewAndSeparateFirmwareFontSetupStayInDestination() {
        val thunder = appearanceFor("thunder")
        var redirectedToBios = false
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            VitaManagement(
                                authorise = { true },
                                onCatalogueChanged = {},
                                onOpenFirmware = { redirectedToBios = true },
                                previewState =
                                    VitaManagementPreviewState(
                                        initialSection = ConsoleManagementSection.OVERVIEW,
                                        firmwareObserved = false,
                                        fontsObserved = false,
                                        evidenceSummary = "No native installation receipt.",
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Vita setup is available directly.
        compose.onAllNodesWithText("Supported console").onFirst().assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Experimental").fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText("Setup incomplete").onFirst().assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("off by default", substring = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Storage Management").assertDoesNotExist()
        saveScreenshot("ux04k-vita-compact")
        compose.onNodeWithText("Setup, storage and overview").performScrollTo().performClick()
        for (label in listOf("Complete Setup", "Installed Games", "Firmware and Dependencies", "Storage Management")) {
            compose.onNodeWithText(label).assertExists()
        }
        saveScreenshot("vita-overview-portrait")

        // Tap Complete Setup -> switches in-place to Setup tab, never redirects to BIOS Management
        compose.onNodeWithText("Complete Setup (1/6)").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse("Complete Setup must not redirect to general BIOS Management", redirectedToBios)

        // Separate firmware (PSVUPDAT.PUP) and font (PSP2UPDAT.PUP) cards & actions
        compose.onAllNodesWithText("PSVUPDAT.PUP", substring = true).onFirst().assertExists()
        compose.onAllNodesWithText("PSP2UPDAT.PUP", substring = true).onFirst().assertExists()
        compose.onNodeWithText("Select firmware").assertExists()
        compose.onNodeWithText("Select fonts").assertExists()
        compose.onNodeWithText("Verify firmware & fonts").assertExists()
        compose.onNodeWithText("Import files").assertDoesNotExist()
        compose.onNodeWithText("Dependencies").performScrollTo()
        saveScreenshot("ux04m-dependencies-closed")
        compose.onNodeWithText("Dependencies").performClick()
        compose.onNodeWithText("GTA", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Import files").assertExists()
        compose.onNodeWithText("kubridge.skprx ·", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Official download").assertExists()
        saveScreenshot("ux04m-dependencies-expanded")
        saveScreenshot("vita-setup-firmware-fonts")
    }

    @Test
    fun vitaStorageLockFailurePresentsSafeRecoveryAndExpandableTechnicalDetails() {
        val rawReceipt =
            "[STORAGE_LOCK] Operation stopped at STORAGE_LOCK (IllegalStateException). " +
                "Existing cartridge records and source files retained."
        val outcome =
            ConsoleOperationParser.parseVitaOutcome(
                operationName = "Verify PS Vita firmware and fonts",
                operationId = "op-lock1",
                succeeded = false,
                rawReceipt = rawReceipt,
                evidenceSummary = "No native installation receipt.",
            )
        assertTrue(outcome.isStorageLock)
        assertEquals("STORAGE_LOCK", outcome.stage)
        assertEquals("Vita storage could not be accessed.", outcome.headline)
        assertTrue(outcome.technicalDetails.contains("IllegalStateException"))

        val cobalt = appearanceFor("velocity-cobalt")
        compose.setContent {
            CartridgeLibraryTheme(cobalt) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            VitaManagement(
                                authorise = { true },
                                onCatalogueChanged = {},
                                previewState =
                                    VitaManagementPreviewState(
                                        initialSection = ConsoleManagementSection.SETUP,
                                        firmwareObserved = null,
                                        fontsObserved = null,
                                        evidenceSummary = "No native installation receipt.",
                                        operationOutcome = outcome,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("Vita storage could not be accessed.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Existing cartridge records and source files have been retained.", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Retry").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Check engine status").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Report a Problem").performScrollTo().assertIsDisplayed()

        // Expand technical details -> STORAGE_LOCK & IllegalStateException preserved for PS-TECH
        compose.onNodeWithText("View technical details").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("IllegalStateException", substring = true).performScrollTo().assertIsDisplayed()
        saveScreenshot("vita-storage-lock-recovery")
    }

    @Test
    fun vitaFolderReviewAndRepairUseTheConfirmedTitleAndStorageLease() {
        val context = compose.activity
        val app = File(context.filesDir, "cartdeck/vita-owner/vita/ux0/app/DDIV00001")
        app.mkdirs()
        File(app, "eboot.bin").writeText("unchanged")
        val zip = File(context.cacheDir, "Media.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(java.util.zip.ZipEntry("Media/music/test.ogg"))
            it.write("sound".toByteArray())
            it.closeEntry()
        }
        val media = VitaDocument("Media.zip", android.net.Uri.fromFile(zip))
        val packageFile = VitaDocument("Double Dragon IV.vpk", android.net.Uri.EMPTY)
        val pair = selectVitaPackage(listOf(media, packageFile, VitaDocument("readme.txt", android.net.Uri.EMPTY)))
        val seven = VitaDocument("Audio.7z", android.net.Uri.EMPTY)
        assertEquals(packageFile to listOf(media, seven), selectInstallSet(listOf(media, packageFile, seven)))
        assertTrue(runCatching { selectInstallSet(listOf(packageFile, packageFile, media)) }.isFailure)
        assertEquals(packageFile, pair.first)
        assertEquals(listOf(media), pair.second)
        assertTrue(runCatching { selectVitaPackage(listOf(packageFile, packageFile, media)) }.isFailure)
        val refreshed = java.util.concurrent.atomic.AtomicBoolean(false)
        compose.setContent {
            CartridgeLibraryTheme(appearanceFor("original")) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        VitaDataAction("DDIV00001", { true }, suggestions = pair.second) { refreshed.set(true) }
                    }
                }
            }
        }
        compose.onNodeWithText("Install Additional Game Data").assertIsDisplayed()
        compose.onNodeWithText("Review Media.zip").performClick()
        compose.waitUntil(10000) {
            compose.onAllNodesWithText("ux0:app/DDIV00001/Media").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(File(app, "Media").exists())
        compose.onNodeWithText("Install").performClick()
        compose.waitUntil(10000) { refreshed.get() }
        assertEquals("sound", File(app, "Media/music/test.ogg").readText())
        assertEquals("unchanged", File(app, "eboot.bin").readText())
        compose.onNodeWithText("Verified 1 file in ux0:app/DDIV00001/Media", substring = true).assertIsDisplayed()
    }

    @Test
    fun vitaInstallProgressAndFailedRefreshRetainExistingCatalogue() {
        val sampleTitles =
            listOf(
                VitaInstalledCatalogue.Title("PCSE00120", "Persona 4 Golden"),
                VitaInstalledCatalogue.Title("PCSA00011", "Gravity Rush"),
            )
        val sampleGames =
            listOf(
                Game(
                    id = 101,
                    fileName = "PCSE00120",
                    fileUri = requireNotNull(VitaLaunchContract.installedTitleUri("PCSE00120")),
                    title = "Persona 4 Golden",
                    systemId = VitaLaunchContract.SYSTEM_ID,
                    developer = "Atlus",
                    coverFrontUrl = null,
                    lastIndexedAt = 0L,
                ),
            )
        val original = appearanceFor("original")
        compose.setContent {
            CartridgeLibraryTheme(original) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            VitaManagement(
                                authorise = { true },
                                onCatalogueChanged = {},
                                games = sampleGames,
                                previewState =
                                    VitaManagementPreviewState(
                                        initialSection = ConsoleManagementSection.GAMES,
                                        firmwareObserved = true,
                                        fontsObserved = true,
                                        evidenceSummary = "Last attempt: ACCEPTED · PSP2UPDAT.PUP",
                                        activeOperationName = "Install PS Vita game package",
                                        activeStageLabel = "Staging 64%",
                                        activeProgressDetail = "Copying VPK into isolated Vita storage…",
                                        activeProgress = 0.64f,
                                        nativeTitles = sampleTitles,
                                        refreshFailed = true,
                                        lastRefreshLabel = "14:22",
                                        freeStorageMiB = 12480L,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Progress card visible with determinate progress and real stage
        compose.onNodeWithText("Install PS Vita game package").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Staging 64%").performScrollTo().assertIsDisplayed()
        saveScreenshot("vita-install-progress")

        // Failed refresh retains existing titles and never reports 0 games
        compose.onNodeWithText("Previous refresh failed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retained from last successful refresh (14:22): 2 installed game(s).", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Persona 4 Golden").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Gravity Rush").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retry refresh").performScrollTo().assertIsDisplayed()
        saveScreenshot("vita-refresh-failed-retained")
    }

    @Test
    fun ps3ManagementUsesRealEngineNamesAndIndependentPreparation() {
        val snapshots =
            listOf(
                Ps3EngineStatusSnapshot(
                    engineId = "armsx3",
                    displayName = "ARMSX3",
                    unavailableReason = null,
                    firmwareStatus = "Installed",
                    readinessState = ConsoleReadinessState.VERIFIED,
                    evidenceSummary = "Last attempt: ACCEPTED · PUP SHA-256 91a2c3d4e5f6",
                    usageBytes = 340L * 1048576L,
                ),
                Ps3EngineStatusSnapshot(
                    engineId = "rpcs3-libretro",
                    displayName = "RPCS3 Libretro",
                    unavailableReason = null,
                    firmwareStatus = "Missing firmware",
                    readinessState = ConsoleReadinessState.REQUIRED,
                    evidenceSummary = "No installer receipt; legacy firmware uses a file-presence check.",
                    usageBytes = 12L * 1048576L,
                ),
            )
        val thunder = appearanceFor("thunder")
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            Ps3Management(
                                previewState =
                                    Ps3ManagementPreviewState(
                                        initialSection = ConsoleManagementSection.OVERVIEW,
                                        experimentalEnabled = true,
                                        engineSnapshots = snapshots,
                                        detectedShelfGames = 2,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Real engine names only; zero Option 1 / Option 2 labels
        compose.onAllNodesWithText("ARMSX3", substring = true).onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("RPCS3 Libretro", substring = true).onFirst().assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Option 1", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Option 2", substring = true).fetchSemanticsNodes().isEmpty())
        saveScreenshot("ps3-management-overview")

        // Switch to Setup tab -> independent firmware preparation for each engine
        compose.onNodeWithText("Setup").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("PS3UPDAT.PUP", substring = true).onFirst().assertExists()
        compose.onNodeWithText("Verify / Replace ARMSX3 firmware").assertExists()
        compose.onNodeWithText("Prepare RPCS3 Libretro firmware").assertExists()
        saveScreenshot("ps3-management-setup")
    }

    @Test
    fun ps3StartupRecoveryKeepsTheRunningAttemptAvailable() {
        var continued = false
        compose.setContent {
            CartridgeLibraryTheme(appearanceFor("ember-carbon")) {
                CartdeckSafeSaveTheme {
                    Ps3SetupAndRecoveryScreen(
                        title = "CDHB00001",
                        engineId = "armsx3",
                        isSetupMode = false,
                        cause = Ps3RecoveryCause.STARTUP_WAIT,
                        message = "Starting the main PPU thread · 120s",
                        diagnosticReport = "startup_step=PPU_WAKE",
                        canRetry = true,
                        canTryAlternateEngine = true,
                        canImportFirmware = false,
                        onRetry = {},
                        onTryAlternateEngine = {},
                        onOpenSetup = {},
                        onImportFirmware = {},
                        onCopyReport = {},
                        onReportProblem = {},
                        onReturnToShelf = {},
                        onKeepWaiting = { continued = true },
                    )
                }
            }
        }
        compose.onNodeWithText("Retry ARMSX3").assertExists()
        compose.onNodeWithText("Try RPCS3 Libretro (separate firmware & saves)").assertExists()
        compose.onNodeWithText("Report a Problem").assertExists()
        compose.onNodeWithText("Return to Shelf").assertExists()
        assertTrue(compose.onAllNodesWithText("Resume").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Keep waiting").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(continued) }
    }

    @Test
    fun ps3FailedLaunchRecoveryExcludesGameplayControls() {
        val cause =
            Ps3RecoveryClassifier.classify(
                isSetupMode = false,
                setupSucceeded = false,
                firmwareReady = true,
                message = "PS3 guest stopped. Check the game files, licence and firmware, or try the other engine.",
                report = "engine=armsx3\nhost_phase=BOOT_GAME\nboot_result=DECRYPTION_ERROR\nfirst_frame=NOT_OBSERVED",
            )
        assertEquals(Ps3RecoveryCause.UNSUPPORTED_TITLE, cause)

        val guestInitCause =
            Ps3RecoveryClassifier.classify(
                isSetupMode = false,
                setupSucceeded = false,
                firmwareReady = true,
                message = "PS3 guest stopped.",
                report = "engine=armsx3\nboot_result=GENERIC_ERROR\nsurface_attached=true",
            )
        assertEquals(Ps3RecoveryCause.GUEST_INITIALIZATION_FAILURE, guestInitCause)

        val missingFwCause =
            Ps3RecoveryClassifier.classify(
                isSetupMode = false,
                setupSucceeded = false,
                firmwareReady = false,
                message = "armsx3 · Missing firmware. Open PS3 setup to install firmware.",
                report = "firmware=false",
            )
        assertEquals(Ps3RecoveryCause.MISSING_FIRMWARE, missingFwCause)

        val ember = appearanceFor("ember-carbon")
        compose.setContent {
            CartridgeLibraryTheme(ember) {
                CartdeckSafeSaveTheme {
                    Ps3SetupAndRecoveryScreen(
                        title = "Demo PS3 Title",
                        engineId = "armsx3",
                        isSetupMode = false,
                        cause = guestInitCause,
                        message = "PS3 guest stopped before displaying a video frame.",
                        diagnosticReport =
                            "engine=armsx3\nhost_phase=BOOT_GAME\n" +
                                "boot_result=GENERIC_ERROR\nfirst_frame=NOT_OBSERVED",
                        canRetry = true,
                        canTryAlternateEngine = true,
                        canImportFirmware = false,
                        onRetry = {},
                        onTryAlternateEngine = {},
                        onOpenSetup = {},
                        onImportFirmware = {},
                        onCopyReport = {},
                        onReportProblem = {},
                        onReturnToShelf = {},
                    )
                }
            }
        }

        // Actionable recovery controls present
        compose.onNodeWithText("PlayStation 3 Recovery").assertIsDisplayed()
        compose.onNodeWithText("Retry ARMSX3").assertIsDisplayed()
        compose.onNodeWithText("Try RPCS3 Libretro (separate firmware & saves)").assertIsDisplayed()
        compose.onNodeWithText("Complete PS3 Setup & Console Management").assertIsDisplayed()
        compose.onNodeWithText("Return to Shelf").assertIsDisplayed()
        compose.onNodeWithText("Report a Problem").assertIsDisplayed()

        // Inappropriate gameplay controls MUST NOT appear when no operational session exists
        assertTrue(compose.onAllNodesWithText("Resume").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Save & Load", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Save State", substring = true).fetchSemanticsNodes().isEmpty())

        // Expand technical details
        compose.onNodeWithText("View technical details").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("boot_result=GENERIC_ERROR", substring = true).assertIsDisplayed()
        saveScreenshot("ps3-recovery-failed-launch")
    }

    @Test
    fun offlineHelpCentreSearchContextualDeepLinkAndFunctionalActionsWork() {
        // Verify all 8 categories & verified article catalogue are bundled offline
        assertEquals(8, HelpCategory.entries.size)
        assertTrue("Expected comprehensive offline catalogue", HelpCentreCatalog.articles.size >= 85)
        HelpCategory.entries.forEach { cat ->
            assertTrue(
                "Category ${cat.title} must contain articles",
                HelpCentreCatalog.articles.any { it.category == cat },
            )
        }
        assertTrue(HelpCentreCatalog.search("STORAGE_LOCK").any { it.id == "vita_storage_lock" })
        assertTrue(HelpCentreCatalog.search("PSP2UPDAT").any { it.id == "firmware_and_fonts" })
        assertTrue(HelpCentreCatalog.search("SmartVisual").any { it.id == "smartvisual_guide" })

        // Verify contextual Help mappings across all primary destinations
        listOf(
            MainRoute.CARTVAULT,
            MainRoute.CONSOLE_VITA,
            MainRoute.CONSOLE_PS3,
            MainRoute.SETTINGS_BIOS,
            MainRoute.DEVICE_FIT,
            MainRoute.DEVICE_SETUP,
            MainRoute.SYSTEM_MANAGEMENT,
            MainRoute.CARTVAULT_CONSOLES,
            MainRoute.FILE_MANAGER,
            MainRoute.SAFESAVE,
            MainRoute.CARTLINK,
            MainRoute.PROFILES,
            MainRoute.SETTINGS_INPUT_DEVICES,
            MainRoute.SETTINGS,
        ).forEach { route ->
            val articleId = contextualHelpArticleFor(route)
            assertNotNull("Expected contextual Help article for $route", articleId)
            assertNotNull(
                "Contextual article $articleId must exist in catalogue",
                HelpCentreCatalog.findById(articleId),
            )
        }

        var triggeredAction: HelpActionTarget? = null
        val orbital = appearanceFor("orbital-vanguard")
        compose.setContent {
            CartridgeLibraryTheme(orbital) {
                HelpCentreScreen(
                    onAction = { triggeredAction = it },
                )
            }
        }

        compose.onNodeWithText("Help Centre").assertIsDisplayed()
        compose.onNodeWithText("Offline ready").assertIsDisplayed()
        compose.onNodeWithText("Common setup tasks").assertIsDisplayed()
        saveScreenshot("help-centre-browser")

        // Search STORAGE_LOCK and open article
        compose.onNodeWithText("Search Help Centre").performTextInput("STORAGE_LOCK")
        compose.waitForIdle()
        compose.onNodeWithText("Storage unavailable during Vita setup").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Quick actions").assertExists()
        compose.onNodeWithText("Related articles").assertExists()
        saveScreenshot("help-centre-article-storage-lock")

        // Tap functional action inside article -> routes directly to PlayStation Vita setup
        compose.onNodeWithText("Open PlayStation Vita setup").performScrollTo().performClick()
        assertEquals(HelpActionTarget.OPEN_VITA_MANAGEMENT, triggeredAction)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscapeAndHighContrastLargeFontRenderCleanly() {
        val highContrastThunder =
            appearanceFor("thunder").copy(highContrast = true)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.35f)) {
                CartridgeLibraryTheme(highContrastThunder) {
                    CartdeckSafeSaveTheme {
                        Surface(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                            ) {
                                VitaManagement(
                                    authorise = { true },
                                    onCatalogueChanged = {},
                                    previewState =
                                        VitaManagementPreviewState(
                                            initialSection = ConsoleManagementSection.OVERVIEW,
                                            firmwareObserved = true,
                                            fontsObserved = false,
                                            evidenceSummary = "Last attempt: ACCEPTED · PSVUPDAT.PUP",
                                            nativeTitles = emptyList(),
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("PlayStation Vita").assertIsDisplayed()
        compose.onAllNodesWithText("Verified").onFirst().assertExists()
        compose.onAllNodesWithText("Setup required").onFirst().assertExists()
        saveScreenshot("vita-landscape-high-contrast-large-font")
    }

    @Test
    fun vitaDataDestinationAndRenamedDistribution() {
        val app = VitaDocument("Port.vpk", android.net.Uri.EMPTY)
        val data = VitaDocument("Assets.zip.vpk", android.net.Uri.parse("content://files/2"))
        assertEquals("Assets.zip", selectInstallSet(listOf(app, data)).second.single().name)
        compose.setContent {
            CartridgeLibraryTheme(appearanceFor("thunder")) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                            VitaManagement(
                                authorise = { true },
                                onCatalogueChanged = {},
                                previewState =
                                    VitaManagementPreviewState(
                                        firmwareObserved = true,
                                        fontsObserved = true,
                                        nativeTitles =
                                            listOf(
                                                VitaInstalledCatalogue.Title("TEST00012", "Example Port"),
                                            ),
                                    ),
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Install Game or Port").assertIsDisplayed()
        saveScreenshot("vita-port-home")
        compose.onNodeWithText("Additional Data").performScrollTo().performClick()
        compose.onNodeWithText("Example Port · TEST00012").performScrollTo().performClick()
        compose.onNodeWithText("Installation recipe").performScrollTo().performClick()
        compose.onNodeWithText("Load recipe").performScrollTo().assertIsDisplayed()
        saveScreenshot("vita-add-resources")
    }

    @Test
    fun vitaReadinessObservationsAreBoundToTheInstalledBuild() {
        val context = compose.activity
        val owner = com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
        val file = File(context.filesDir, "cartdeck/vita-firmware-observation")
        val build = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        owner.recordFirmwareObservation(context, true, true)
        assertEquals("$build:true:true", file.readText())
        file.writeText("${build - 1}:true:true")
        assertFalse(owner.components(context).ready)
        owner.recordFirmwareObservation(context, true, true)
        assertEquals("$build:true:true", file.readText())
    }
}
