package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFrontSpec
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeSpine
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeSpineSpec
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartridgeVisualPalette
import com.swordfish.lemuroid.lib.library.db.entity.Game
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
class FinishQa01CartridgeIntegrityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sampleGames() =
        listOf(
            Game(
                id = 1,
                fileName = "sonic-3.md",
                fileUri = "file:///roms/md/sonic-3.md",
                title = "Sonic the Hedgehog 3 & Knuckles",
                systemId = "md",
                developer = "SEGA",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "cart-md-sonic3",
            ),
            Game(
                id = 2,
                fileName = "emerald.gba",
                fileUri = "file:///roms/gba/emerald.gba",
                title = "Emerald Adventure Edition",
                systemId = "gba",
                developer = "Studio",
                coverFrontUrl = null,
                lastIndexedAt = 2L,
                cartridgeId = "cart-gba-emerald",
            ),
            Game(
                id = 3,
                fileName = "chrono.snes",
                fileUri = "file:///roms/snes/chrono.snes",
                title = "Chrono Trigger (USA)",
                systemId = "snes",
                developer = "Square",
                coverFrontUrl = null,
                lastIndexedAt = 3L,
                cartridgeId = "cart-snes-chrono",
            ),
        )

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
    fun canonicalGeometryZonesNeverOverlapOnFrontOrSpine() {
        // Front cartridge: bevel < header < divider < bezel (aperture inside) < infoPlate < shellBottom
        assertTrue(CartridgeFrontSpec.topBevel.bottom < CartridgeFrontSpec.headerBar.top)
        assertTrue(CartridgeFrontSpec.markBounds.top >= CartridgeFrontSpec.headerBar.top)
        assertTrue(CartridgeFrontSpec.markBounds.bottom <= CartridgeFrontSpec.headerBar.bottom)
        assertTrue(CartridgeFrontSpec.markBounds.right < CartridgeFrontSpec.wordmarkBounds.left)
        assertTrue(CartridgeFrontSpec.wordmarkBounds.right < CartridgeFrontSpec.hardwarePip.left)
        assertTrue(CartridgeFrontSpec.headerBar.bottom < CartridgeFrontSpec.HEADER_DIVIDER_Y)
        assertTrue(CartridgeFrontSpec.HEADER_DIVIDER_Y < CartridgeFrontSpec.bezelFrame.top)
        assertTrue(CartridgeFrontSpec.artworkAperture.left > CartridgeFrontSpec.bezelFrame.left)
        assertTrue(CartridgeFrontSpec.artworkAperture.right < CartridgeFrontSpec.bezelFrame.right)
        assertTrue(CartridgeFrontSpec.artworkAperture.top > CartridgeFrontSpec.bezelFrame.top)
        assertTrue(CartridgeFrontSpec.artworkAperture.bottom < CartridgeFrontSpec.bezelFrame.bottom)
        assertTrue(CartridgeFrontSpec.bezelFrame.bottom < CartridgeFrontSpec.infoPlate.top)
        assertTrue(CartridgeFrontSpec.infoPlate.bottom < CartridgeFrontSpec.shellBounds.bottom)
        assertFalse(CartridgeFrontSpec.bezelFrame.overlaps(CartridgeFrontSpec.infoPlate))

        // Spine cartridge: mark < divider < titleWindow < consoleBadge < gripPips < innerPanelBottom
        assertTrue(CartridgeSpineSpec.markBounds.top > CartridgeSpineSpec.innerPanel.top)
        assertTrue(CartridgeSpineSpec.markBounds.bottom < CartridgeSpineSpec.HEADER_DIVIDER_Y)
        assertTrue(CartridgeSpineSpec.HEADER_DIVIDER_Y < CartridgeSpineSpec.titleWindow.top)
        assertTrue(CartridgeSpineSpec.titleWindow.bottom < CartridgeSpineSpec.consoleBadge.top)
        assertTrue(CartridgeSpineSpec.consoleBadge.bottom < CartridgeSpineSpec.gripPips.top)
        assertTrue(CartridgeSpineSpec.gripPips.bottom < CartridgeSpineSpec.innerPanel.bottom)
        assertFalse(CartridgeSpineSpec.titleWindow.overlaps(CartridgeSpineSpec.consoleBadge))
    }

    @Test
    fun allTwelveFactoryEditionsAndFifteenDesignerCollectionsMeetContrastInvariants() {
        val context = compose.activity
        val factoryIds =
            listOf("original", "pink", "green") +
                CartdeckCuratedDesigns.quickFactoryDesigns.map { it.id }
        val designerIds = CartdeckCuratedDesigns.designerCollections.map { it.id }
        val allLooks =
            factoryIds.map { id ->
                if (id in listOf("original", "pink", "green")) {
                    id to ShelfAppearance(edition = id)
                } else {
                    id to CartdeckCuratedDesigns.apply(ShelfAppearance(), id)
                }
            } + designerIds.map { id -> id to CartdeckCuratedDesigns.apply(ShelfAppearance(), id) }

        assertTrue("Expected at least 12 factory editions", factoryIds.distinct().size >= 12)
        assertTrue("Expected at least 15 designer collections", designerIds.distinct().size >= 15)

        for ((id, appearance) in allLooks + ("high-contrast" to ShelfAppearance(highContrast = true))) {
            val tokens = context.resolveCartdeckEdition(cartdeckEditionPreset(appearance.edition))
            val palette = resolveCartridgeVisualPalette(appearance, tokens)
            val wordmarkContrast = colorContrast(palette.wordmarkInk, palette.shellFill)
            val titleContrast = colorContrast(palette.infoPlateTitleInk, palette.infoPlateBg)
            val badgeContrast = colorContrast(palette.consoleBadgeInk, palette.consoleBadgeBg)
            val spineTitleContrast = colorContrast(palette.spineTitleInk, palette.apertureGlass)
            val spineMarkContrast = colorContrast(palette.spineMarkTint, palette.spineInnerPanel)

            assertTrue("$id wordmark contrast $wordmarkContrast < 4.5", wordmarkContrast >= 4.5f)
            assertTrue("$id infoPlate title contrast $titleContrast < 4.5", titleContrast >= 4.5f)
            assertTrue("$id console badge contrast $badgeContrast < 4.5", badgeContrast >= 4.5f)
            assertTrue("$id spine title contrast $spineTitleContrast < 4.5", spineTitleContrast >= 4.5f)
            assertTrue("$id spine mark contrast $spineMarkContrast < 3.0", spineMarkContrast >= 3.0f)
        }
    }

    private fun renderShowcase(
        name: String,
        appearance: ShelfAppearance,
    ) {
        val games = sampleGames()
        compose.setContent {
            CartridgeLibraryTheme(appearance) {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    CartridgeFront(games[0])
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CartridgeSpine(games[0], onClick = {}, width = 76.dp, registerGeometry = false)
                        CartridgeSpine(games[1], onClick = {}, width = 76.dp, registerGeometry = false)
                        CartridgeSpine(games[2], onClick = {}, width = 76.dp, registerGeometry = false)
                    }
                }
            }
        }
        savePng(name)
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterVelocityCobalt() =
        renderShowcase("after-cart-velocity-cobalt", CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt"))

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterOriginal() = renderShowcase("after-cart-original", ShelfAppearance(edition = "original"))

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterThunder() =
        renderShowcase("after-cart-thunder", CartdeckCuratedDesigns.apply(ShelfAppearance(), "thunder"))

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterOrbitalVanguard() =
        renderShowcase(
            "after-cart-orbital-vanguard",
            CartdeckCuratedDesigns.apply(ShelfAppearance(), "orbital-vanguard"),
        )

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterRetroLight() =
        renderShowcase("after-cart-retro-1989", CartdeckCuratedDesigns.apply(ShelfAppearance(), "retro-1989"))

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun captureAfterEmberCarbonDark() =
        renderShowcase("after-cart-ember-carbon", CartdeckCuratedDesigns.apply(ShelfAppearance(), "ember-carbon"))
}
