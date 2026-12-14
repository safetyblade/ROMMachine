package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.product.LocalSafeSavePalette
import com.swordfish.lemuroid.app.mobile.feature.product.resolveSafeSavePalette
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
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

/**
 * Automated verification and product-screen capture for CUSTOM-05 (Customisation Studio CS-01..CS-10),
 * CUSTOM-05B (Expanded CARTY inside Studio), and cross-surface appearance consistency.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomisationStudioVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun studioHomeAndQuickThunderPreserveYellowHardwareWithDarkAppUi() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        val context = compose.activity
        val resolved =
            resolveCartdeckAppearance(
                thunder,
                context.resolveCartdeckEdition(cartdeckEditionPreset(thunder.edition)),
            )
        assertEquals(Color(0xFFFFDA24), resolved.tokens.chassis)
        val materials = shelfMaterials(thunder)
        val safeSave = resolveSafeSavePalette(thunder, materials)
        assertTrue(
            "Thunder app background must remain dark for legibility",
            safeSave.backdrop.luminance() < 0.12f,
        )

        var saved: ShelfAppearance? = null
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.defaultAppearance(),
                onDismiss = {},
                onSave = { saved = it },
                initialDestination = StudioDestination.HOME,
                playerName = "Owner",
                playerKind = ProfileKind.MANAGER,
                playerIdentity = CartProfileIdentity(),
            )
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Customisation Studio")[0].assertIsDisplayed()
        capture("studio-cs01-home").recycle()

        // Navigate to CS-02 Quick editions and pick Thunder
        compose.onAllNodesWithText("Quick")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Thunder").performClick()
        compose.waitForIdle()
        capture("studio-cs02-quick-thunder").recycle()

        // Apply changes and confirm Thunder persisted
        compose.onNodeWithText("Apply edition").performClick()
        compose.waitForIdle()
        assertEquals(CartdeckCuratedDesigns.THUNDER_ID, saved?.curatedDesignId)
    }

    @Test
    fun designerCollectionsCreatorCartyBannersAndAccessibilityRenderCleanly() {
        val currentDestination = androidx.compose.runtime.mutableStateOf(StudioDestination.DESIGNER)
        compose.setContent {
            androidx.compose.runtime.key(currentDestination.value) {
                CustomisationStudioScreen(
                    appearance = CartdeckCuratedDesigns.defaultAppearance(),
                    onDismiss = {},
                    onSave = {},
                    initialDestination = currentDestination.value,
                    playerName = "Alex",
                    playerKind = ProfileKind.STANDARD,
                    playerIdentity = CartProfileIdentity(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Designer collections").assertIsDisplayed()
        capture("studio-cs03-designer").recycle()

        // CS-05 Creator
        currentDestination.value = StudioDestination.CREATOR
        compose.waitForIdle()
        compose.onNodeWithText("Creator workshop").assertIsDisplayed()
        capture("studio-cs05-creator").recycle()

        // CS-07 My designs
        currentDestination.value = StudioDestination.MY_DESIGNS
        compose.waitForIdle()
        compose.onNodeWithText("My designs").assertIsDisplayed()
        capture("studio-cs07-my-designs").recycle()

        // CS-08 My CARTY
        currentDestination.value = StudioDestination.MY_CARTY
        compose.waitForIdle()
        compose.onNodeWithText("My CARTY").assertIsDisplayed()
        capture("studio-cs08-carty").recycle()

        // CS-09 Player banners
        currentDestination.value = StudioDestination.PLAYER_BANNERS
        compose.waitForIdle()
        compose.onNodeWithText("Player banners").assertIsDisplayed()
        capture("studio-cs09-banners").recycle()

        // CS-10 Accessibility
        currentDestination.value = StudioDestination.ACCESSIBILITY
        compose.waitForIdle()
        compose.onNodeWithText("Accessibility").assertIsDisplayed()
        capture("studio-cs10-accessibility").recycle()
    }

    @Test
    @Config(sdk = [28], application = Application::class, qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun compactLandscapeStudioKeepsActionsAndLivePreviewReachable() {
        var dismissed = false
        var saved: ShelfAppearance? = null
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.LIGHT_ID),
                onDismiss = { dismissed = true },
                onSave = { saved = it },
                initialDestination = StudioDestination.HOME,
                playerName = "Owner",
                playerKind = ProfileKind.MANAGER,
                playerIdentity = CartProfileIdentity(),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Apply").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        capture("studio-landscape").recycle()

        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertTrue(dismissed)
        assertEquals(null, saved)
    }

    @Test
    fun thunderAppearanceConsistencyAcrossLibraryAndSafeSaveSurfaces() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        var backgroundColor = Color.Unspecified
        var primaryColor = Color.Unspecified
        var safeSaveBackdrop = Color.Unspecified
        compose.setContent {
            CartridgeLibraryTheme(appearance = thunder) {
                backgroundColor = MaterialTheme.colorScheme.background
                primaryColor = MaterialTheme.colorScheme.primary
                CartdeckSafeSaveTheme {
                    val palette = LocalSafeSavePalette.current
                    safeSaveBackdrop = palette.backdrop
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = palette.backdrop,
                        contentColor = palette.creamInk,
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text("Appearance consistency · Thunder", style = MaterialTheme.typography.headlineSmall)
                            Text("Hardware shell #FFDA24 · Dark app UI #211E16")
                            CartdeckConsoleHardwarePreview(appearance = thunder, height = 220.dp)
                            PlayerBannerCard(
                                banner = CartdeckBannerCatalogue.byId("thunder-circuit"),
                                playerName = "Owner",
                                identity = CartProfileIdentity(),
                                subtitle = CartdeckCuratedDesigns.displayTitle(thunder),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(Color(0xFF211E16), backgroundColor)
        assertEquals(Color(0xFF211E16), safeSaveBackdrop)
        assertFalse("Primary accent must not revert to default purple", primaryColor == Color(0xFF6650A4))
        capture("appearance-consistency-thunder").recycle()
    }

    private fun capture(name: String): Bitmap {
        lateinit var captured: Bitmap
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue("DecorView must have non-zero size", view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val image = File("build/reports/product-screens", "$name.png")
            check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            captured = bitmap
        }
        return captured
    }
}
