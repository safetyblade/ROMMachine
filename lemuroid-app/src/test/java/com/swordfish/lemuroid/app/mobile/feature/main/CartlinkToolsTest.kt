package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CartlinkToolsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun rotationPauseAndReboot() {
        val first = ToolClock().toggle(100, 1000).mark(260)
        val restored = ToolClock.read(first.encode())
        assertEquals(listOf(160L), restored.marks)
        assertEquals(60000L, restored.time(60100))
        assertEquals(900L, restored.toggle(1000, 1000).time(8000))
        assertFalse(restored.valid(10, 200000))
    }

    @Test
    fun routeAndPracticeRoundTrip() {
        val route = ToolRoute("test", "Demo", "Practice", "NES", "1", listOf("A", "B"))
        val raw = route.session()
        val clock = ToolClock().toggle(100, 10).mark(210).mark(440)
        route.submit(raw, clock)
        route.submit(raw, clock, 1)
        val data = raw.getJSONObject("data")
        assertEquals(1, data.getJSONArray("runs").length())
        assertEquals(1, data.getJSONArray("attempts").length())
        assertEquals(340L, route.best(data)?.getLong("timeMs"))
        assertEquals(route.points, ToolRoute.imported(JSONObject(raw.toString())).points)
        assertEquals("fusion", CartlinkCatalogue.match("splitrecord", "gba", "Metroid Fusion (Japan)"))
    }

    @Test
    fun syntheticMapPersistsCustomPoints() {
        val prefs = compose.activity.getSharedPreferences("map-test", 0)
        prefs.edit().clear().commit()
        val store = ToolStore(prefs, "map.v1.tide.")
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState())) { ToolMap(store, false) }
                }
            }
        }
        compose.onNodeWithText("+").performScrollTo().performClick()
        compose.onNodeWithText("→").performScrollTo().performClick()
        compose.onNodeWithText("Place at centre").performScrollTo().performClick()
        compose.onNodeWithText("Visited").performScrollTo().performClick()
        compose.onNodeWithText("Pin location").performScrollTo().performClick()
        compose.runOnIdle {
            val restored = ToolStore(prefs, "map.v1.tide.")
            assertEquals("1.5", restored["zDelta.Quay.Surface"])
            assertTrue(restored["xDelta.Quay.Surface"].toFloat() > 0.5f)
            assertTrue(restored["location"].contains("Point 1"))
            assertTrue(restored["Delta.Quay.Surface"].contains("Visited"))
        }
    }

    @Test
    fun forwardedButtonAndTouchShareTheClock() {
        val prefs = compose.activity.getSharedPreferences("timer-test", 0)
        prefs.edit().clear().commit()
        val route = ToolRoute("qa", "Tide Isles", "Any path", "Test", "1", listOf("Quay", "Beacon"))
        val store = ToolStore(prefs, route.key)
        val input = CartlinkRuntimeInput()
        input.configure(true)
        store["binding"] = "96"
        compose.setContent {
            CompositionLocalProvider(LocalCartlinkTrainerHost provides CartlinkTrainerHost(input, null)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            ToolPanel(route, store, store, ToolV1.entries)
                        }
                    }
                }
            }
        }
        compose.runOnIdle { input.button(0, 96, 0) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Split").performScrollTo().performClick()
        compose.onNodeWithText("− Live timer").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("+ Live timer").performScrollTo().performClick()
        compose.onNodeWithText("Finish").performScrollTo().performClick()
        compose.runOnIdle {
            val data = JSONObject(store["session"]).getJSONObject("data")
            assertEquals(2, route.best(data)?.getJSONArray("splits")?.length())
        }
    }
}
