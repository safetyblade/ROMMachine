package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class FinishQa01StudioUsabilityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun savePng(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        compose.runOnIdle {
            val bitmap =
                Bitmap.createBitmap(
                    view.width.coerceAtLeast(1),
                    view.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
            view.draw(Canvas(bitmap))
            val outDir = File("build/reports/finish-qa-01").apply { mkdirs() }
            File(outDir, "$name.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port")
    fun fullPreviewSeparatesOrientationControlsWithZeroVerticalLetterWrapping() {
        val velocity = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")
        compose.setContent {
            CustomisationStudioScreen(
                appearance = velocity,
                onDismiss = {},
                onSave = {},
                initialDestination = StudioDestination.FULL_PREVIEW,
            )
        }
        compose.waitForIdle()

        // Separate surface and orientation chips must render on a single line (never tall vertically wrapped pills).
        val portraitBounds = compose.onNodeWithText("Portrait").assertIsDisplayed().getUnclippedBoundsInRoot()
        val landscapeBounds = compose.onNodeWithText("Landscape").assertIsDisplayed().getUnclippedBoundsInRoot()
        val shelfBounds = compose.onNodeWithText("Shelf").assertIsDisplayed().getUnclippedBoundsInRoot()
        val handheldBounds = compose.onNodeWithText("Handheld").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Portrait chip wrapped vertically: ${portraitBounds.height}", portraitBounds.height.value < 56f)
        assertTrue("Landscape chip wrapped vertically: ${landscapeBounds.height}", landscapeBounds.height.value < 56f)
        assertTrue("Shelf chip wrapped vertically: ${shelfBounds.height}", shelfBounds.height.value < 56f)
        assertTrue("Handheld chip wrapped vertically: ${handheldBounds.height}", handheldBounds.height.value < 56f)
        // Orientation controls are on a separate row below surface selector chips.
        assertTrue(
            "Orientation row should sit cleanly below Surface selector row",
            portraitBounds.top > shelfBounds.bottom,
        )
        savePng("after-studio-full-preview-shelf-portrait")

        compose.onNodeWithText("Handheld").performClick()
        compose.waitForIdle()
        savePng("after-studio-full-preview-handheld-portrait")

        compose.onNodeWithText("Landscape").performClick()
        compose.waitForIdle()
        savePng("after-studio-full-preview-handheld-landscape")

        compose.onNodeWithText("Application").performClick()
        compose.waitForIdle()
        savePng("after-studio-full-preview-app-landscape")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun applyStaysInStudioUpdatesBaselineAndCancelDiscardsUnappliedDraft() {
        var dismissed = false
        val savedHistory = mutableListOf<ShelfAppearance>()
        val initial = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.SIGNATURE_ID)

        compose.setContent {
            CustomisationStudioScreen(
                appearance = initial,
                onDismiss = { dismissed = true },
                onSave = { savedHistory.add(it) },
                initialDestination = StudioDestination.HOME,
            )
        }
        compose.waitForIdle()

        // Enter Quick -> select Thunder (draft only, no save, no dismiss).
        compose.onAllNodesWithText("Quick")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Thunder").performClick()
        compose.waitForIdle()
        assertFalse("Selection must not dismiss Studio", dismissed)
        assertTrue("Selection must not persist until Apply", savedHistory.isEmpty())

        // Apply persists Thunder and REMAINS inside Studio.
        compose.onNodeWithText("Apply edition").performClick()
        compose.waitForIdle()
        assertEquals(1, savedHistory.size)
        assertEquals(CartdeckCuratedDesigns.THUNDER_ID, savedHistory.last().curatedDesignId)
        assertFalse("Apply must keep Studio open", dismissed)
        compose.onNodeWithText("Applied Thunder for Owner.").assertIsDisplayed()

        // Select Ocean as a new unapplied draft, inspect in Full Preview, then Return to editor.
        compose.onNodeWithText("Ocean").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("✓ Ocean").assertIsDisplayed()
        compose.onNodeWithText("Full preview").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Return to editor").assertIsDisplayed().performClick()
        compose.waitForIdle()
        // Draft Ocean is still active in Quick; Cancel discards unapplied Ocean back to applied Thunder.
        compose.onNodeWithText("✓ Ocean").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertFalse("Cancel on dirty draft discards changes without dismissing Studio", dismissed)
        compose.onNodeWithText("Unapplied changes discarded.").assertIsDisplayed()

        // Now clean -> Close exits Studio cleanly without losing the previously applied Thunder baseline.
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        assertTrue("Close on clean Studio must exit", dismissed)
        assertEquals(1, savedHistory.size)
        assertEquals(CartdeckCuratedDesigns.THUNDER_ID, savedHistory.last().curatedDesignId)
    }
}
