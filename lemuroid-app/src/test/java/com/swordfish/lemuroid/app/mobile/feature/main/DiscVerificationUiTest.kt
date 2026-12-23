package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.swordfish.lemuroid.app.mobile.feature.cartvault.DiscVerification
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiscVerificationUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun portraitCheck() = checkPolicy()

    @Test
    @Config(qualifiers = "w640dp-h320dp-land")
    fun compactLandscapeCheck() = checkPolicy()

    private fun checkPolicy() {
        var requests = 0
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DiscVerification({
                        requests++
                        false
                    }, true)
                }
            }
        }
        compose.onNodeWithText("Reference checksum (optional)").performScrollTo().performTextInput("12345678")
        compose.onNodeWithText("Choose file and calculate").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }
}
