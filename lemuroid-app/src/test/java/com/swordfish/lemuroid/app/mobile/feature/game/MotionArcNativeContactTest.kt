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
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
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
class MotionArcNativeContactTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ps1ShortTapEmitsBothEdgesAndAimOnlyEmitsNeither() =
        checkShortTap(MotionArcCapabilityRegistry.ps1DualShock, NativeProfile())

    @Test
    fun playR2UsesDigitalOwnershipForOverlappingContacts() =
        checkShortTap(
            MotionArcCapabilityRegistry.playDualShock,
            NativeProfile(actionIds = mapOf(MotionArcCapabilityRegistry.Preset.SHOOTER to "ps2-play.r2")),
        )

    @Test
    fun gameCubeFullRUsesItsDolphinKeyWithoutReplayingASecondContact() =
        checkShortTap(MotionArcCapabilityRegistry.gameCube, NativeProfile())

    @Test
    fun classicZrUsesTheNativeKeyAndReleasesAfterAQuickTap() =
        checkShortTap(MotionArcCapabilityRegistry.wiiClassic, NativeProfile())

    @Test
    fun xboxRtEmitsOnlyConfiguredAnalogPressureAndRelease() =
        checkShortTap(MotionArcCapabilityRegistry.originalXbox, NativeProfile(pressurePercent = 50))

    @Test
    fun xeniaRtUsesConfiguredPressureWithoutEmittingMenuOrButtonEdges() =
        checkShortTap(MotionArcCapabilityRegistry.xenia, NativeProfile(pressurePercent = 50))

    private fun checkShortTap(
        capability: MotionArcCapabilityRegistry.Capability,
        profile: NativeProfile,
    ) {
        val buttons = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, code -> buttons += action to code }
        val pressure = mutableListOf<Pair<Int, Float>>()
        val session = MotionArcNativeSession(gate, pressure = { key, level -> pressure += key to level }) { _, _, _ -> }
        val action = profile.action(capability)
        val fit =
            checkNotNull(
                MotionArcDualEntryLayout.fit(
                    PivotArcBounds(0f, 0f, 356f, 680f),
                    PivotArcBounds(0f, 0f, 356f, 340f),
                    false,
                    MotionArcDualEntryLayout.native(false, Stick.RIGHT, capability.system),
                ),
            )
        session.configure(MotionArcNativeSession.Route(profile, action.keyCode, action.analogTrigger))
        compose.setContent {
            CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {
                Box(Modifier.fillMaxSize()) {
                    MotionArcNativeEntries(fit, profile, session, capability)
                }
            }
        }

        compose.onNodeWithContentDescription("Aim").performTouchInput {
            down(center)
            up()
        }
        compose.runOnIdle { assertEquals(emptyList<Pair<Int, Int>>(), buttons) }
        compose.onNodeWithContentDescription("Aim + ${action.label}").performTouchInput {
            down(0, center)
            down(1, center)
            up(0)
            move()
            up(1)
        }
        compose.runOnIdle {
            if (action.analogTrigger) {
                assertEquals(emptyList<Pair<Int, Int>>(), buttons)
                assertEquals(listOf(action.keyCode to 0.5f, action.keyCode to 0f), pressure)
            } else {
                assertEquals(
                    listOf(KeyEvent.ACTION_DOWN to action.keyCode, KeyEvent.ACTION_UP to action.keyCode),
                    buttons,
                )
            }
        }
    }
}
