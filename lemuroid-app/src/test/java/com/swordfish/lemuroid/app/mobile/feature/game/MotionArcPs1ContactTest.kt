package com.swordfish.lemuroid.app.mobile.feature.game

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.NativeProfile
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w400dp-h850dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionArcPs1ContactTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun shortTapEmitsBothEdgesAndAimOnlyEmitsNeither() {
        val buttons = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, code -> buttons += action to code }
        val session = MotionArcNativeSession(gate) { _, _, _ -> }
        val profile = NativeProfile()
        val fit =
            checkNotNull(
                MotionArcDualEntryLayout.fit(
                    PivotArcBounds(0f, 0f, 356f, 680f),
                    PivotArcBounds(0f, 0f, 356f, 340f),
                    false,
                    MotionArcDualEntryLayout.ps1(false, Stick.RIGHT),
                ),
            )
        session.configure(MotionArcNativeSession.Route(profile, KeyEvent.KEYCODE_BUTTON_R1))
        compose.setContent {
            CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {
                Box(Modifier.fillMaxSize()) {
                    MotionArcPs1Entries(fit, profile, session)
                }
            }
        }

        compose.onNodeWithContentDescription("Aim").performTouchInput {
            down(center)
            up()
        }
        compose.runOnIdle { assertEquals(emptyList<Pair<Int, Int>>(), buttons) }
        compose.onNodeWithContentDescription("Aim + R1").performTouchInput {
            down(0, center)
            down(1, center)
            up(0)
            move()
            up(1)
        }
        compose.runOnIdle {
            assertEquals(
                listOf(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_BUTTON_R1,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_BUTTON_R1,
                ),
                buttons,
            )
        }
    }
}
