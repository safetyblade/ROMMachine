package com.swordfish.lemuroid.app.mobile.feature.product
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.cartvault.ScreenshotGallery
import com.swordfish.lemuroid.app.mobile.feature.cartvault.legacyFrame
import com.swordfish.lemuroid.app.mobile.feature.cartvault.loadCapture
import com.swordfish.lemuroid.app.mobile.feature.shelf.CoordinatedLivePreview
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.StudioPreviewMode
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverEditor
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverMode
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverPlacement
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.LocalCoverPreview
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.coverTones
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.handheldCover
import com.swordfish.lemuroid.app.shared.cartvault.ScreenshotLibrary
import com.swordfish.lemuroid.app.shared.cartvault.captureTitle
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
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
class PerfsupSurfaceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "w320dp-h720dp-port-mdpi")
    fun compactStudio() = navigation("compact", 1.25f)

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-mdpi")
    fun wideStudio() = navigation("wide", 1f)

    private fun navigation(
        name: String,
        scale: Float,
    ) {
        val tab = mutableStateOf(StudioPreviewMode.SHELF)
        var opened = false
        ui.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, scale),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            CoordinatedLivePreview(ShelfAppearance(), tab.value, { tab.value = it }, { opened = true })
                        }
                    }
                }
            }
        }
        capture("studio-$name")
        StudioPreviewMode.values().forEach { mode ->
            ui.onNodeWithText(mode.title).assertIsDisplayed().performClick()
            ui.runOnIdle { assertEquals(mode, tab.value) }
        }
        ui.onNodeWithText("Full preview").assertIsDisplayed().performClick()
        ui.runOnIdle { assertTrue(opened) }
    }

    @Test fun signatureUsesOnlyTheHeaderAndRetainsLegacyPlacement() {
        val old = "CUSTOM|2.0|0.5|-1.0"
        val placement = CoverPlacement.read(old)
        assertEquals(old, placement.encode())
        for (mode in CoverMode.entries) {
            val treated = placement.copy(mode = mode, signature = true)
            assertEquals(treated, CoverPlacement.read(treated.encode()))
            assertEquals(placement.copy(mode = mode), treated.copy(signature = false))
        }
        val banner = com.swordfish.lemuroid.app.mobile.shared.compose.ui.SignatureBanner(ui.activity)
        val image = Bitmap.createBitmap(2048, 1536, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.RED)
        repeat(2) { banner.draw(Canvas(image), 2048f, 1536f) }
        assertEquals(0xFF07080C.toInt(), image.getPixel(12, 40))
        for (y in listOf(8, 102)) {
            for (x in 760..1290) assertEquals(0xFF07080C.toInt(), image.getPixel(x, y))
        }
        assertEquals(0xFFFF4FA3.toInt(), image.getPixel(12, 113))
        assertEquals(0xFF19F5DA.toInt(), image.getPixel(1900, 113))
        assertEquals(Color.RED, image.getPixel(1024, 116))
        image.recycle()
    }

    @Test fun framingValidation() {
        val placement = CoverPlacement(CoverMode.CUSTOM, 2.3f, -1f, 0.5f)
        assertEquals(placement, CoverPlacement.read(placement.encode()))
        assertEquals(CoverPlacement(), CoverPlacement.read("UNKNOWN|1|0|0"))
        assertEquals(CoverPlacement(CoverMode.CUSTOM), CoverPlacement.read("CUSTOM|NaN|-2|Infinity"))
        assertEquals("Rumble Roses", captureTitle("Rumble_Roses (USA).iso"))
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port-mdpi")
    fun portrait() = exercise("portrait")

    @Test
    @Config(qualifiers = "w800dp-h400dp-land-mdpi")
    fun landscape() = exercise("landscape")

    private fun exercise(layout: String) {
        val landscape = layout == "landscape"
        val root = ui.activity.cacheDir
        val screenshots = ScreenshotLibrary.active(ui.activity)
        val games =
            listOf(180 to 360, 400 to 200, 96 to 96, 50 to 300, 22 to 32, 360 to 420).mapIndexed { i, (w, h) ->
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val brush = Paint(Paint.ANTI_ALIAS_FLAG)
                val canvas = Canvas(image)
                if (i != 5) canvas.drawColor(Color.rgb(35, 40 + i * 19, 105))
                brush.color = Color.rgb(255, 187, 21)
                canvas.drawCircle(w * .5f, h * .44f, w * .38f, brush)
                brush.color = Color.rgb(235, 65, 90)
                canvas.drawRect(0f, h * .62f, w.toFloat(), h * .78f, brush)
                val file = File(root, "art$i.png")
                file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val shot =
                    screenshots.save("Scene $i", 1710000000000L + i, if (i % 2 == 0)"vita" else "ps2") {
                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                assertEquals(w, requireNotNull(loadCapture(shot.file, 640)).width)
                image.recycle()
                Game(
                    fileName = "Scene_$i.iso",
                    fileUri = "content://fixture/$i",
                    title = "Scene $i",
                    systemId = listOf("gba", "gc", "nds", "gb", "psp", "gc")[i],
                    developer = null,
                    coverFrontUrl = file.toURI().toString(),
                    lastIndexedAt = 1,
                )
            }
        assertEquals(6, screenshots.shots().count { it.console != null })
        val old = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        old.eraseColor(Color.BLACK)
        Canvas(old).drawRect(20f, 90f, 340f, 330f, Paint().apply { color = Color.CYAN })
        screenshots.save("Legacy", 1710000000010L) { old.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val page = mutableStateOf("gem")
        var opened = ""
        ui.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    when (page.value) {
                        "gem" -> GemHome(Modifier.padding(12.dp), {}, true) { opened = it }
                        "photos" -> ScreenshotGallery(games) {}
                        "editor" ->
                            Column(
                                Modifier.verticalScroll(rememberScrollState()),
                            ) { CoverEditor(games.first()) }
                        "shelf" ->
                            androidx.compose.foundation.lazy.LazyRow(Modifier.testTag("covers")) {
                                items(2000) { i ->
                                    val item = games[i % games.size].copy(id = i, cartridgeId = "fixture-$i")
                                    CartridgeFront(item, Modifier.width(120.dp))
                                }
                            }
                        else ->
                            CompositionLocalProvider(
                                LocalCoverPreview provides CoverPlacement(CoverMode.valueOf(page.value)),
                            ) {
                                Column {
                                    games.chunked(if (landscape)3 else 2).forEach { group ->
                                        Row {
                                            group.forEach {
                                                CartridgeFront(it, Modifier.width(if (landscape)145.dp else 185.dp))
                                            }
                                        }
                                    }
                                }
                            }
                    }
                }
            }
        }
        capture("gem-$layout")
        ui.onNodeWithText("GemFinder").performClick()
        ui.runOnIdle { assertEquals("For You", opened) }
        for (mode in listOf("ORIGINAL", "SMART", "ARTWORK", "COLOUR", "FILL", "photos")) {
            ui.runOnIdle { page.value = mode }
            ui.waitForIdle()
            if (mode == "photos") {
                ui.waitUntil(5000) {
                    ui.onAllNodes(androidx.compose.ui.test.hasText("Scene 5"))
                        .fetchSemanticsNodes().isNotEmpty()
                }
            }
            // Let asynchronous local file decodes reach the composition before taking the fixture.
            ui.mainClock.advanceTimeBy(500)
            capture("$mode-$layout")
        }
        ui.runOnIdle { page.value = "editor" }
        ui.onNodeWithText("CARTDECK Signature").performScrollTo().performClick()
        ui.onNodeWithText("Custom Position").performScrollTo().performClick()
        ui.onNodeWithText("Save framing").performScrollTo().performClick()
        val store = ui.activity.getSharedPreferences("cartridge-cover-placement", 0)
        val key = games.first().cartridgeId
        ui.runOnIdle { assertEquals(CoverMode.CUSTOM, CoverPlacement.read(store.getString(key, null)).mode) }
        ui.runOnIdle {
            assertTrue(CoverPlacement.read(store.getString(key, null)).signature)
            assertTrue(!CoverPlacement.read(store.getString(games[1].cartridgeId, null)).signature)
        }
        capture("editor-$layout")
        ui.onNodeWithText("Reset framing").performScrollTo().performClick()
        ui.onNodeWithText("Save framing").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(CoverMode.SMART, CoverPlacement.read(store.getString(key, null)).mode)
            assertTrue(CoverPlacement.read(store.getString(key, null)).signature)
            page.value = "shelf"
        }
        val start = System.nanoTime()
        for (index in listOf(250, 1000, 1999, 0)) {
            ui.onNodeWithTag("covers").performScrollToIndex(index)
            ui.waitForIdle()
        }
        println("Fixture lazy list navigation $layout ns=${System.nanoTime() - start}")
    }

    private fun capture(name: String) {
        ui.runOnIdle {
            val view = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val image = File("build/reports/product-screens", "perfsup-$name.png")
            image.parentFile?.mkdirs()
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
    }

    @Test fun framingOnlyForSingleUnambiguousFrames() {
        val old = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        old.eraseColor(Color.BLACK)
        val canvas = Canvas(old)
        val paint = Paint().apply { color = Color.BLUE }
        canvas.drawRect(20f, 90f, 340f, 330f, paint)
        val framed = requireNotNull(legacyFrame(old, "ps2"))
        assertEquals(320, framed.width)
        assertEquals(240, framed.height)
        assertEquals(720, old.height)
        assertTrue(legacyFrame(old, "nds") == null)
        canvas.drawRect(20f, 370f, 340f, 610f, paint)
        assertTrue(legacyFrame(old, null) == null)
        old.eraseColor(Color.BLACK)
        assertTrue(legacyFrame(old, null) == null)
        for (id in listOf("gba", "nds", "gbc", "3ds")) assertTrue(handheldCover(id))
        for (id in listOf("gc", "vita", "psp", "gg")) assertTrue(!handheldCover(id))
        old.eraseColor(Color.BLUE)
        canvas.drawRect(0f, 0f, 70f, 720f, Paint().apply { color = Color.WHITE })
        assertTrue(coverTones(old).all { it == androidx.compose.ui.graphics.Color.Blue })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-mdpi")
    fun websiteActions() {
        ui.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    GemWebsiteSearchScreen()
                }
            }
        }
        capture("web-after")
        ui.onNodeWithTag("websites_saved").assertIsDisplayed()
        ui.onNodeWithText("Add website").performClick()
        ui.onNodeWithText("Name").performTextInput("My site")
        ui.onNodeWithText("Website address").performTextInput("https://example.com")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("My site").assertIsDisplayed()
        ui.onNodeWithText("Curated homebrew").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Search games, mods or homebrew").performScrollTo().performTextInput("Puzzle")
        ui.onNodeWithTag("scope_SAVED").performClick()
        capture("website-query")
        ui.onNodeWithText("Search").performClick()
        val intent = org.robolectric.Shadows.shadowOf(ui.activity).nextStartedActivity
        check(intent.action == android.content.Intent.ACTION_VIEW)
        check(intent.data!!.getQueryParameter("q")!!.contains("site:example.com"))
        check(intent.data!!.getQueryParameter("q")!!.contains("Puzzle"))
    }
}
