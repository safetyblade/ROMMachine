package com.swordfish.lemuroid.app.shared.profile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniatureCartComponentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val directory = File("build/reports/product-screens").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    @Test
    fun optionsModifyOnlyTheirOwnLayer() {
        val initial = JuniorCartPreset.TREASURE.identity
        CartBuilderCategory.values().forEach { category ->
            val options = cartOptions(category, initial)
            assertEquals(1, options.count { it.identity == initial })
            assertEquals(options.size, options.map { it.identity }.distinct().size)
            options.forEach { option ->
                val changed = option.identity
                val restored =
                    when (category) {
                        CartBuilderCategory.BODY -> changed.copy(body = initial.body)
                        CartBuilderCategory.EXPRESSION -> changed.copy(expression = initial.expression)
                        CartBuilderCategory.COLOURS -> changed.copy(colours = initial.colours)
                        CartBuilderCategory.ACCESSORIES -> changed.copy(accessory = initial.accessory)
                        CartBuilderCategory.DECALS -> changed.copy(decal = initial.decal)
                        CartBuilderCategory.BACKGROUND -> changed.copy(background = initial.background)
                    }
                assertEquals(initial, restored)
            }
        }
        assertEquals(24, JuniorCartPreset.values().map { it.identity }.distinct().size)
        assertEquals(37, StandardCartPreset.values().size)
        assertEquals(46, CartIllustratedIcon.values().size)
        assertEquals(listOf(19, 21, 42, 42, 46, 34), CartBuilderCategory.values().map { cartOptions(it, initial).size })
        assertEquals(
            140,
            CartyExpansionVectors.bodies.size +
                CartyExpansionVectors.expressions.size +
                CartyExpansionVectors.accessories.size +
                CartyExpansionVectors.decals.size +
                CartyExpansionVectors.backgrounds.size +
                CartyExpansionVectors.icons.size,
        )
        assertEquals(0xFFFFDA24L, CartColourway.THUNDER.shell)
        val mixed =
            CartProfileIdentity(
                MiniatureCartIdentity(
                    body = CartBody.RANGER,
                    expression = CartExpression.HAPPY,
                    colours = CartColourway.THUNDER,
                    accessory = CartAccessory.ORBIT_RING,
                    decal = CartDecal.LIGHTNING,
                    background = CartBackground.CIRCUIT_GRID,
                ),
            )
        assertEquals(mixed, CartProfileIdentity.decode(mixed.encode()))
        assertEquals(MiniatureCartIdentity.randomise(Random(4)), MiniatureCartIdentity.randomise(Random(4)))
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun bodySelectionUpdatesLiveComposition() {
        var delivered = MiniatureCartIdentity()
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    var current by remember { mutableStateOf(delivered) }
                    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                        Text("Product Lab — identity components")
                        CartBuilderPreview(current)
                        CartOptionPicker(CartBuilderCategory.BODY, current, {
                            current = it
                            delivered = it
                        })
                    }
                }
            }
        }
        compose.onNodeWithText("Pocket").assertIsSelected()
        compose.onNodeWithText("Shield").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(MiniatureCartIdentity(body = CartBody.SHIELD), delivered) }
        capture("d01-components-portrait")
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun colourwayPickerWithSideBySidePreview() {
        var delivered = MiniatureCartIdentity()
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    var current by remember { mutableStateOf(delivered) }
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CartBuilderPreview(current, Modifier.weight(1f))
                        ColourwayPicker(
                            current,
                            {
                                current = it
                                delivered = it
                            },
                            Modifier.weight(2f).verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Ocean").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(CartColourway.OCEAN, delivered.colours) }
        capture("d01-components-landscape")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun juniorPresetSelectionAndProfileIdentity() {
        var delivered = JuniorCartPreset.DINO
        var opens = 0
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    var current by remember { mutableStateOf(delivered) }
                    Column(
                        Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ActivePlayerIdentityPill("Demo player", CartProfileIdentity(current.identity), { opens++ })
                        ProfileIdentityCard(
                            "Demo Owner",
                            ProfileKind.MANAGER,
                            true,
                            current.identity,
                            true,
                            {},
                            Modifier.fillMaxWidth(),
                        )
                        Column(
                            Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            JuniorCartPreset.values().toList().chunked(2).forEach { presets ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    presets.forEach { preset ->
                                        QuickPickPresetCard(
                                            preset,
                                            current == preset,
                                            {
                                                current = preset
                                                delivered = preset
                                            },
                                            Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Demo player").performClick()
        compose.onNodeWithText("Owner · Manager").assertIsDisplayed()
        compose.onNodeWithText("Rocket CARTY").performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(1, opens)
            assertEquals(JuniorCartPreset.ROCKET, delivered)
        }
        capture("d01-components-junior-presets")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w852dp-h393dp-land")
    fun directionalFocusAndCentreActivationSelectCartBody() {
        val controllerInput =
            object : InputModeManager {
                override val inputMode = InputMode.Keyboard

                override fun requestInputMode(inputMode: InputMode): Boolean = inputMode == this.inputMode
            }
        var delivered = MiniatureCartIdentity()
        var activations = 0
        compose.setContent {
            CompositionLocalProvider(LocalInputModeManager provides controllerInput) {
                CartridgeLibraryTheme {
                    Surface(Modifier.fillMaxSize()) {
                        var current by remember { mutableStateOf(delivered) }
                        CartOptionPicker(
                            CartBuilderCategory.BODY,
                            current,
                            {
                                current = it
                                delivered = it
                                activations++
                            },
                        )
                    }
                }
            }
        }
        val pocket = compose.onNodeWithText("Pocket")
        pocket.performSemanticsAction(SemanticsActions.RequestFocus)
        pocket.assertIsFocused()
        pocket.performKeyInput { pressKey(Key.DirectionRight) }
        val arcade = compose.onNodeWithText("Arcade")
        arcade.assertIsFocused()
        capture("d01-components-controller-focus")
        arcade.performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(1_000)
            keyUp(Key.DirectionCenter)
        }
        arcade.assertIsSelected()
        compose.runOnIdle {
            assertEquals(CartBody.ARCADE, delivered.body)
            assertEquals(1, activations)
        }
        arcade.performKeyInput { pressKey(Key.DirectionLeft) }
        pocket.assertIsFocused()
        pocket.performKeyInput { pressKey(Key.Enter) }
        pocket.assertIsSelected()
        compose.runOnIdle {
            assertEquals(CartBody.POCKET, delivered.body)
            assertEquals(2, activations)
        }
    }
}
