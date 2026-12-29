package com.swordfish.lemuroid.app.mobile.feature.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfCell
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfSection
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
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
class FinishQa01CompactShelfTest {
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
    @Config(qualifiers = "w393dp-h852dp-port")
    fun compactActionBarReplacesLegacyControlsAndOpensManageShelfMenu() {
        val velocity = CartdeckCuratedDesigns.apply(ShelfAppearance(), "velocity-cobalt")
        val games = sampleGames()
        val layout =
            ShelfLayout(
                appearance = velocity,
                sections =
                    listOf(
                        ShelfSection(
                            "s1",
                            "Action",
                            games.take(
                                2,
                            ).map { ShelfCell(gameKey = shelfGameKey(it.systemId, it.fileUri), titleHint = it.title) },
                        ),
                        ShelfSection(
                            "s2",
                            "RPGs",
                            games.drop(
                                2,
                            ).map { ShelfCell(gameKey = shelfGameKey(it.systemId, it.fileUri), titleHint = it.title) },
                        ),
                    ),
            )
        var added = 0
        var continued: Game? = null
        var arranged = 0
        var refreshed = 0
        var studioOpened = 0
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                HomeScreen(
                    state =
                        HomeViewModel.UIState(
                            libraryGames = games,
                            recentGames = listOf(games[0]),
                            indexInProgress = false,
                        ),
                    onGameClicked = { continued = it },
                    onGameLongClick = {},
                    onOpenCoreSelection = {},
                    onEnableNotificationsClicked = {},
                    onEnableMicrophoneClicked = {},
                    onSetDirectoryClicked = { added++ },
                    shelfLayout = layout,
                    onToggleArrangeShelf = { arranged++ },
                    onRefreshLibrary = { refreshed++ },
                    onCustomisationStudio = { studioOpened++ },
                )
            }
        }
        compose.waitForIdle()

        // Legacy floating button & redundant labels are gone.
        compose.onNodeWithText("Filters").assertDoesNotExist()
        compose.onNodeWithText("Shelf tools").assertDoesNotExist()
        compose.onNodeWithText("Add Cartridges").assertDoesNotExist()

        // Four compact actions sit immediately below the Shelf categories row.
        val categoryBounds = compose.onNodeWithText("Action").assertIsDisplayed().getUnclippedBoundsInRoot()
        val addBounds = compose.onNodeWithText("Add").assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithText("Continue").assertIsDisplayed()
        compose.onNodeWithText("Filter").assertIsDisplayed()
        compose.onNodeWithText("Manage Shelf").assertIsDisplayed()
        assertTrue("Compact action bar should sit below Shelf categories", addBounds.top >= categoryBounds.bottom)
        savePng("after-shelf-compact-portrait")

        compose.onNodeWithText("Add").performClick()
        assertEquals(1, added)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(games[0], continued)

        compose.onNodeWithText("Manage Shelf").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Arrange Shelf").assertExists()
        compose.onNodeWithText("Refresh Library").assertExists()
        compose.onNodeWithText("Customisation Studio").assertExists().performClick()
        assertEquals(1, studioOpened)
        compose.onNodeWithText("Manage Shelf").performClick()
        compose.onNodeWithText("Arrange Shelf").performClick()
        assertEquals(1, arranged)
        compose.onNodeWithText("Manage Shelf").performClick()
        compose.onNodeWithText("Refresh Library").performClick()
        assertEquals(1, refreshed)
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land")
    fun compactActionBarStaysAccessibleInCompactLandscape() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        val games = sampleGames()
        val layout =
            ShelfLayout(
                appearance = thunder,
                sections =
                    listOf(
                        ShelfSection(
                            "s1",
                            "Action",
                            games.map {
                                ShelfCell(
                                    gameKey = shelfGameKey(it.systemId, it.fileUri),
                                    titleHint = it.title,
                                )
                            },
                        ),
                        ShelfSection("s2", "RPGs", emptyList()),
                    ),
            )
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                HomeScreen(
                    state =
                        HomeViewModel.UIState(
                            libraryGames = games,
                            recentGames = listOf(games[0]),
                            indexInProgress = false,
                        ),
                    onGameClicked = {},
                    onGameLongClick = {},
                    onOpenCoreSelection = {},
                    onEnableNotificationsClicked = {},
                    onEnableMicrophoneClicked = {},
                    onSetDirectoryClicked = {},
                    shelfLayout = layout,
                )
            }
        }
        compose.waitForIdle()
        // QA03-J2: landscape uses compact floating Filter + expandable Manage Shelf pill so a full cartridge row fits
        compose.onNodeWithText("Filter").assertIsDisplayed()
        compose.onNodeWithText("Manage Shelf").assertIsDisplayed()
        val firstCardBounds =
            compose.onNodeWithText("Sonic the Hedgehog 3 & Knuckles", substring = true)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        assertTrue(
            "Complete first cartridge row should remain visible inside 360dp landscape viewport",
            firstCardBounds.bottom.value <= 360f,
        )
        savePng("after-shelf-compact-landscape")
        compose.onNodeWithContentDescription("Continue · Sonic the Hedgehog 3 & Knuckles").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add Cartridges").assertIsDisplayed()
        compose.onNodeWithText("Manage Shelf").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Shelf appearance").assertDoesNotExist()
        compose.onNodeWithText("Section Appearance").assertDoesNotExist()
        compose.onNodeWithText("Arrange Shelf").assertExists()
        compose.onNodeWithText("Refresh Library").assertExists()
        compose.onNodeWithText("Customisation Studio").assertExists()
    }
}
