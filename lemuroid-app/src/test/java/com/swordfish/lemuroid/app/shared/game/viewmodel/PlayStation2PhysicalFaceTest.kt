package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSoloProfiles
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcLayout
import com.swordfish.lemuroid.app.mobile.feature.game.motionArcDualShockSeats
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2PadMapping
import com.swordfish.lemuroid.app.shared.input.NativeControllerKeyMapping
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.NativeControlIcon
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayStation2PhysicalFaceTest {
    @Test
    fun touchInventoriesShareThePinnedPlayAndArmsx2FaceSemantics() {
        val controller = TouchControllerID.PSX_DUALSHOCK
        val system = SystemID.PLAYSTATION_2
        val standard = checkNotNull(NativeControlInventory.forController(controller))
        val grip = checkNotNull(StandaloneGripArcLayout.inventoryFor(controller, system))
        val pivot = checkNotNull(PivotArcSoloProfiles.forMode(system, controller))
        val faces =
            listOf(
                Face("B", "Cross", NativeControlIcon.CROSS, KeyEvent.KEYCODE_BUTTON_B, 96),
                Face("A", "Circle", NativeControlIcon.CIRCLE, KeyEvent.KEYCODE_BUTTON_A, 97),
                Face("Y", "Square", NativeControlIcon.SQUARE, KeyEvent.KEYCODE_BUTTON_Y, 99),
                Face("X", "Triangle", NativeControlIcon.TRIANGLE, KeyEvent.KEYCODE_BUTTON_X, 100),
            )
        faces.forEach { face ->
            for (layout in listOf(standard, grip)) {
                val control = layout.controls.single { it.key == face.seat }
                assertEquals(face.icon, control.icon)
                assertEquals(face.retroPad, control.keyCode)
            }
            for (layout in listOf(pivot, motionArcDualShockSeats)) {
                assertEquals(face.label, layout.seat(face.seat)?.label)
                assertEquals(face.retroPad, layout.seat(face.seat)?.keyCode)
            }
            for (pressed in listOf(true, false)) {
                assertEquals(
                    Armsx2PadMapping.PadState(face.arms, 0, pressed),
                    Armsx2PadMapping.button(Armsx2PadMapping.touchKey(face.retroPad), pressed),
                )
            }
        }
    }

    @Test
    fun eachPhysicalFaceResolvesToItsGuestPositionInBothHosts() {
        val crossSouth = KeyEvent.KEYCODE_BUTTON_A
        val circleEast = KeyEvent.KEYCODE_BUTTON_B
        val squareWest = KeyEvent.KEYCODE_BUTTON_X
        val triangleNorth = KeyEvent.KEYCODE_BUTTON_Y
        val expectedRetroPad =
            mapOf(
                crossSouth to KeyEvent.KEYCODE_BUTTON_B,
                circleEast to KeyEvent.KEYCODE_BUTTON_A,
                squareWest to KeyEvent.KEYCODE_BUTTON_Y,
                triangleNorth to KeyEvent.KEYCODE_BUTTON_X,
            )
        val arms = NativeControllerKeyMapping.HeldOutputs()
        expectedRetroPad.forEach { (source, retroPad) ->
            assertEquals(retroPad, physicalKeyForCore(CoreID.PLAY_MODERN, source, null))
            assertEquals(retroPad, physicalKeyForCore(CoreID.PLAY_MODERN, source, retroPad))
            assertEquals(source, Armsx2PadMapping.touchKey(retroPad))
            assertEquals(source, arms.key(1, source, true, retroPad))
        }
        expectedRetroPad.keys.reversed().forEach { source ->
            assertEquals(source, arms.key(1, source, false, KeyEvent.KEYCODE_BUTTON_A))
        }
    }

    @Test
    fun fallbackPreservesExplicitBindingsAndOtherCores() {
        val source = KeyEvent.KEYCODE_BUTTON_A
        assertEquals(source, physicalKeyForCore(CoreID.PLAY_MODERN, source, source))
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, physicalKeyForCore(CoreID.PLAY_MODERN, source, KeyEvent.KEYCODE_UNKNOWN))
        CoreID.entries.filter { it != CoreID.PLAY_MODERN }.forEach {
            assertEquals(source, physicalKeyForCore(it, source, null))
        }
    }

    private data class Face(
        val seat: String,
        val label: String,
        val icon: NativeControlIcon,
        val retroPad: Int,
        val arms: Int,
    )
}
