package com.swordfish.lemuroid.app.shared.input

import android.view.MotionEvent
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualPadTest {
    private val pad = VirtualPad()
    private val stick = PadActions.dpad.zip(PadActions.left).toMap()

    private fun frame() = pad.resolve(false) { stick[it] ?: it }

    @Test fun unrelatedTriggerEditPreservesDigitalConsoleStickMovement() {
        val bindings = mapOf(InputKey(104) to RetroKey(96))
        val up = PadActions.left.first()
        assertEquals(19, PadActions.guestTarget(up, bindings, true))
        assertEquals(null, PadActions.guestTarget(up, bindings, false))
        val custom = bindings + (InputKey(up) to RetroKey(97))
        assertEquals(97, PadActions.guestTarget(up, custom, true))
    }

    @Test fun cardinalMovementNeverAlsoPressesDpad() {
        listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f).forEachIndexed { index, expected ->
            pad.key(19 + index, true)
            val f = frame()
            assertEquals(expected, f.lx to f.ly)
            assertTrue(f.buttons.isEmpty())
            pad.key(19 + index, false)
            val changes = mutableListOf<Triple<Int, Float, Float>>()
            frame().motionChanges(f) { c, x, y -> changes.add(Triple(c, x, y)) }
            assertEquals(listOf(Triple(1, 0f, 0f)), changes)
        }
    }

    @Test fun duplicateHatDiagonalsAndOppositesPreserveFire() {
        pad.key(19, true)
        pad.key(96, true)
        pad.motion {
            if (it == MotionEvent.AXIS_HAT_Y) {
                -1f
            } else if (it == MotionEvent.AXIS_HAT_X) {
                1f
            } else {
                0f
            }
        }
        val f = frame()
        assertEquals(.7071f, f.lx, .0001f)
        assertEquals(-f.lx, f.ly, 0f)
        assertEquals(setOf(96), f.buttons)
        pad.key(20, true)
        assertEquals(0f, frame().ly, 0f)
        pad.motion { 0f }
        pad.key(19, false)
        assertEquals(1f, frame().ly, 0f)
        assertEquals(setOf(96), frame().buttons)
        assertTrue(VirtualPad().current.buttons.isEmpty())
    }

    @Test fun calibratedStickAndTriggerThresholds() {
        fun sample(value: Float): VirtualPad.Frame {
            pad.motion { if (it == MotionEvent.AXIS_X || it == MotionEvent.AXIS_LTRIGGER)value else 0f }
            return pad.resolve(true) {
                when (it) {
                    PadActions.left.last() -> 22
                    104 -> 97
                    else -> it
                }
            }
        }
        assertEquals(setOf(22, 97), sample(.6f).buttons)
        assertEquals(setOf(22, 97), sample(.45f).buttons)
        assertTrue(sample(.35f).buttons.isEmpty())
        pad.motion { if (it == MotionEvent.AXIS_Y).23f else 0f }
        assertEquals(.23f, pad.resolve(true) { it }.ly, 0f)
    }

    @Test fun nativeStickAndButtonToPressure() {
        pad.key(19, true)
        pad.key(96, true)
        val f = pad.resolve(true) { if (it == 96)104 else stick[it] ?: it }
        val native = XboxPadState()
        native.motion(f::axis)
        assertTrue(native.ly > 0)
        assertEquals(255L, native.analog ushr 48 and 255L)
        native.motion(VirtualPad().current::axis)
        assertEquals(0, native.ly)
        assertEquals(0L, native.analog)
    }

    @Test fun capabilitiesAndExplicitClear() {
        assertEquals(PadActions.left, PadActions.actions(TouchControllerID.PSP))
        assertTrue(PadActions.actions(TouchControllerID.GBA).isEmpty())
        assertFalse(PadActions.mapped(mapOf(InputKey(19) to RetroKey(19))))
        assertTrue(PadActions.mapped(mapOf(InputKey(19) to RetroKey(PadActions.left.first()))))
        val draft = ControllerMappingDraft(stick)
        draft.clearInput(19)
        pad.key(19, true)
        assertEquals(pad.current, pad.resolve(false) { PadActions.output(it, draft.bindings) })
        draft.resetInput(19, stick)
        assertEquals(stick, draft.bindings)
    }
}
