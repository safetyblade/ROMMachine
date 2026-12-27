package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.swordfish.lemuroid.app.shared.cartvault.ScreenshotLibrary
import com.swordfish.lemuroid.app.shared.cartvault.hasPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotGalleryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun blankFramesAreRejectedInBothOrientations() {
        for ((w, h) in listOf(360 to 640, 640 to 360)) {
            val frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            frame.eraseColor(Color.BLACK)
            assertTrue(!hasPicture(frame))
            frame.setPixel(w - 1, h - 1, Color.BLUE)
            assertTrue(hasPicture(frame))
            frame.recycle()
        }
    }

    @Test
    fun openPictureFromVaultAndReturnWithoutDeletingIt() {
        val library = ScreenshotLibrary.active(compose.activity)
        val frame = Bitmap.createBitmap(960, 544, Bitmap.Config.ARGB_8888)
        frame.eraseColor(Color.BLUE)
        val shot = library.save("VitaSnake", 1000) { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
        val decoded = BitmapFactory.decodeFile(shot.file.path)
        assertEquals(Color.BLUE, decoded.getPixel(400, 300))
        decoded.recycle()
        compose.setContent {
            CartvaultScreen(enabled = true, games = emptyList(), onOpenGuest = {}, onOpenShelf = {})
        }
        compose.onNodeWithText("Screenshots").performScrollTo().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("VitaSnake")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("VitaSnake").performClick()
        compose.onNodeWithText("Delete").assertIsDisplayed().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("‹ Back to CARTVAULT").performClick()
        compose.onNodeWithText("Game Library").assertIsDisplayed()
        assertTrue(shot.file.isFile)
    }
}
