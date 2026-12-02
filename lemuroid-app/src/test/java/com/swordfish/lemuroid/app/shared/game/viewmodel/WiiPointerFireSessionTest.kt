package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WiiPointerFireSessionTest {
    @Test
    fun relativeRepressStartsAtZeroVelocityThenAllowsDragWithActionHeld() {
        val events = mutableListOf<String>()
        val a = KeyEvent.KEYCODE_BUTTON_A
        val gate = PivotArcHeldInputGate { action, key -> events += "key:$action:$key" }
        val session = WiiPointerFireSession(gate)
        gate.onNeutralized = session::gateCleared
        session.configure(true)
        session.toggleRepress(a)

        fun send(
            direction: Offset,
            now: Long,
        ) {
            dispatchWiiRelativeRepressDirection(1, direction, now, session) { _, x, y ->
                events += "axis:$x:$y"
            }
        }

        send(Offset(0.5f, -0.25f), 0)
        send(Offset(0.05f, 0.05f), 100)
        send(Offset.Unspecified, 250)
        send(Offset(0.02f, 0.01f), 330)
        send(Offset(-0.5f, 0.25f), 400)
        send(Offset.Unspecified, 500)
        assertEquals(
            listOf(
                "axis:0.5:0.25",
                "axis:0.0:-0.0",
                "axis:0.0:0.0",
                "axis:0.0:-0.0",
                "key:${KeyEvent.ACTION_DOWN}:$a",
                "axis:-0.5:-0.25",
                "axis:0.0:0.0",
                "key:${KeyEvent.ACTION_UP}:$a",
            ),
            events,
        )
    }

    @Test
    fun aimOnlyDoesNotApplyRepressDeadzoneOrGenerateActionEdges() {
        val keys = mutableListOf<Int>()
        val session = WiiPointerFireSession(PivotArcHeldInputGate { _, key -> keys += key })
        session.configure(true)
        val axes = mutableListOf<Pair<Float, Float>>()
        dispatchWiiRelativeRepressDirection(1, Offset(0.05f, 0.05f), 100, session) { _, x, y ->
            axes += x to y
        }
        assertEquals(listOf(0.05f to -0.05f), axes)
        assertEquals(emptyList<Int>(), keys)
    }


    @Test
    fun repressUsesIndependentOwnershipAndReleasesOnNeutralization() {
        val events = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, key -> events += action to key }
        val session = WiiPointerFireSession(gate)
        gate.onNeutralized = session::gateCleared
        val a = KeyEvent.KEYCODE_BUTTON_A
        session.configure(true)
        session.toggleRepress(a)
        assertFalse(session.relativeDirection(true, 0))
        assertFalse(session.relativeDirection(null, 150))
        assertEquals(true, session.relativeDirection(true, 230))
        gate.setSource(a, "physical", true)
        session.neutralize()
        assertEquals(listOf(KeyEvent.ACTION_DOWN to a), events)
        gate.setSource(a, "physical", false)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to a, KeyEvent.ACTION_UP to a), events)
        assertFalse(session.relativeDirection(true, 300))
    }

    @Test
    fun movementAndAimingNeverFireWithoutAnExplicitArmedAction() {
        val events = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, key -> events += action to key }
        val session = WiiPointerFireSession(gate)
        gate.onNeutralized = session::gateCleared
        session.configure(true)
        repeat(10) {
            session.begin()
            session.end()
        }
        assertEquals(emptyList<Pair<Int, Int>>(), events)
        val z = KeyEvent.KEYCODE_BUTTON_Y
        gate.setSource(z, "axis:0:Z", true)
        gate.setSource(z, "touch", true)
        gate.setSource(z, "axis:0:Z", false)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to z), events)
        gate.setSource(z, "touch", false)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to z, KeyEvent.ACTION_UP to z), events)
    }

    @Test
    fun fireRequiresFreshArmedContactAndPreservesManualOwnership() {
        val events = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, key -> events += action to key }
        val session = WiiPointerFireSession(gate)
        gate.onNeutralized = session::gateCleared
        val b = KeyEvent.KEYCODE_BUTTON_B
        session.configure(true)
        session.begin()
        session.toggle(b)
        session.begin()
        session.end()
        assertEquals(emptyList<Pair<Int, Int>>(), events)
        session.begin()
        session.begin()
        gate.setSource(b, "physical", true)
        session.end()
        assertEquals(listOf(KeyEvent.ACTION_DOWN to b), events)
        gate.setSource(b, "physical", false)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to b, KeyEvent.ACTION_UP to b), events)
        session.begin()
        gate.clear()
        assertFalse(session.armed.value)
        session.begin()
        session.end()
        assertEquals(
            listOf(
                KeyEvent.ACTION_DOWN to b,
                KeyEvent.ACTION_UP to b,
                KeyEvent.ACTION_DOWN to b,
                KeyEvent.ACTION_UP to b,
            ),
            events,
        )
    }

    @Test
    fun repeatedSingleShotsUseSelectedAAndLayoutChangeDoesNotRefireHeldContact() {
        val events = mutableListOf<Pair<Int, Int>>()
        val gate = PivotArcHeldInputGate { action, key -> events += action to key }
        val session = WiiPointerFireSession(gate)
        gate.onNeutralized = session::gateCleared
        val a = KeyEvent.KEYCODE_BUTTON_A
        session.configure(true)
        session.toggle(a)
        session.begin()
        session.end()
        session.begin()
        session.configure(false)
        session.configure(true)
        session.toggle(a)
        session.begin()
        session.end()
        assertEquals(
            listOf(
                KeyEvent.ACTION_DOWN to a,
                KeyEvent.ACTION_UP to a,
                KeyEvent.ACTION_DOWN to a,
                KeyEvent.ACTION_UP to a,
            ),
            events,
        )
        session.begin()
        session.end()
        assertEquals(6, events.size)
    }
}
