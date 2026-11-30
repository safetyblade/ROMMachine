package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProductNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: NavHostController

    private fun mount(start: MainRoute) {
        compose.setContent {
            CartridgeLibraryTheme {
                val nav = rememberNavController()
                controller = nav
                val entry by nav.currentBackStackEntryAsState()
                val current = entry?.destination?.route?.let { MainRoute.findByRoute(it) } ?: start
                Column(Modifier.fillMaxSize()) {
                    NavHost(nav, start.route, modifier = Modifier.weight(1f)) {
                        for ((route, _, _) in ProductDestination.mountedDock()) {
                            composable(route) {
                                Text("Content ${route.route}")
                                if (route == MainRoute.CARTVAULT) {
                                    TextButton(onClick = nav::returnToShelf) {
                                        Text("Return to Shelf")
                                    }
                                }
                            }
                        }
                        composable(MainRoute.CARTMOD_INSTALLATION) {
                            TextButton(onClick = nav::returnToShelf) {
                                Text("Return from installation")
                            }
                        }
                    }
                    MainNavigationBar(current, nav)
                }
            }
        }
    }

    private fun expect(route: MainRoute) {
        compose.onNodeWithText("Content ${route.route}").assertExists()
        compose.runOnIdle { assertEquals(route.route, controller.currentDestination?.route) }
    }

    @Test
    fun vaultDockAndReturnActionReopenShelfRepeatedly() {
        mount(MainRoute.HOME)
        repeat(3) {
            compose.onNodeWithText("Vault").performClick()
            expect(MainRoute.CARTVAULT)
            compose.onNodeWithText("Shelf").performClick()
            expect(MainRoute.HOME)
        }
        compose.onNodeWithText("Vault").performClick()
        compose.onNodeWithText("Return to Shelf").performClick()
        expect(MainRoute.HOME)
    }

    @Test
    fun directSafeSaveEntryCanReturnToShelfFromVault() {
        mount(MainRoute.SAFESAVE)
        compose.onNodeWithText("Vault").performClick()
        expect(MainRoute.CARTVAULT)
        compose.onNodeWithText("Shelf").performClick()
        expect(MainRoute.HOME)
        compose.onNodeWithText("GEM").performClick()
        expect(MainRoute.GEM)
        compose.onNodeWithText("Shelf").performClick()
        expect(MainRoute.HOME)
    }

    @Test
    fun directGemEntryCanReturnFromInstallationWithoutPriorShelf() {
        mount(MainRoute.GEM)
        compose.runOnIdle { controller.navigate("cartmod/install/test-cartridge") }
        compose.onNodeWithText("Return from installation").performClick()
        expect(MainRoute.HOME)
    }
}
