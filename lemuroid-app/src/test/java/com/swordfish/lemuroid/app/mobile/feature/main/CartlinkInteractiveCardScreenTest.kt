package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CartlinkInteractiveCardScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun comboAndProgressControlsUpdateVisibleState() {
        val store = compose.activity.getSharedPreferences("cl-c-ui-test", 0)
        store.edit().clear().commit()
        val combo =
            CartlinkReference(
                title = "Combo",
                body = "",
                interactiveCard = """{"id":"combo","kind":"combo","steps":[{"input":"A"},{"input":"B"}]}""",
            )
        val progress =
            CartlinkReference(
                title = "Progress",
                body = "",
                interactiveCard = """{"id":"progress","kind":"progress","label":"Objectives","target":5,"initial":1}""",
            )
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalCartlinkCardPreferences provides store) {
                    Column {
                        CartlinkInteractiveBody(combo)
                        CartlinkInteractiveBody(progress)
                    }
                }
            }
        }
        compose.onNodeWithText("Practice steps · 0/2").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Practice steps · 1/2").assertIsDisplayed()
        compose.onNodeWithText("B").assertIsDisplayed()
        compose.onNodeWithText("+1").performClick()
        compose.onNodeWithText("Objectives: 2/5").assertIsDisplayed()
    }
}
