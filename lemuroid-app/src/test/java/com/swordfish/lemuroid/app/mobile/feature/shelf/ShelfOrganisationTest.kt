package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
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
import com.swordfish.lemuroid.app.mobile.feature.main.CartridgeDetail
import com.swordfish.lemuroid.app.mobile.feature.main.FullCartridgeSetup
import com.swordfish.lemuroid.app.mobile.feature.main.MainGameContextActions
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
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
    private var previewGame by mutableStateOf<Game?>(null)
    private var directGame by mutableStateOf<Game?>(null)
    private var opened by mutableStateOf<ShelfSection?>(null)
    private var edit by mutableStateOf(false)
    private lateinit var input: androidx.compose.ui.input.InputModeManager
    private lateinit var dialogInput: androidx.compose.ui.input.InputModeManager
    private val undo = ArrayDeque<ShelfLayout>()

    private fun show() {
        ui.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            CartridgeLibraryTheme(layout.appearance) {
                opened?.let {
                        section ->
                    SectionEditor(section = section, onDismiss = { opened = null }, onEdit = { layout = it(layout) })
                }
                val close = {
                    previewGame = null
                    directGame = null
                }
                val actions: @androidx.compose.runtime.Composable (
                    Game,
                    () -> Unit,
                    String?,
                    (String) -> Unit,
                ) -> Unit = { record, exit, group, go ->
                    dialogInput = androidx.compose.ui.platform.LocalInputModeManager.current
                    MainGameContextActions(
                        record, group, go, exit, layout.sections, { _, section ->
                            layout = layout.moveCell(record.id.toString(), section)
                        }, false, {
                        }, { _, _ -> }, {
                        }, { _, _ -> }, {},
                        onShelfFlip = { layout = layout.flipCartridge(shelfGameKey(it.systemId, it.fileUri)) },
                    )
                }
                directGame?.let {
                    FullCartridgeSetup(
                        it,
                        close,
                        close,
                        { _, _ -> },
                        {},
                        null,
                        actions,
                    )
                }
                HomeScreen(
                    state = HomeViewModel.UIState(libraryGames = games, indexInProgress = false),
                    onGameClicked = {
                        check(!edit)
                        previewGame = it
                    },
                    onGameLongClick = {
                        check(!edit)
                        directGame = it
                    }, onOpenCoreSelection = {},
                    onEnableNotificationsClicked = {}, onEnableMicrophoneClicked = {}, onSetDirectoryClicked = {},
                    onSectionEdit = { opened = it },
                    shelfLayout = layout, arrange = edit, onToggleArrangeShelf = { edit = !edit },
                    onEdit = {
                        undo.addLast(layout)
                        layout = it(layout)
                    },
                )
                previewGame?.let {
                    CartridgeDetail(
                        it,
                        close,
                        { error("unexpected launch") },
                        { _, _ -> },
                        {},
                        extras = actions,
                    )
                }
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

    @Test fun independentBannersInNormalBrowsing() {
        show()
        ui.runOnIdle {
            layout =
                layout.copy(
                    sections =
                        layout.sections.mapIndexed {
                                i,
                                it,
                            ->
                            it.copy(banner = SectionDesigns.styles.values.elementAt(i))
                        },
                )
        }
        ui.onNodeWithText("★  Arcade").assertIsDisplayed()
        capture("custom-arcade")
        ui.onNodeWithText("◆  Racing").performClick()
        ui.onNodeWithText("◆  Racing").assertIsDisplayed()
        capture("custom-racing")
        ui.onNodeWithText("Manage Shelf").performClick()
        ui.onNodeWithText("Section Appearance").assertIsDisplayed()
    }

    @Test fun illustratedTabs() {
        show()
        val painted =
            layout.copy(
                sections =
                    layout.sections.mapIndexed {
                            i,
                            item,
                        ->
                        item.copy(banner = Studio06.sections[i].third)
                    },
            )
        ui.runOnIdle { layout = decode(encode(painted)) }
        ui.onNodeWithText("Arcade").assertIsDisplayed()
        capture("illustrated-tabs")
        ui.onNodeWithText("Racing").performClick()
        ui.onNodeWithText("Racing").assertIsDisplayed()
    }

    @Test fun nameplates() {
        val painted =
            layout.copy(
                sections =
                    layout.sections.mapIndexed {
                            i,
                            item,
                        ->
                        item.copy(banner = Studio06.sections[i].third)
                    },
            )
        ui.setContent { CartridgeLibraryTheme { ShelfBoard(painted, games, {}, {}) } }
        ui.waitForIdle()
        capture("nameplates")
    }

    @Test fun incomingDesignNeedsExplicitSave() {
        val uri = android.net.Uri.parse("content://designs/test.cartdeckdesign")
        val bytes = DesignPackage.write(PortableDesign("Demo", ShelfAppearance(), CartProfileIdentity()))
        org.robolectric.Shadows.shadowOf(ui.activity.contentResolver).registerInputStream(uri, bytes.inputStream())
        var incoming by mutableStateOf<android.net.Uri?>(uri)
        var added by mutableStateOf<NamedAppearance?>(null)
        val before = ShelfAppearance().saveNewProfile("Original")
        var stored = before
        ui.setContent {
            CartridgeLibraryTheme {
                DesignTransfer(
                    DesignExchange(incoming, { incoming = null }, emptyList(), { saved ->
                        stored = stored.copy(profiles = stored.profiles + saved)
                    }),
                    before,
                    CartProfileIdentity(),
                ) { added = it }
            }
        }
        ui.waitUntil(10000) { ui.onAllNodesWithText("Save new design").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Demo").assertIsDisplayed()
        assertEquals(before, stored)
        ui.onNodeWithText("Save new design").performSemanticsAction(SemanticsActions.OnClick)
        ui.waitUntil(10000) { added != null }
        assertEquals("Demo", added!!.name)
        assertEquals(before.copy(profiles = before.profiles + added!!), stored)
    }

    @Test fun twoRoutesToSetup() {
        show()
        game(2).performClick()
        ui.onNodeWithText("Full Setup").assertIsDisplayed().performClick()
        ui.onNodeWithText("Flip cartridge").assertIsDisplayed()
        ui.onNodeWithText("Close Setup").performSemanticsAction(SemanticsActions.OnClick)
        ui.onNodeWithText("Open").assertIsDisplayed()
        ui.runOnIdle { previewGame = null }
        game(2).performTouchInput { longClick() }
        ui.onNodeWithText("Open").assertDoesNotExist()
        ui.onNodeWithText("Move to section").assertIsDisplayed()
        ui.runOnIdle { dialogInput.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        val flip = ui.onNodeWithText("Flip cartridge")
        val move = ui.onNodeWithText("Move to section")
        move.performSemanticsAction(SemanticsActions.RequestFocus)
        move.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        flip.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        ui.onNodeWithText("Full Setup").assertIsDisplayed()
        val controls = ui.onNodeWithTag("cartridge_setup_section_Controls")
        controls.performSemanticsAction(SemanticsActions.RequestFocus)
        controls.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        val physical = ui.onNodeWithText("Physical controller · Map and test")
        physical.performSemanticsAction(SemanticsActions.RequestFocus)
        physical.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        ui.onNodeWithText("Open controller mapper").assertExists()
        ui.onNodeWithText("Back to Setup").performKeyInput { pressKey(Key.ButtonB) }
        controls.assertIsFocused()
        ui.onNodeWithText("Close Setup").performSemanticsAction(SemanticsActions.OnClick)
        game(2, "front").assertIsDisplayed()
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

    @Test fun banner() {
        show()
        ui.runOnIdle { edit = true }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false

        fun advance() {
            repeat(20) {
                ui.mainClock.advanceTimeBy(32)
                org.robolectric.Shadows.shadowOf(
                    android.os.Looper.getMainLooper(),
                ).idleFor(java.time.Duration.ofMillis(32))
            }
        }

        fun viewRoot(v: View): ViewRootForTest? {
            if (v is ViewRootForTest) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) viewRoot(v.getChildAt(i))?.let { return it }
            return null
        }

        fun nodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { nodes(it) }

        fun tap(label: String) {
            advance()
            ui.runOnUiThread {
                val decor =
                    if (opened == null) {
                        ui.activity.window.decorView
                    } else {
                        org.robolectric.shadows.ShadowDialog.getLatestDialog()!!.window!!.decorView
                    }
                val all = nodes(viewRoot(decor)!!.semanticsOwner.rootSemanticsNode)
                val buttons = all.filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                val btn =
                    buttons.firstOrNull {
                        it.config.getOrNull(SemanticsProperties.Text)?.any {
                                t ->
                            t.text == label
                        } == true
                    } ?: error("missing $label in " + buttons.map { it.config.getOrNull(SemanticsProperties.Text) })
                assertTrue(btn.config[SemanticsActions.OnClick].action!!.invoke())
            }
            advance()
        }
        tap("Edit section")
        tap("Appearance")
        tap("Show banner")
        advance()
        ui.runOnUiThread {
            val view = org.robolectric.shadows.ShadowDialog.getLatestDialog()!!.window!!.decorView
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val target = File("build/reports/shelf-edit/appearance.png")
            target.parentFile!!.mkdirs()
            target.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
        }
        tap("♥")
        tap("Pine")
        tap("Use taller banner")
        ui.runOnUiThread {
            val v = org.robolectric.shadows.ShadowDialog.getLatestDialog()!!.window!!.decorView
            val bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bitmap))
            val file = File("build/reports/shelf-edit/banner-editor.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        tap("Save")
        assertEquals("♥", layout.sections[1].banner!!.icon)
        assertEquals("Pine", layout.sections[1].banner!!.accent)
        assertEquals(false, layout.sections[1].banner!!.compact)
        tap("Edit section")
        tap("Appearance")
        tap("Disable banner")
        tap("Save")
        assertEquals(false, layout.sections[1].banner!!.enabled)
        tap("Edit section")
        tap("Appearance")
        tap("Reset banner")
        tap("Save")
        assertEquals(start, layout)
        ui.mainClock.autoAdvance = true
    }
}
