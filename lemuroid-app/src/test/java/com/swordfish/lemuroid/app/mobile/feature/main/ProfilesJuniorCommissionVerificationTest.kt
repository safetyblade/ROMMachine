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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
class ProfilesJuniorCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun clearProfileFiles() {
        val dir = File(compose.activity.applicationContext.filesDir, "cartdeck")
        File(dir, "profile-registry.txt").delete()
        File(dir, "profile-registry.txt.bak").delete()
        File(dir, "junior-allowlist.txt").delete()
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
    fun endToEndPlayerSwitcherCreateJuniorApproveCartridgeEnterAndExitPlayroom() {
        val context = compose.activity.applicationContext
        val games = sampleGames()
        var playedGame: Game? = null
        val profileHost = Wave3ProfileHost(context)

        compose.setContent {
            CartridgeLibraryTheme {
                val navController = rememberNavController()
                var managerVerified by remember { mutableStateOf(false) }
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route?.let { MainRoute.findByRoute(it) } ?: MainRoute.HOME
                val isJunior = profileHost.activeProfile?.kind == ProfileKind.JUNIOR

                Scaffold(
                    topBar = {
                        MainTopBar(
                            currentRoute = currentRoute,
                            navController = navController,
                            onUpdateQueryString = {},
                            mainUIState = MainViewModel.UiState(),
                            activeProfile = profileHost.activeProfile,
                            onOpenProfiles = { navController.navigate(MainRoute.PROFILES.route) },
                        )
                    },
                    bottomBar = {
                        MainNavigationBar(
                            currentRoute = currentRoute,
                            navController = navController,
                            juniorMode = isJunior,
                            onSwitchPlayer = { navController.navigate(MainRoute.PROFILES.route) },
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
                                managerVerified = managerVerified,
                                onVerifyManager = { managerVerified = true },
                                onOpenPlayroom = { navController.navigate(MainRoute.JUNIOR_PLAYROOM.route) },
                                onReturnToShelf = { navController.navigate(MainRoute.HOME.route) },
                                modifier = Modifier.padding(padding),
                            )
                        }
                        composable(MainRoute.JUNIOR_PLAYROOM.route) {
                            JuniorPlayroomDestination(
                                profileHost = profileHost,
                                games = games,
                                managerVerified = managerVerified,
                                onPlay = { playedGame = it },
                                onOpenManagerSettings = { navController.navigate(MainRoute.PROFILES.route) },
                                modifier = Modifier.padding(padding),
                            )
                        }
                    }
                }
            }
        }

        // 1. Discoverable current-player pill in MainTopBar opens Profiles
        compose.onNodeWithText("Owner").assertIsDisplayed().performClick()
        compose.onNodeWithText("Who's playing").assertIsDisplayed()
        captureScreen("profiles-player-selection.png")

        // 2. Verify Manager and create a JUNIOR profile without losing Owner (Manager) access!
        compose.onNodeWithText("Verify manager credential").performScrollTo().performClick()
        compose.onNodeWithText("New player name").performScrollTo().performTextInput("Alex")
        compose.onNodeWithText("Create JUNIOR profile").performScrollTo().performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            profileHost.state.profiles.any { it.displayName == "Alex" && it.kind == ProfileKind.JUNIOR }
        }
        assertTrue(
            "Canonical Owner (Manager) profile must be seeded automatically so Owner is never locked out",
            profileHost.hasManagerProfile,
        )
        assertEquals(ProfileKind.MANAGER, profileHost.activeProfile?.kind)
        assertTrue("SafeSave must remain permitted for Owner", LegacySafeSaveAccess.permitted(context))

        // 3. Search & approve Final Fire in the artwork cartridge selector (default-deny: 0 initially)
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

        // 4. Enter JUNIOR Playroom directly
        compose.onNodeWithText("Enter JUNIOR Playroom (Alex)").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("JUNIOR Playroom · Alex").fetchSemanticsNodes().isNotEmpty()
        }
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

        // 5. Launch approved cartridge
        compose.onNodeWithText("Play").performClick()
        assertEquals("Final Fire", playedGame?.title)

        // 6. Exit JUNIOR back to Profiles -> Return to Owner (Manager)
        compose.onNodeWithText("Exit JUNIOR").performClick()
        compose.onNodeWithText("Return to Owner").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            profileHost.activeProfile?.kind == ProfileKind.MANAGER
        }
        assertTrue("SafeSave must be restored upon returning to Owner", LegacySafeSaveAccess.permitted(context))
        compose.onNodeWithText("CARTDECK Shelf Home").assertIsDisplayed()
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
}
