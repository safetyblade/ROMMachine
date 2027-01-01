package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.profile.JuniorAllowlistStore
import com.swordfish.lemuroid.app.shared.profile.JuniorSessionGate
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfilesJuniorCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun clearProfileFiles() {
        val dir = File(compose.activity.applicationContext.filesDir, "cartdeck")
        File(dir, "profile-registry.txt").delete()
        File(dir, "profile-registry.txt.bak").delete()
        File(dir, "junior-allowlist.txt").delete()
        File(dir, "player-saves-v1").deleteRecursively()
    }

    @Before
    fun setUp() {
        clearProfileFiles()
    }

    @After
    fun tearDown() {
        clearProfileFiles()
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
                cartridgeId = "11111111-1111-4111-8111-111111111142",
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
                cartridgeId = "22222222-2222-4222-8222-222222222201",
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
                cartridgeId = "33333333-3333-4333-8333-333333333302",
            ),
        )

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

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun endToEndPlayerSwitcherCreateJuniorApproveCartridgeEnterAndAuthenticatedExitPlayroom() {
        val context = compose.activity.applicationContext
        val games = sampleGames()
        var playedGame: Game? = null
        val profileHost = Wave3ProfileHost(context)
        val sessionGate = JuniorSessionGate()
        var nextExitCredentialShouldSucceed = false
        var freshExitPrompts = 0

        compose.setContent {
            CartridgeLibraryTheme {
                val navController = rememberNavController()
                val scope = rememberCoroutineScope()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route?.let { MainRoute.findByRoute(it) } ?: MainRoute.HOME
                val isJunior = profileHost.activeProfile?.kind == ProfileKind.JUNIOR
                var pendingNavigateToProfiles by remember { mutableStateOf(false) }

                LaunchedEffect(pendingNavigateToProfiles) {
                    if (pendingNavigateToProfiles) {
                        pendingNavigateToProfiles = false
                        navController.navigate(MainRoute.PROFILES.route) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }

                val requestAuthenticatedExit: () -> Unit = {
                    scope.launch {
                        val (outcome, grant) =
                            sessionGate.requestFreshExitFromJunior {
                                freshExitPrompts++
                                nextExitCredentialShouldSucceed
                            }
                        if (outcome == JuniorSessionGate.ExitOutcome.GRANTED &&
                            sessionGate.consumeExitGrant(grant)
                        ) {
                            profileHost.recoverOwnerManager(managerVerified = true)
                            pendingNavigateToProfiles = true
                        }
                    }
                }

                LaunchedEffect(isJunior, currentRoute) {
                    if (isJunior && currentRoute != MainRoute.JUNIOR_PLAYROOM) {
                        sessionGate.lockForJuniorSession()
                        navController.navigate(MainRoute.JUNIOR_PLAYROOM.route) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }

                Scaffold(
                    topBar = {
                        MainTopBar(
                            currentRoute = currentRoute,
                            navController = navController,
                            onUpdateQueryString = {},
                            mainUIState = MainViewModel.UiState(),
                            activeProfile = profileHost.activeProfile,
                            onOpenProfiles = {
                                if (isJunior) {
                                    requestAuthenticatedExit()
                                } else {
                                    navController.navigate(MainRoute.PROFILES.route)
                                }
                            },
                        )
                    },
                    bottomBar = {
                        MainNavigationBar(
                            currentRoute = currentRoute,
                            navController = navController,
                            juniorMode = isJunior,
                            onSwitchPlayer = {
                                if (isJunior) {
                                    requestAuthenticatedExit()
                                } else {
                                    navController.navigate(MainRoute.PROFILES.route)
                                }
                            },
                        )
                    },
                ) { padding ->
                    NavHost(
                        navController = navController,
                        startDestination = MainRoute.HOME.route,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        composable(MainRoute.HOME.route) {
                            Column(Modifier.padding(padding)) {
                                Text("CARTDECK Shelf Home")
                            }
                        }
                        composable(MainRoute.PROFILES.route) {
                            ProfileManagerDestination(
                                profileHost = profileHost,
                                games = games,
                                managerVerified = sessionGate.isManagerSetupValid(),
                                onVerifyManager = {
                                    scope.launch {
                                        sessionGate.authenticateForSetup(
                                            inJuniorSession = isJunior,
                                            verifier = { true },
                                        )
                                    }
                                },
                                onOpenPlayroom = {
                                    sessionGate.lockForJuniorSession()
                                    navController.navigate(MainRoute.JUNIOR_PLAYROOM.route) {
                                        popUpTo(0) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                                onReturnToShelf = { navController.navigate(MainRoute.HOME.route) },
                                onEnterJuniorSession = { sessionGate.lockForJuniorSession() },
                                modifier = Modifier.padding(padding),
                            )
                        }
                        composable(MainRoute.JUNIOR_PLAYROOM.route) {
                            JuniorPlayroomDestination(
                                profileHost = profileHost,
                                games = games,
                                managerVerified = false,
                                onPlay = { playedGame = it },
                                onOpenManagerSettings = requestAuthenticatedExit,
                                authNotice = sessionGate.lastAuthFailureMessage,
                                modifier = Modifier.padding(padding),
                            )
                        }
                    }
                }
            }
        }

        // 1. Discoverable current-player pill in MainTopBar opens dedicated Who's playing view (B1)
        compose.onNodeWithText("Owner").assertIsDisplayed().performClick()
        compose.onNodeWithText("Who's playing").assertIsDisplayed()
        compose.onNodeWithText("How player roles work").performScrollTo().assertIsDisplayed()
        captureScreen("profiles-player-selection.png")

        // 2. Switch to Manage profiles -> Verify Manager -> Create JUNIOR profile while preserving Owner
        compose.onNodeWithText("Manage profiles").performScrollTo().performClick()
        compose.onNodeWithText("Verify manager credential").performScrollTo()
        captureScreen("d01-manager-gate.png")
        compose.onNodeWithText("Verify manager credential").performClick()
        compose.onNodeWithText("Add player").performScrollTo().performClick()
        captureScreen("d01-add-player.png")
        compose.onNodeWithText("New player name").performScrollTo().performTextInput("Alex")
        compose.onNodeWithText("Choose identity").performScrollTo().performClick()
        captureScreen("d01-choose-identity.png")
        compose.onNodeWithText("Quick Pick").performScrollTo().performClick()
        compose.onNodeWithText("Rocket CARTY").performScrollTo().performClick()
        captureScreen("d01-quick-pick.png")
        compose.onNodeWithText("Use this identity").assertIsDisplayed().performClick()
        captureScreen("d01-junior-setup.png")
        compose.onNodeWithText("Create with no games").performScrollTo().performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            profileHost.state.profiles.any { it.displayName == "Alex" && it.kind == ProfileKind.JUNIOR }
        }
        val createdIdentity =
            profileHost.state.profiles.first { it.displayName == "Alex" }.identityRecipe
        assertEquals(
            com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity(
                com.swordfish.lemuroid.app.shared.profile.JuniorCartPreset.ROCKET.identity,
            ).encode(),
            createdIdentity,
        )
        assertEquals(
            createdIdentity,
            Wave3ProfileHost(context).state.profiles.first { it.displayName == "Alex" }.identityRecipe,
        )

        assertTrue("Owner (Manager) must be seeded automatically", profileHost.hasManagerProfile)
        assertEquals(ProfileKind.MANAGER, profileHost.activeProfile?.kind)
        assertTrue("SafeSave must remain permitted for Owner", LegacySafeSaveAccess.permitted(context))

        // 3. Verify the persisted default-deny state and explicitly open administration again.
        // The Owner is seeded during creation, which can refresh the profile navigation surface.
        compose.runOnIdle {
            val junior = profileHost.state.profiles.single { it.displayName == "Alex" && it.kind == ProfileKind.JUNIOR }
            assertTrue(JuniorAllowlistStore.open(context).approvedFor(junior.profileId).isEmpty())
            assertTrue(sessionGate.isManagerSetupValid())
        }
        compose.onNodeWithText("Manage profiles").performScrollTo().performClick()
        compose.onNodeWithText("Edit profile · Alex").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Junior Playroom allowlist · Alex")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        // Search & approve Final Fire in the artwork cartridge selector (default-deny: 0 initially).
        compose.onNodeWithText("0 of 3 cartridges approved.", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Search cartridges").performScrollTo().performTextInput("Final")
        compose.waitForIdle()
        compose.onNodeWithText("Final Fire").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Approve").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("1 of 3 cartridges approved.", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        captureScreen("profiles-junior-picker.png")

        // 4. Enter dedicated themed JUNIOR Playroom (B2) -> setup auth MUST be immediately wiped (A1)!
        compose.onNodeWithText("Enter JUNIOR Playroom (Alex)").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Alex's Playroom").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(
            "Entering JUNIOR MUST immediately revoke earlier setup Manager authorization!",
            sessionGate.isManagerSetupValid(),
        )
        assertEquals(ProfileKind.JUNIOR, profileHost.activeProfile?.kind)
        assertFalse("SafeSave must fail closed while JUNIOR is active", LegacySafeSaveAccess.permitted(context))
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Final Fire").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Final Fire")[0].assertIsDisplayed()
        assertTrue(
            "Unapproved title Ape Escape must remain hidden in Playroom",
            compose.onAllNodesWithText("Ape Escape").fetchSemanticsNodes().isEmpty(),
        )
        captureScreen("junior-playroom-approved.png")
        compose.onNodeWithContentDescription("My CARTY identity").performClick()
        compose.onNodeWithText("My Playroom identity").assertIsDisplayed()
        compose.onNodeWithContentDescription("My CARTY companion").assertIsDisplayed()
        captureScreen("d01-junior-identity-entry.png")
        val original = profileHost.activeProfile
        compose.onNodeWithText("Dino CARTY").performClick()
        compose.onNodeWithText("Save CARTY").assertIsDisplayed().performClick()
        compose.waitUntil(5000) { profileHost.activeProfile?.identityRecipe != original?.identityRecipe }
        assertEquals(
            original,
            profileHost.activeProfile?.copy(identityRecipe = requireNotNull(original).identityRecipe),
        )
        assertEquals(profileHost.activeProfile, Wave3ProfileHost(compose.activity.applicationContext).activeProfile)
        compose.onNodeWithText("Back to Playroom").assertIsDisplayed().performClick()
        assertEquals(ProfileKind.JUNIOR, profileHost.activeProfile?.kind)

        // 5. Launch approved cartridge
        compose.onNodeWithText("Play").performClick()
        assertEquals("Final Fire", playedGame?.title)

        // 6. A1 Security Test: Android Back CANNOT exit JUNIOR Playroom!
        compose.runOnUiThread {
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals("Back press must NOT leave JUNIOR profile", ProfileKind.JUNIOR, profileHost.activeProfile?.kind)
        compose.onNodeWithText("Alex's Playroom").assertIsDisplayed()

        // 7. A1 Security Test: Cancelled / rejected Parent/Manager credential keeps JUNIOR locked!
        nextExitCredentialShouldSucceed = false
        compose.onNodeWithText("Parent / Manager").performClick()
        compose.waitForIdle()
        assertEquals(1, freshExitPrompts)
        assertEquals("Rejected credential must keep JUNIOR locked", ProfileKind.JUNIOR, profileHost.activeProfile?.kind)
        compose.onNodeWithText("Alex's Playroom").assertIsDisplayed()
        compose.onNodeWithText("Manager verification required", substring = true).assertIsDisplayed()

        // 8. A1 Security Test: Fresh Manager authentication cleanly exits JUNIOR back to Owner!
        nextExitCredentialShouldSucceed = true
        compose.onNodeWithText("Parent / Manager").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            profileHost.activeProfile?.kind == ProfileKind.MANAGER
        }
        assertEquals(2, freshExitPrompts)
        assertTrue("SafeSave must be restored upon returning to Owner", LegacySafeSaveAccess.permitted(context))
    }

    @Test
    fun juniorSessionGateRejectsReusedSetupAuthCancelledExpiredAndReplayedExitGrants() =
        runBlocking {
            var nowMs = 1_000_000L
            val gate = JuniorSessionGate(clockMs = { nowMs }, exitGrantTtlMs = 60_000L)

            // Authenticate Manager for setup while in Owner mode
            assertTrue(gate.authenticateForSetup(inJuniorSession = false) { true })
            assertTrue(gate.isManagerSetupValid())

            // Entering JUNIOR MUST wipe setup verification immediately
            gate.lockForJuniorSession()
            assertFalse("Setup credential must NEVER survive into JUNIOR session", gate.isManagerSetupValid())
            assertFalse(
                "Setup authentication cannot run while still in JUNIOR session",
                gate.authenticateForSetup(inJuniorSession = true) { true },
            )

            // Cancelled or rejected fresh exit attempt leaves session locked
            val (cancelledOutcome, cancelledGrant) = gate.requestFreshExitFromJunior { false }
            assertEquals(JuniorSessionGate.ExitOutcome.REJECTED_OR_CANCELLED, cancelledOutcome)
            assertNull(cancelledGrant)
            assertFalse(gate.consumeExitGrant(cancelledGrant))

            // Expired exit grant fails closed after TTL
            val (grantedOutcome, expiringGrant) = gate.requestFreshExitFromJunior { true }
            assertEquals(JuniorSessionGate.ExitOutcome.GRANTED, grantedOutcome)
            assertNotNull(expiringGrant)
            nowMs += 61_000L
            assertFalse("Expired exit grant must fail closed", gate.isExitGrantValid(expiringGrant))
            assertFalse("Consuming an expired exit grant must fail closed", gate.consumeExitGrant(expiringGrant))

            // Single-use grant succeeds once and rejects replay
            val (_, freshGrant) = gate.requestFreshExitFromJunior { true }
            assertTrue(gate.consumeExitGrant(freshGrant))
            assertFalse("Replaying a consumed exit grant must fail closed", gate.consumeExitGrant(freshGrant))
        }

    @Test
    fun twoProfilesPlayingSameGbaGameHaveCompletelyIsolatedBatteryAndStateSaves() =
        runBlocking {
            val context = compose.activity.applicationContext
            val dirs = DirectoriesManager(context)
            val finalFire = sampleGames().first()
            val gbaConfig = SystemCoreConfig(coreID = CoreID.MGBA, controllerConfigs = hashMapOf())
            val registryFile = File(context.filesDir, "cartdeck/profile-registry.txt")
            val alexId = UUID.randomUUID().toString()

            val ownerProfile =
                ManagedProfile(
                    profileId = PlayerProfile.LEGACY_OWNER_ID,
                    displayName = "Owner",
                    kind = ProfileKind.MANAGER,
                )
            val alexProfile =
                ManagedProfile(
                    profileId = alexId,
                    displayName = "Alex",
                    kind = ProfileKind.JUNIOR,
                )

            // 1. Owner plays Final Fire and saves battery SRAM, autosave, and manual slot 1
            ProfileRegistryStore(registryFile).write(
                ProfileRegistryState(
                    profiles = listOf(ownerProfile, alexProfile),
                    activeProfileId = ownerProfile.profileId,
                ),
            )
            assertEquals(
                ProfileRuntimeResolver.LaunchResolution.UseLegacyOwner,
                ProfileRuntimeResolver.resolveForLibretro(context, finalFire, gbaConfig),
            )
            val binding = CartridgeSaveBinding(dirs, installedGames = { listOf(finalFire) })
            val ownerSaves = SavesManager(dirs, binding)
            val ownerStates = StatesManager(dirs, binding)
            val ownerBattery = ByteArray(32_768) { 0x1A }
            val ownerAuto = SaveState("OWNER-AUTOSAVE".toByteArray(), SaveState.Metadata(0, 1))
            val ownerSlot1 = SaveState("OWNER-SLOT-1".toByteArray(), SaveState.Metadata(0, 1))
            ownerSaves.setSaveRAM(finalFire, ownerBattery, CoreID.MGBA)
            ownerStates.setAutoSave(finalFire, CoreID.MGBA, ownerAuto, gbaConfig.stateNamespace)
            ownerStates.setSlotSave(finalFire, ownerSlot1, CoreID.MGBA, 0, gbaConfig.stateNamespace)

            // 2. Switch active profile to Alex (JUNIOR) -> MUST resolve isolated ProfileRuntimeSaves
            ProfileRegistryStore(registryFile).write(
                ProfileRegistryState(
                    profiles = listOf(ownerProfile, alexProfile),
                    activeProfileId = alexProfile.profileId,
                ),
            )
            val alexResolution = ProfileRuntimeResolver.resolveForLibretro(context, finalFire, gbaConfig)
            assertTrue(
                "Expected isolated runtime for secondary profile, got $alexResolution",
                alexResolution is ProfileRuntimeResolver.LaunchResolution.UseIsolatedProfile,
            )
            val alexRuntime = (alexResolution as ProfileRuntimeResolver.LaunchResolution.UseIsolatedProfile).runtime

            // Alex must start with ZERO access to Owner's progress!
            assertNull("Alex must NOT read Owner's battery save", alexRuntime.ram.getSaveRAM(finalFire, gbaConfig))
            assertNull(
                "Alex must NOT read Owner's autosave",
                alexRuntime.states.getAutoSave(finalFire, CoreID.MGBA, gbaConfig.stateNamespace),
            )
            assertNull(
                "Alex must NOT read Owner's manual slot 1",
                alexRuntime.states.getSlotSave(finalFire, CoreID.MGBA, 0, gbaConfig.stateNamespace),
            )

            // 3. Alex saves independent progress on the exact same cartridge
            val alexBattery = ByteArray(32_768) { 0x7E }
            val alexAuto = SaveState("ALEX-AUTOSAVE".toByteArray(), SaveState.Metadata(0, 1))
            val alexSlot1 = SaveState("ALEX-SLOT-1".toByteArray(), SaveState.Metadata(0, 1))
            alexRuntime.ram.setSaveRAM(finalFire, alexBattery, CoreID.MGBA)
            alexRuntime.states.setAutoSave(finalFire, CoreID.MGBA, alexAuto, gbaConfig.stateNamespace)
            alexRuntime.states.setSlotSave(finalFire, alexSlot1, CoreID.MGBA, 0, gbaConfig.stateNamespace)

            // 4. Verify complete bidirectional segregation
            assertArrayEquals(alexBattery, alexRuntime.ram.getSaveRAM(finalFire, gbaConfig))
            assertArrayEquals(
                alexAuto.state,
                alexRuntime.states.getAutoSave(finalFire, CoreID.MGBA, gbaConfig.stateNamespace)?.state,
            )
            assertArrayEquals(
                alexSlot1.state,
                alexRuntime.states.getSlotSave(finalFire, CoreID.MGBA, 0, gbaConfig.stateNamespace)?.state,
            )

            assertArrayEquals(
                "Owner battery save must remain untouched by Alex",
                ownerBattery,
                ownerSaves.getSaveRAM(finalFire, gbaConfig),
            )
            assertArrayEquals(
                "Owner autosave must remain untouched by Alex",
                ownerAuto.state,
                ownerStates.getAutoSave(finalFire, CoreID.MGBA, gbaConfig.stateNamespace)?.state,
            )
            assertArrayEquals(
                "Owner slot 1 must remain untouched by Alex",
                ownerSlot1.state,
                ownerStates.getSlotSave(finalFire, CoreID.MGBA, 0, gbaConfig.stateNamespace)?.state,
            )
        }

    @Test
    fun unsupportedNativeAndLibretroIsolationUsesSharedSaves() {
        val context = compose.activity.applicationContext
        val registryFile = File(context.filesDir, "cartdeck/profile-registry.txt")
        val alexId = UUID.randomUUID().toString()
        ProfileRegistryStore(registryFile).write(
            ProfileRegistryState(
                profiles =
                    listOf(
                        ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER),
                        ManagedProfile(alexId, "Alex", ProfileKind.STANDARD),
                    ),
                activeProfileId = alexId,
            ),
        )

        listOf(
            SystemID.PLAYSTATION_2,
            SystemID.PLAYSTATION_3,
            SystemID.WII_U,
            SystemID.XBOX,
            SystemID.XBOX360,
        ).forEach { systemId ->
            val refusal = ProfileRuntimeResolver.checkNativeEngineAccess(context, GameSystem.findById(systemId.dbname))
            assertNull("Native saves should be shared for $systemId", refusal)
        }

        val pspGame =
            Game(
                id = 9,
                fileName = "psp-game.iso",
                fileUri = "file:///roms/psp/psp-game.iso",
                title = "PSP Test",
                systemId = SystemID.PSP.dbname,
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = UUID.randomUUID().toString(),
            )
        val pspResolution =
            ProfileRuntimeResolver.resolveForLibretro(
                context,
                pspGame,
                SystemCoreConfig(coreID = CoreID.PPSSPP, controllerConfigs = hashMapOf()),
            )
        assertTrue(
            "PSP uses shared saves where isolation is unsupported",
            pspResolution == ProfileRuntimeResolver.LaunchResolution.UseSharedSave,
        )

        // Switch back to Owner -> all engines remain permitted
        ProfileRegistryStore(registryFile).write(
            ProfileRegistryState(
                profiles =
                    listOf(
                        ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER),
                        ManagedProfile(alexId, "Alex", ProfileKind.STANDARD),
                    ),
                activeProfileId = PlayerProfile.LEGACY_OWNER_ID,
            ),
        )
        assertNull(
            ProfileRuntimeResolver.checkNativeEngineAccess(
                context,
                GameSystem.findById(SystemID.PLAYSTATION_2.dbname),
            ),
        )
        assertEquals(
            ProfileRuntimeResolver.LaunchResolution.UseLegacyOwner,
            ProfileRuntimeResolver.resolveForLibretro(
                context,
                pspGame,
                SystemCoreConfig(coreID = CoreID.PPSSPP, controllerConfigs = hashMapOf()),
            ),
        )
    }

    @Test
    fun upgradedDeviceWithOnlyJuniorProfileRecoversOwnerSafelyWithManagerCredential() {
        val context = compose.activity.applicationContext
        val registryFile = File(context.filesDir, "cartdeck/profile-registry.txt")
        ProfileRegistryStore(registryFile).write(
            ProfileRegistryState(
                activeProfileId = "legacy-safety",
                profiles =
                    listOf(
                        ManagedProfile(
                            profileId = "legacy-safety",
                            displayName = "safety",
                            kind = ProfileKind.JUNIOR,
                        ),
                    ),
            ),
        )
        assertFalse(LegacySafeSaveAccess.permitted(context))
        val profileHost = Wave3ProfileHost(context)
        assertFalse(profileHost.hasManagerProfile)

        compose.setContent {
            CartridgeLibraryTheme {
                var verified by remember { mutableStateOf(false) }
                ProfileManagerDestination(
                    profileHost = profileHost,
                    games = sampleGames(),
                    managerVerified = verified,
                    onVerifyManager = { verified = true },
                    onOpenPlayroom = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        compose.onNodeWithText("Owner (Manager) profile missing").assertIsDisplayed()
        compose.onNodeWithText("Verify Manager credential to restore Owner").performClick()
        compose.onNodeWithText("Restore & switch to Owner (Manager)").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            profileHost.hasManagerProfile && profileHost.activeProfile?.kind == ProfileKind.MANAGER
        }
        assertTrue(
            "Existing Junior profile safety must be preserved",
            profileHost.state.profile("legacy-safety") != null,
        )
        assertTrue(
            "SafeSave must become accessible again after Owner recovery",
            LegacySafeSaveAccess.permitted(context),
        )
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun activePlayerIdentityJourneyPersistsCartIconAndColour() {
        val context = compose.activity.applicationContext
        val host = Wave3ProfileHost(context)
        val player = ManagedProfile(UUID.randomUUID().toString(), "Taylor", ProfileKind.STANDARD)
        val owner =
            ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER)
        assertTrue(host.persist(ProfileRegistryState(listOf(owner, player), player.profileId)))
        compose.setContent {
            CartridgeLibraryTheme {
                ProfileManagerDestination(
                    profileHost = host,
                    managerVerified = false,
                    onVerifyManager = {},
                    onOpenPlayroom = {},
                )
            }
        }
        compose.onNodeWithText("My profile").performScrollTo().performClick()
        captureScreen("d01-my-profile.png")
        compose.onNodeWithText("Edit name").performScrollTo().performClick()
        captureScreen("d01-edit-name.png")
        compose.onNodeWithText("Display name").performScrollTo().performTextClearance()
        compose.onNodeWithText("Display name").performTextInput("Taylor revised")
        compose.onNodeWithText("Save name").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            host.state.active()?.displayName == "Taylor revised"
        }
        assertEquals(player.profileId, host.state.activeProfileId)

        compose.onNodeWithText("Build or choose your CARTY").performScrollTo().performClick()
        compose.onNodeWithText("Build Your CARTY").performScrollTo().performClick()
        captureScreen("d01-build-cart.png")
        compose.onNodeWithText("Shield").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Live profile identity preview").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        compose.onNodeWithText("Save CARTY").assertIsDisplayed().performClick()
        val cart =
            com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity(
                com.swordfish.lemuroid.app.shared.profile.MiniatureCartIdentity(
                    body = com.swordfish.lemuroid.app.shared.profile.CartBody.SHIELD,
                ),
            )
        compose.waitUntil(timeoutMillis = 5_000) {
            host.state.active()?.identityRecipe == cart.encode()
        }
        compose.onNodeWithText("Build or choose your CARTY").performScrollTo().performClick()
        compose.onNodeWithText("Choose an icon").performScrollTo().performClick()
        captureScreen("d01-icon-selection.png")
        compose.onNodeWithText("Whale").performScrollTo().performClick()
        compose.onNodeWithText("Save icon").assertIsDisplayed().performClick()
        val icon = cart.copy(icon = com.swordfish.lemuroid.app.shared.profile.CartIllustratedIcon.WHALE)
        compose.waitUntil(timeoutMillis = 5_000) {
            host.state.active()?.identityRecipe == icon.encode()
        }
        compose.onNodeWithText("Profile colour").performScrollTo().performClick()
        captureScreen("d01-profile-colour.png")
        compose.onNodeWithText("Ocean").performScrollTo().performClick()
        compose.onNodeWithText("Save colour").assertIsDisplayed().performClick()
        val coloured =
            icon.copy(
                cart = icon.cart.copy(colours = com.swordfish.lemuroid.app.shared.profile.CartColourway.OCEAN),
            )
        compose.waitUntil(timeoutMillis = 5_000) {
            host.state.active()?.identityRecipe == coloured.encode()
        }
        val reopened = Wave3ProfileHost(context).state
        assertEquals(player.profileId, reopened.activeProfileId)
        assertEquals(
            player.copy(displayName = "Taylor revised", identityRecipe = coloured.encode()),
            reopened.active(),
        )
        assertEquals(owner, reopened.profile(owner.profileId))
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun managerRemovalReviewLeavesRegistryAndDataReferencesUntouched() {
        val context = compose.activity.applicationContext
        val host = Wave3ProfileHost(context)
        val owner = ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER)
        val player =
            ManagedProfile(
                UUID.randomUUID().toString(),
                "Morgan",
                ProfileKind.STANDARD,
                dataRefs = setOf("saves/morgan"),
            )
        val fixture = java.io.File(context.cacheDir, UUID.randomUUID().toString())
        val protectedFiles =
            listOf("saves/morgan", "saves/owner", "backups/shared", "games/shared").map { path ->
                fixture.resolve(path).apply {
                    parentFile!!.mkdirs()
                    writeText(UUID.randomUUID().toString())
                }
            }

        fun fingerprints() =
            protectedFiles.associateWith {
                java.security.MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList()
            }
        val before = fingerprints()
        val initial = ProfileRegistryState(listOf(owner, player), owner.profileId)
        assertTrue(host.persist(initial))
        compose.setContent {
            CartridgeLibraryTheme {
                ProfileManagerDestination(
                    profileHost = host,
                    managerVerified = true,
                    onVerifyManager = {},
                    onOpenPlayroom = {},
                )
            }
        }
        compose.onNodeWithText("Manage player identities").performScrollTo()
        captureScreen("d01-manage-profiles.png")
        assertTrue(compose.onAllNodesWithText("Review archive · Owner").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Review archive · Morgan").performScrollTo().performClick()
        captureScreen("d01-removal-review.png")
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(initial, host.state)
        compose.onNodeWithText("Review archive · Morgan").performScrollTo().performClick()
        compose.onNodeWithText("Archive player").performScrollTo().assertIsDisplayed()
        captureScreen("d01-final-confirmation.png")
        compose.onNodeWithText("Archive player").performClick()
        compose.waitUntil(5000) { host.state.profiles.any { it.displayName == "Morgan" && it.archived } }
        assertEquals(before, fingerprints())
        captureScreen("ux04-archived.png")
        compose.onNodeWithText("Restore player · Morgan", substring = true).performScrollTo().assertIsDisplayed()
        captureScreen("d01-removal-receipt.png")
        compose.onNodeWithText("Restore player · Morgan", substring = true).performClick()
        captureScreen("ux04-restore.png")
        compose.onNodeWithText("Restore player").performScrollTo().performClick()
        compose.waitUntil(5000) { host.state == initial }
        assertEquals(before, fingerprints())
        assertEquals(initial, host.state)
        assertEquals(initial, Wave3ProfileHost(context).state)
        compose.onNodeWithText("Review archive · Morgan").performScrollTo().performClick()
        compose.onNodeWithText("Delete player · keep files").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(initial, Wave3ProfileHost(context).state)
        compose.onNodeWithText("Delete player · keep files").performScrollTo().performClick()
        compose.onNodeWithText("Permanently delete identity").performScrollTo()
        captureScreen("ux04k-delete.png")
        compose.onNodeWithText("Permanently delete identity").performClick()
        compose.waitUntil(5000) { host.state.profiles == listOf(owner) }
        assertEquals(listOf(owner), Wave3ProfileHost(context).state.profiles)
        assertEquals(before, fingerprints())
    }

    @Test
    fun profileStudioShortcutPortrait() = profileStudioShortcut("portrait")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun profileStudioShortcutLandscape() = profileStudioShortcut("landscape")

    private fun profileStudioShortcut(mode: String) {
        val host = Wave3ProfileHost(compose.activity.applicationContext)
        val player = ManagedProfile(UUID.randomUUID().toString(), "Taylor", ProfileKind.STANDARD)
        val owner = ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER)
        val initial = ProfileRegistryState(listOf(owner, player), player.profileId)
        assertTrue(host.persist(initial))
        var opened = ""
        compose.setContent {
            CartridgeLibraryTheme {
                ProfileManagerDestination(
                    profileHost = host,
                    managerVerified = false,
                    onVerifyManager = {},
                    onOpenPlayroom = {},
                    onOpenStudio = { opened = it.name },
                )
            }
        }
        captureScreen("profile-studio-$mode.png")
        compose.onNodeWithText("Customisation Studio").performScrollTo().performClick()
        assertEquals("HOME", opened)
        assertEquals(initial, host.state)
    }

    private fun openBuilderForResponsiveTest(
        fontScale: Float = 1f,
        landscape: Boolean = false,
    ): Pair<Wave3ProfileHost, ProfileRegistryState> {
        val host = Wave3ProfileHost(compose.activity.applicationContext)
        val owner = ManagedProfile(PlayerProfile.LEGACY_OWNER_ID, "Owner", ProfileKind.MANAGER)
        val player = ManagedProfile(UUID.randomUUID().toString(), "Taylor", ProfileKind.STANDARD)
        val state = ProfileRegistryState(listOf(owner, player), player.profileId)
        assertTrue(host.persist(state))
        compose.setContent {
            CartridgeLibraryTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    ProfileManagerDestination(
                        profileHost = host,
                        managerVerified = false,
                        onVerifyManager = {},
                        onOpenPlayroom = {},
                    )
                }
            }
        }
        if (landscape) captureScreen("owner-profile-landscape.png")
        compose.onNodeWithText("My profile").performScrollTo().performClick()
        compose.onNodeWithText("Build or choose your CARTY").performScrollTo().performClick()
        compose.onNodeWithText("Build Your CARTY").performScrollTo().performClick()
        return host to state
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun landscapeBuilderKeepsPreviewAndSupportsDraftDiscard() {
        val (host, initial) = openBuilderForResponsiveTest(landscape = true)
        compose.onNodeWithText("Shield").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Live profile identity preview").assertIsDisplayed()
        compose.onNodeWithText("Save CARTY").assertIsDisplayed()
        captureScreen("d01-builder-landscape.png")
        compose.onNodeWithText("Randomise").performScrollTo().performClick()
        compose.onNodeWithText("Reset").performScrollTo().performClick()
        compose.onNodeWithText("Pocket").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Shield").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("Shield").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Discard draft").performClick()
        compose.onNodeWithText("My profile").assertIsDisplayed()
        assertEquals(initial, host.state)
        assertEquals(initial, Wave3ProfileHost(compose.activity.applicationContext).state)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp-land")
    fun tabletBuilderCanSelectAllSixCategoriesAndSave() {
        val (host, initial) = openBuilderForResponsiveTest()
        val options =
            listOf(
                "Body" to "Shield",
                "Expression" to "Brave",
                "Colours" to "Ocean",
                "Accessories" to "Headphones",
                "Decals" to "Star",
                "Background" to "Amethyst",
            )
        for ((category, option) in options) {
            // The selected category also appears as the picker heading.
            compose.onAllNodesWithText(category)[0].performScrollTo().performClick()
            compose.onNodeWithText(option).performScrollTo().performClick().assertIsSelected()
        }
        compose.onNodeWithContentDescription("Live profile identity preview").assertIsDisplayed()
        captureScreen("d01-builder-tablet.png")
        compose.onNodeWithText("Save CARTY").assertIsDisplayed().performClick()
        val expected = "cart-v1:SHIELD:BRAVE:OCEAN:HEADPHONES:STAR:AMETHYST:-"
        compose.waitUntil(timeoutMillis = 5_000) {
            host.state.active()?.identityRecipe == expected
        }
        assertEquals(initial.activeProfileId, host.state.activeProfileId)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun largeTextBuilderRetainsAccessibleOptionsAndCancel() {
        val (host, initial) = openBuilderForResponsiveTest(fontScale = 1.5f)
        compose.onAllNodesWithText("Expression")[0].performScrollTo().performClick()
        compose.onNodeWithText("Happy").performScrollTo().assertIsSelected()
        captureScreen("d01-builder-large-text.png")
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        compose.onNodeWithText("My profile").assertIsDisplayed()
        assertEquals(initial, host.state)
    }
}
