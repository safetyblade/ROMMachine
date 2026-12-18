package com.swordfish.lemuroid.app.mobile.feature.main

import android.graphics.Bitmap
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
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.lib.library.db.entity.Game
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
                ui.onNodeWithText("Open").performScrollTo().performClick()
                dom("document.querySelector('#playlist input')?.value==='Xbox drills'")
                click("Pin playlist to gameplay")
                rendered("Xbox drills")
                ui.onNodeWithText("Entry 1 · Reps 1/3").performScrollTo().assertIsDisplayed()
            } else {
                search("Metang", "Metang")
                click("Pin Metang · Matchups")
                rendered("Metang")
                capture("metang")
                ui.onNodeWithText("Open").performScrollTo().performClick()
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
}
