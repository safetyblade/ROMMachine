package com.swordfish.lemuroid.app.shared.support

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.product.LocalSafeSavePalette
import com.swordfish.lemuroid.app.mobile.feature.product.canonicalPurpleGoldCreamPalette
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Assignment 6 & 7 visual compliance verification:
 * Ensures Support surfaces and Compose wrappers replace legacy hot pink (#FF4FA3) and
 * electric turquoise (#19F5DA) with CARTDECK's canonical amethyst/gold/cream palette under
 * default SIGNATURE appearance, and adapt cleanly to alternate saved themes such as Light.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h852dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SupportVisualComplianceVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun supportLandingRendersCanonicalAmethystGoldCreamUnderSignatureWithZeroLegacyPinkOrTurquoise() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            ShelfStore(app).update {
                it.copy(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.ARCANA_GILDED_ID))
            }
        }

        val controller = Robolectric.buildActivity(SupportActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val texts = collectText(root)
        assertTrue("Expected Support header", texts.any { it.contains("Support") })
        assertTrue(
            "Expected Report an application problem CTA",
            texts.any { it.contains("Report an application problem") },
        )
        assertTrue("Expected Contact section", texts.any { it == "Contact" })
        assertTrue("Expected Privacy section", texts.any { it == "Privacy" })

        val bitmap = captureView(root, "support-landing-signature")
        val canonicalBackdrop = canonicalPurpleGoldCreamPalette().backdrop.toArgb()
        assertEquals("Expected canonical amethyst backdrop", canonicalBackdrop, bitmap.getPixel(0, 0))
        assertZeroLegacyTurquoiseOrHotPink(bitmap, "support-landing-signature")
        controller.destroy()
    }

    @Test
    fun supportLandingRespectsSavedLightThemeWithZeroLegacyPinkOrTurquoise() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val lightAppearance =
            CartdeckCuratedDesigns.apply(
                ShelfAppearance(),
                CartdeckCuratedDesigns.LIGHT_ID,
            )
        runBlocking {
            ShelfStore(app).update { it.copy(appearance = lightAppearance) }
        }

        val controller = Robolectric.buildActivity(SupportActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val palette = SupportDesign.paletteFor(activity)
        assertTrue("Expected SupportPalette to report light theme", palette.isLight)

        val bitmap = captureView(root, "support-landing-light")
        val backdropPixel = bitmap.getPixel(0, 0)
        assertTrue(
            "Expected light warm backdrop luminance > 180, got RGB(${Color.red(
                backdropPixel,
            )}, ${Color.green(backdropPixel)}, ${Color.blue(backdropPixel)})",
            Color.red(backdropPixel) > 180 && Color.green(backdropPixel) > 180 && Color.blue(backdropPixel) > 170,
        )
        assertZeroLegacyTurquoiseOrHotPink(bitmap, "support-landing-light")
        controller.destroy()
    }

    @Test
    fun supportComposeSignatureHeaderRendersCanonicalPaletteWithZeroLegacyPinkOrTurquoise() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            ShelfStore(app).update {
                it.copy(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.ARCANA_GILDED_ID))
            }
        }
        val canonicalBackdrop = canonicalPurpleGoldCreamPalette().backdrop.toArgb()

        compose.setContent {
            SupportSignature {
                val palette = LocalSafeSavePalette.current
                Surface(modifier = Modifier.fillMaxSize(), color = palette.backdrop) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SupportSignatureHeader(
                            title = "Support Diagnostics",
                            detail = "Canonical CARTDECK visual language without legacy pink or turquoise.",
                        )
                        Button(onClick = {}) {
                            Text("Review diagnostic package")
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("Support Diagnostics").assertIsDisplayed()
        compose.onNodeWithText("Review diagnostic package").assertIsDisplayed()

        lateinit var bitmap: Bitmap
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val captured = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(captured))
            savePng(captured, "support-compose-signature")
            assertEquals("Unexpected backdrop pixel", canonicalBackdrop, captured.getPixel(0, 0))
            bitmap = captured
        }
        assertZeroLegacyTurquoiseOrHotPink(bitmap, "support-compose-signature")
    }

    @Test
    @Config(sdk = [34])
    fun supportHelpCentreSearchCategoriesAndSystemBarInsetsWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            ShelfStore(app).update {
                it.copy(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.ARCANA_GILDED_ID))
            }
        }
        val controller = Robolectric.buildActivity(SupportActivity::class.java).setup()
        val activity = controller.get()
        val homeRoot = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

        // Verify system-bar + IME inset listener adds top status-bar & bottom IME padding
        val topBefore = homeRoot.paddingTop
        val bottomBefore = homeRoot.paddingBottom
        val fakeInsets =
            androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars(),
                    androidx.core.graphics.Insets.of(0, 72, 0, 0),
                )
                .setInsets(
                    androidx.core.view.WindowInsetsCompat.Type.ime(),
                    androidx.core.graphics.Insets.of(0, 0, 0, 420),
                )
                .build()
        androidx.core.view.ViewCompat.dispatchApplyWindowInsets(homeRoot, fakeInsets)
        assertTrue(
            "Expected top status-bar inset to prevent header overlap (before=$topBefore, after=${homeRoot.paddingTop})",
            homeRoot.paddingTop >= topBefore + 72,
        )
        assertTrue(
            "Expected bottom IME inset to keep forms scrollable above keyboard " +
                "(before=$bottomBefore, after=${homeRoot.paddingBottom})",
            homeRoot.paddingBottom >= bottomBefore + 420,
        )

        // Open Help Centre & FAQ from Support home
        val helpBtn = findButtonWithText(homeRoot, "Browse Help Centre & FAQ")
        assertTrue("Expected Browse Help Centre & FAQ button on Support home", helpBtn != null)
        helpBtn!!.performClick()

        val faqRoot = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val faqTexts = collectText(faqRoot)
        assertTrue("Expected Help Centre & FAQ title", faqTexts.any { it.contains("Help Centre & FAQ") })
        assertTrue("Expected Saves & SafeSave category", faqTexts.any { it.contains("Saves & SafeSave") })
        assertTrue("Expected Profiles & JUNIOR category", faqTexts.any { it.contains("Profiles & JUNIOR") })

        val faqBitmap = captureView(faqRoot, "support-help-centre")
        assertZeroLegacyTurquoiseOrHotPink(faqBitmap, "support-help-centre")

        // Search filter narrows down to matching SmartVisual article
        val searchBox = findEditText(faqRoot)
        assertTrue("Expected searchable EditText inside Help Centre", searchBox != null)
        searchBox!!.setText("SmartVisual")
        val filteredTexts = collectText(faqRoot)
        assertTrue(
            "Expected SmartVisual FAQ article after searching",
            filteredTexts.any { it.contains("SmartVisual", ignoreCase = true) },
        )
        assertTrue(
            "Unrelated BIOS question should be filtered out when searching SmartVisual",
            filteredTexts.none { it.contains("BIOS files belong") },
        )
        controller.destroy()
    }

    private fun findButtonWithText(
        view: View,
        text: String,
    ): android.widget.Button? {
        if (view is android.widget.Button && view.text?.toString() == text) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findButtonWithText(view.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    private fun findEditText(view: View): android.widget.EditText? {
        if (view is android.widget.EditText) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findEditText(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun captureView(
        view: View,
        name: String,
    ): Bitmap {
        val width = 393
        val height = 852
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        savePng(bitmap, name)
        return bitmap
    }

    private fun savePng(
        bitmap: Bitmap,
        name: String,
    ) {
        val image = File("build/reports/product-screens", "$name.png")
        check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun collectText(view: View): List<String> {
        val out = mutableListOf<String>()
        if (view is TextView && !view.text.isNullOrBlank()) {
            out += view.text.toString()
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                out += collectText(view.getChildAt(i))
            }
        }
        return out
    }

    private fun assertZeroLegacyTurquoiseOrHotPink(
        bitmap: Bitmap,
        label: String,
    ) {
        var turquoisePixels = 0
        var hotPinkPixels = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                if (r < 80 && g > 190 && b > 180) turquoisePixels++
                if (r > 210 && g < 110 && b > 120) hotPinkPixels++
            }
        }
        assertEquals("$label rendered $turquoisePixels forbidden electric turquoise pixels!", 0, turquoisePixels)
        assertEquals("$label rendered $hotPinkPixels forbidden hot pink pixels!", 0, hotPinkPixels)
    }
}
