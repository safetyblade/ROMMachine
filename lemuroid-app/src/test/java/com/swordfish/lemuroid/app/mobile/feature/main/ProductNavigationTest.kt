package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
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

    @Test fun rotationKeepsVaultInstallationHostAndItsCompositionAlive() {
        val context = compose.activity
        val host = ComponentName(context, MainActivity::class.java)
        val info = context.packageManager.getActivityInfo(host, 0)
        val rotation =
            ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or
                ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_SCREEN_LAYOUT
        assertEquals(rotation, info.configChanges and rotation)
    }

    @Test fun mountedTopDockDoesNotReserveSystemNavigationBelowShelf() {
        val bars = androidx.compose.foundation.layout.WindowInsets(8, 32, 6, 118)
        val density = androidx.compose.ui.unit.Density(2.5f)
        val mounted = productInsets(bars, true)
        assertEquals(0, mounted.getBottom(density))
        assertEquals(32, mounted.getTop(density))
        assertEquals(8, mounted.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr))
        assertEquals(118, productInsets(bars, false).getBottom(density))
    }

    @Test fun mountedSearchUsesLocalKeysAndCommitsOnlyOnDone() {
        var query = ""
        compose.setContent {
            CartridgeLibraryTheme {
                CompanionField("", { query = it }, label = { Text("Search companion") }, clipped = true)
            }
        }
        compose.onNodeWithText("Search companion").performClick()
        compose.onNodeWithText("a").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals("", query) }
        compose.onNodeWithText("Search companion").performClick()
        compose.onNodeWithText("b").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals("b", query) }
    }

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
                        composable(MainRoute.CARTVAULT_CONSOLES) {
                            TextButton(onClick = nav::returnToShelf) {
                                Text("Return from console management")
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
    fun directGemEntryCanReturnFromConsoleManagementWithoutPriorShelf() {
        mount(MainRoute.GEM)
        compose.runOnIdle { controller.navigate("cartvault/consoles") }
        compose.onNodeWithText("Return from console management").performClick()
        expect(MainRoute.HOME)
    }
}
