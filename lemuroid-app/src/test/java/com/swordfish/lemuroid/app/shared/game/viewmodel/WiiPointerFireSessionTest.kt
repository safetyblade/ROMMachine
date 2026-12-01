package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WiiPointerFireSessionTest {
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
