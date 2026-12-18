package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.UiAutomation
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.xbox.XboxOrientation
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** QA only. Use the production WebViewClient, remote endpoints, port, native search and renderer. */
class CartlinkDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun browser(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) browser(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun js(script: String): String {
        val done = CountDownLatch(1)
        var result = "no WebView"
        ui.runOnUiThread {
            val web = browser(ui.activity.window.decorView)
            if (web == null) {
                done.countDown()
            } else {
                web.evaluateJavascript(script) {
                    result = it
                    done.countDown()
                }
            }
        }
        check(done.await(5, TimeUnit.SECONDS))
        return result
    }

    private fun dom(check: String) {
        ui.waitUntil(30000) { js("Boolean($check)") == "true" }
    }

    private fun click(text: String) {
        val selector = "Array.from(document.querySelectorAll('button')).find(b=>!b.disabled&&b.textContent==='$text')"
        dom(selector)
        js("$selector.click()")
    }

    private fun waitFor(text: String) {
        ui.waitUntil(30000) {
            ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun search(
        query: String,
        hit: String,
    ) {
        waitFor("Search companion")
        ui.onNode(hasSetTextAction()).performTextReplacement(query)
        val match = hasText(hit, substring = true) and hasClickAction() and !hasSetTextAction()
        ui.waitUntil(30000) { ui.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(match).performClick()
        waitFor("Back to search results")
    }

    private fun capture(label: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        ui.activity.openFileOutput("qa-$label.png", 0).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun xbox() = exercise(true)

    @Test fun pokemon() = exercise(false)

    private fun exercise(xbox: Boolean) {
        val app = ui.activity
        val provider = if (xbox) CartlinkRegistry.fightdex else CartlinkRegistry.pokedeck
        val title = if (xbox) "Soulcalibur II (USA).xiso" else "Pokemon Emerald Rogue.gba"
        val game =
            Game(
                id = 1, fileName = title, fileUri = "file:///qa/$title", title = title,
                systemId = if (xbox) "xbox" else "gba", developer = null, coverFrontUrl = null,
                lastIndexedAt = 1L, cartridgeId = "device-qa-" + provider.id,
            )
        CartlinkPreferencesStore.save(app, game, CartlinkCartridgePrefs().withAssignedCompanion(provider.id))
        val key = settings(app, game).name
        var panel by mutableStateOf(true)
        val state = CompanionState()
        ui.setContent {
            CartridgeLibraryTheme(ShelfAppearance()) {
                if (panel) {
                    Consult(game = game, close = { panel = false }, pin = {
                        state.reference = it
                        panel = false
                    })
                } else {
                    ReferenceOverlay(game, state, true, play = { Box(Modifier.fillMaxSize()) }, open = { panel = true })
                }
            }
        }

        fun rendered(name: String) {
            waitFor(name)
            val delivery = CartlinkDelivery(app, key, provider.id, "")
            ui.waitUntil(10000) { delivery.previous()?.let { JSONObject(it).getString("stage") == "rendered" } == true }
            ui.runOnIdle {
                check(browser(app.window.decorView) == null)
                val restored = CompanionState()
                restored.bindWorkspace(app, game, key)
                check(requireNotNull(restored.reference).title.contains(name))
            }
        }
        try {
            if (xbox) {
                dom("document.querySelector('#game')?.value==='sc2' && document.querySelector('[value=sc2-spawn]')")
                js(
                    "const f=document.getElementById('fighter');" +
                        "f.value='sc2-spawn';f.dispatchEvent(new Event('change'))",
                )
                for (move in listOf("Hell Splitter", "Necro Blast", "Jealous Rage")) {
                    search(move, "Spawn · $move")
                    dom("document.querySelector('#detail h2')?.textContent==='$move'")
                    click("Add to playlist")
                    ui.onNodeWithText("Back to search results").performClick()
                }
                js(
                    "const n=document.querySelector('#playlist input');" +
                        "n.value='Xbox drills';n.dispatchEvent(new Event('input'))",
                )
                click("Save playlist")
                dom("document.querySelector('#status').textContent.includes('saved to this cartridge')")
                capture("workspace")
                click("Pin playlist to gameplay")
                rendered("Xbox drills")
                ui.onNodeWithText("Next").performScrollTo().performClick()
                ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
                capture("playlist")
                ui.onNodeWithText("Tools").assertIsDisplayed().performClick()
                ui.onNodeWithText("Mini").performScrollTo().performClick()
                ui.onNodeWithText("Medium").performScrollTo().performClick()
                ui.onNodeWithText("Large").performScrollTo().performClick()
                ui.onNodeWithText("Small").assertIsDisplayed()
                ui.onNodeWithText("Turn").performScrollTo().performClick()
                ui.onNodeWithText("0°").assertIsDisplayed()
                android.os.SystemClock.sleep(450)
                capture("turned")
                ui.onNodeWithText("0°").performClick()
                ui.onNodeWithText("Rotate").performScrollTo().performClick()
                waitFor("Entry 1/3 · Reps 1/3")
                ui.onNodeWithText("Pause").performScrollTo().performClick()
                ui.onNodeWithText("Entry 1/3 · Reps 1/3").assertIsDisplayed()
                ui.onNodeWithText("Small").assertIsDisplayed()
                ui.waitForIdle()
                android.os.SystemClock.sleep(450)
                capture("mini")
                ui.onNodeWithText("Full").performScrollTo().performClick()
                ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Open").assertIsDisplayed().performClick()
                dom("document.querySelector('#playlist input')?.value==='Xbox drills'")
                click("Pin playlist to gameplay")
                rendered("Xbox drills")
                ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
            } else {
                search("Metang", "Metang")
                click("Pin Metang · Matchups")
                rendered("Metang")
                capture("metang")
                ui.onNodeWithText("Open").assertIsDisplayed().performClick()
                search("Metang", "Metang")
                dom("document.querySelector('details.panel summary')?.textContent.includes('Estimate damage')")
                js("document.querySelector('details.panel summary').click()")
                dom("document.querySelector('select[aria-label=\"Your Pokémon\"]')")
                js("document.querySelector('select[aria-label=\"Your Pokémon\"]').value='Blaziken'")
                js("document.querySelector('select[aria-label=\"Move\"]').value='Flamethrower'")
                click("Calculate damage")
                click("Pin Metang · Damage")
                rendered("Metang · Damage")
                waitFor("142–168 HP")
                capture("damage")
                ui.onNodeWithText("Open").assertIsDisplayed().performClick()
                search("Ralts", "Ralts")
                click("Pin Ralts · Base stats")
                rendered("Ralts")
                capture("ralts")
                assertEquals("Ralts · Base stats", state.reference?.title)
            }
        } finally {
            capture(provider.id)
        }
    }

    @Test fun rotateXbox() = rotate(false)

    @Test fun rotateXbox360() = rotate(true)

    private fun rotate(x360: Boolean) {
        val app = ui.activity
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = instrumentation.uiAutomation
        val side = if (x360) "xenia" else "hakux"
        val game =
            Game(
                id = 2, fileName = "qa", fileUri = "file:///qa/$side", title = "QA",
                systemId = (if (x360) SystemID.XBOX360 else SystemID.XBOX).dbname,
                developer = null, coverFrontUrl = null, lastIndexedAt = 1L, cartridgeId = "rotation-$side",
            )
        val provider = CartlinkRegistry.fightdex
        val raw = instrumentation.context.assets.open("fight.json").bufferedReader().use { it.readText() }
        val json = JSONArray(raw).getJSONObject(0)
        val card = requireNotNull(CartlinkProtocol.parseMessage(json.toString(), json.getString("nonce"), provider))
        CartlinkPreferencesStore.save(app, game, CartlinkCartridgePrefs().withAssignedCompanion(provider.id))
        val state = CompanionState()
        state.bindWorkspace(app, game, settings(app, game).name)
        check(state.commitPin(card))
        val preferences = GripArcProfileStore(app)
        app.intent.putExtra("cartdeck.game", game)

        fun mode(value: ControlsOrientation?) {
            check(preferences.saveOrientation(game, value))
            ui.runOnUiThread { XboxOrientation.apply(app) }
        }
        val viewports = java.util.concurrent.ConcurrentHashMap<Int, Rect>()
        var pad by mutableStateOf(false)
        try {
            mode(ControlsOrientation.AUTOMATIC)
            check(device.setRotation(UiAutomation.ROTATION_FREEZE_0))
            ui.setContent {
                CartridgeLibraryTheme(ShelfAppearance()) {
                    ReferenceOverlay(game, state, true, play = {
                        val orientation = LocalConfiguration.current.orientation
                        androidx.compose.runtime.key(orientation, pad) {
                            XboxGameControls(
                                onInput = {},
                                controllerId = if (x360) TouchControllerID.XBOX360 else TouchControllerID.XBOX,
                                physicalControllerConnected = pad,
                                game = game,
                                presentationAspect = if (x360) 16f / 9 else 4f / 3,
                            ) { viewports[orientation] = Rect(it) }
                        }
                    }, open = {})
                }
            }

            fun frame(
                landscape: Boolean,
                tag: String,
            ) {
                val key = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                ui.waitUntil(15000) {
                    app.resources.configuration.orientation == key && viewports[key]?.isEmpty == false
                }
                ui.waitForIdle()
                // Wait for the surface and controller art to reach the compositor after rotation.
                android.os.SystemClock.sleep(700)
                ui.waitForIdle()
                val viewport = requireNotNull(viewports[key])
                val root = app.window.decorView
                check(Rect(0, 0, root.width, root.height).contains(viewport))
                val pin = ui.onNodeWithText("Owner test").fetchSemanticsNode().boundsInRoot
                if (landscape) check(viewport.right <= pin.left) else check(viewport.top >= pin.bottom)
                println("$side $tag ${root.width}x${root.height} $viewport $pin")
                check(ui.activity === app && state.reference == card)
                capture(side + tag)
                viewports.remove(
                    if (landscape) Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE,
                )
            }
            frame(false, "start")
            ui.onNodeWithText("Next").performScrollTo().performClick()
            check(device.setRotation(UiAutomation.ROTATION_FREEZE_90))
            frame(true, "side")
            ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
            check(device.setRotation(UiAutomation.ROTATION_FREEZE_0))
            frame(false, "return")
            ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
            mode(ControlsOrientation.LANDSCAPE)
            frame(true, "fixed")
            ui.runOnIdle {
                viewports.clear()
                pad = true
            }
            frame(true, "pad")
            mode(ControlsOrientation.PORTRAIT)
            frame(false, "upright")
        } finally {
            mode(null)
            device.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
    }
}
