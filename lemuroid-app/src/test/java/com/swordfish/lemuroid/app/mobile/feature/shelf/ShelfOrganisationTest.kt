package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import com.swordfish.lemuroid.app.mobile.feature.home.HomeScreen
import com.swordfish.lemuroid.app.mobile.feature.home.HomeViewModel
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
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h852dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class ShelfOrganisationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val games =
        (1..30).map {
            Game(
                id = it,
                fileName = "Game$it.gb", fileUri = "content://fixture/$it",
                title = "Game $it", systemId = "gb",
                developer = null, coverFrontUrl = null, lastIndexedAt = 1, cartridgeId = "test$it",
            )
        }
    private val cells =
        games.map {
            ShelfCell(
                it.id.toString(),
                shelfGameKey(it.systemId, it.fileUri),
                it.title,
                facing = if (it.id % 4 == 0)CartridgeFacing.FRONT else CartridgeFacing.SPINE,
            )
        }
    private val start =
        ShelfLayout(
            appearance = ShelfAppearance(reducedMotion = true),
            sections =
                listOf(
                    ShelfSection(ShelfLayout.UNSORTED, "Unsorted", cells.take(1)),
                    ShelfSection("arcade", "Arcade", cells.drop(1)),
                    ShelfSection("racing", "Racing"),
                ),
        )
    private var layout by mutableStateOf(start)
    private var edit by mutableStateOf(false)
    private lateinit var input: androidx.compose.ui.input.InputModeManager
    private val undo = ArrayDeque<ShelfLayout>()

    private fun show() {
        ui.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            CartridgeLibraryTheme(layout.appearance) {
                HomeScreen(
                    state = HomeViewModel.UIState(libraryGames = games, indexInProgress = false),
                    onGameClicked = { error("unexpected launch") }, onGameLongClick = {}, onOpenCoreSelection = {},
                    onEnableNotificationsClicked = {}, onEnableMicrophoneClicked = {}, onSetDirectoryClicked = {},
                    shelfLayout = layout, arrange = edit, onToggleArrangeShelf = { edit = !edit },
                    onEdit = {
                        undo.addLast(layout)
                        layout = it(layout)
                    },
                )
            }
        }
        ui.onNodeWithText("Arcade").performClick()
        ui.waitForIdle()
    }

    private fun game(
        n: Int,
        side: String = "spine",
    ) = ui.onNodeWithContentDescription("Game $n, GB, $side facing")

    private fun capture(name: String) {
        ui.waitForIdle()
        ui.runOnIdle {
            val v = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bitmap))
            val file = File("build/reports/shelf-edit/$name.png")
            file.parentFile.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun touch() {
        show()
        capture("browse")
        ui.onNodeWithText("Manage Shelf").performClick()
        ui.onNodeWithText("Arrange Shelf").performClick()
        capture("edit")
        game(2).assertIsDisplayed().performClick()
        capture("selected")
        ui.onNodeWithText("Show front").performClick()
        game(2, "front").assertIsDisplayed()
        capture("flipped")
        val from = game(2, "front")
        val delta =
            ui.onNodeWithText("Racing").fetchSemanticsNode().boundsInRoot.center -
                from.fetchSemanticsNode().boundsInRoot.center
        from.performTouchInput { swipe(center, center + delta, 350) }
        capture("moved")
        ui.runOnIdle {
            assertEquals("2", layout.sections.last().cells.single().id)
            assertEquals(cells.size, layout.sections.flatMap { it.cells }.distinctBy { it.id }.size)
            layout = undo.removeLast()
        }
        ui.onNodeWithText("Arcade").performClick()
        game(2, "front").assertIsDisplayed()
    }

    private fun key(code: Int) {
        ui.onRoot().performKeyInput { pressKey(Key(code)) }
        ui.waitForIdle()
    }

    @Test fun controller() {
        show()
        ui.runOnIdle { edit = true }
        ui.runOnIdle { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        game(2).performSemanticsAction(SemanticsActions.RequestFocus)
        game(2).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        ui.onNodeWithText("Place at end").assertIsDisplayed()
        capture("pickup")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        game(3).assertIsFocused()
        capture("proposal")
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.runOnIdle { assertEquals(start, layout) }
        game(2).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        capture("placed")
        ui.runOnIdle { assertEquals("2", layout.sections[1].cells[1].id) }
        game(2).assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_X)
        game(2, "front").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        key(KeyEvent.KEYCODE_BUTTON_R1)
        ui.onNodeWithText("Place at end").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        game(2, "front").assertIsFocused()
        ui.runOnIdle { assertEquals("2", layout.sections.last().cells.single().id) }
    }

    @Test
    @Config(qualifiers = "w780dp-h390dp-land-mdpi")
    fun landscape() {
        show()
        ui.runOnIdle { edit = true }
        capture("wide")
        ui.runOnIdle {
            val banner = ShelfBanner(icon = "★", accent = "Ocean")
            layout = layout.copy(sections = layout.sections.map { it.copy(banner = banner) })
        }
        capture("banner")
        ui.onNodeWithText("★  Arcade").assertIsDisplayed()
    }

    @Test fun previousScrollAndInvalidDrops() {
        show()
        val list = ui.onNodeWithTag("cartdeck_shelf_vertical_list")
        list.performScrollToIndex(4)
        val before = game(12, "front").fetchSemanticsNode().boundsInRoot.top
        ui.runOnIdle { edit = true }
        val target = game(12, "front")
        val offset = target.fetchSemanticsNode().boundsInRoot.top - before
        assertTrue(offset in -1f..60f)
        target.performTouchInput { swipe(center, center.copy(x = -900f), 300) }
        ui.runOnIdle { assertEquals(start, layout) }
    }

    @Test fun edgeDragRecyclesTheSourceRow() {
        show()
        ui.runOnIdle { edit = true }
        val list = ui.onNodeWithTag("cartdeck_shelf_vertical_list")
        val bounds = list.fetchSemanticsNode().boundsInRoot
        val from = game(2).fetchSemanticsNode().boundsInRoot.center - bounds.topLeft
        ui.mainClock.autoAdvance = false
        list.performTouchInput {
            down(from)
            moveTo(from.copy(y = bounds.height - 6f))
        }
        ui.mainClock.advanceTimeBy(1800)
        list.performTouchInput { up() }
        ui.mainClock.autoAdvance = true
        ui.waitForIdle()
        ui.runOnIdle {
            assertTrue(layout.sections[1].cells.indexOfFirst { it.id == "2" } > 5)
            assertEquals(cells.toSet(), layout.sections.flatMap { it.cells }.toSet())
        }
        capture("edge")
    }
}
