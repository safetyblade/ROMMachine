package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiiMotionArcDualEntryTest {
    @Test
    fun bothEntriesUseSameNativeAxisSignsAndOptionalInversion() {
        val motion = mutableListOf<Pair<Float, Float>>()
        val session = MotionArcDualEntrySession({ x, y -> motion += x to y }, { _, _ -> true })
        val aim = MotionArcDualEntrySession.AIM_SOURCE
        val fire = MotionArcDualEntrySession.ACTION_SOURCE
        session.configure(true, KeyEvent.KEYCODE_BUTTON_A, 45)
        for (source in listOf(aim, fire)) {
            session.padKitDirection(source, 0f, 0f)
            session.padKitDirection(source, 1f, 0f)
            assertEquals(0.45f, motion.last().first, 0.0001f)
            session.padKitDirection(source, 0f, 1f)
            assertEquals(-0.45f, motion.last().second, 0.0001f)
            session.padKitDirection(source, 0f, -1f)
            assertEquals(0.45f, motion.last().second, 0.0001f)
            session.padKitDirection(source, null, null)
            assertEquals(0f to 0f, motion.last())
        }
        session.configure(true, KeyEvent.KEYCODE_BUTTON_A, 45, true, true)
        session.padKitDirection(aim, 0f, 0f)
        session.padKitDirection(aim, 1f, 0f)
        assertEquals(-0.45f, motion.last().first, 0.0001f)
        session.padKitDirection(aim, 0f, 1f)
        assertEquals(0.45f, motion.last().second, 0.0001f)
        session.padKitDirection(aim, null, null)
        assertEquals(0f to 0f, motion.last())
    }

    @Test
    fun padKitEntrySwitchStartsAtNeutralAndOwnsChargeUntilRelease() {
        val actions = mutableListOf<Boolean>()
        val motion = mutableListOf<Pair<Float, Float>>()
        val session = MotionArcDualEntrySession({ x, y -> motion += x to y }, { _, down -> actions.add(down) })
        val aim = MotionArcDualEntrySession.AIM_SOURCE
        val fire = MotionArcDualEntrySession.ACTION_SOURCE
        session.configure(true, KeyEvent.KEYCODE_BUTTON_A, 45)
        session.padKitDirection(aim, 0f, 0f)
        session.padKitDirection(aim, 1f, 0f)
        session.padKitDirection(aim, null, null)
        assertEquals(0f to 0f, motion.last())
        session.padKitDirection(fire, 0f, 0f)
        assertEquals(0f to 0f, motion.last())
        assertEquals(listOf(true), actions)
        session.padKitDirection(fire, 0.8f, 0f)
        session.padKitDirection(aim, 0.5f, 0f)
        session.padKitDirection(fire, null, null)
        session.padKitDirection(aim, 1f, 0f)
        assertEquals(0f to 0f, motion.last())
        assertEquals(listOf(true, false), actions)
        session.padKitDirection(aim, null, null)
    }

    @Test
    fun fireEntryStartsAtNeutralAndHoldsThroughDragUntilLift() {
        val events = mutableListOf<String>()
        val session =
            MotionArcDualEntrySession(
                aim = { x, y -> events += "aim:$x:$y" },
                action = { key, pressed ->
                    events += "key:$key:$pressed"
                    true
                },
            )
        val a = KeyEvent.KEYCODE_BUTTON_A
        session.configure(true, a, 45)
        assertTrue(session.begin(1, 70f, 20f, 40f, true))
        assertEquals(listOf("aim:0.0:0.0", "key:$a:true"), events)
        session.move(1, 110f, 20f)
        assertEquals("aim:0.45:0.0", events.last())
        session.move(1, 70f, 20f)
        session.end(1)
        assertEquals(listOf("aim:0.0:0.0", "key:$a:false"), events.takeLast(2))
        assertEquals(2, events.count { it.startsWith("key:") })
    }

    @Test
    fun aimEntryCannotBecomeFireAndSecondPointerCannotSteal() {
        val actions = mutableListOf<Boolean>()
        val motion = mutableListOf<Pair<Float, Float>>()
        val session = MotionArcDualEntrySession({ x, y -> motion += x to y }, { _, down -> actions.add(down) })
        session.configure(true, KeyEvent.KEYCODE_BUTTON_A, 45)
        assertTrue(session.begin(1, 10f, 20f, 40f, false))
        assertFalse(session.begin(2, 0f, 0f, 40f, true))
        session.move(2, 40f, 0f)
        assertEquals(1, motion.size)
        session.move(1, 200f, 20f)
        session.end(1)
        assertEquals(emptyList<Boolean>(), actions)
        assertEquals(0f to 0f, motion.last())
    }

    @Test
    fun manualOwnershipSurvivesActionEntryReleaseAndGateClearRejectsStaleMove() {
        val keys = mutableListOf<Pair<Int, Int>>()
        val motion = mutableListOf<Pair<Float, Float>>()
        val gate = PivotArcHeldInputGate { action, key -> keys += action to key }
        val a = KeyEvent.KEYCODE_BUTTON_A
        val session =
            MotionArcDualEntrySession(
                { x, y -> motion += x to y },
                { key, pressed -> gate.setSource(key, "motionarc-entry", pressed) },
            )
        gate.onNeutralized = session::gateCleared
        gate.setWiiPointerEnabled(true)
        session.configure(true, a, 45)
        gate.setSource(a, "manual", true)
        assertTrue(session.begin(1, 0f, 0f, 40f, true))
        session.end(1)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to a), keys)
        gate.setSource(a, "manual", false)
        assertTrue(session.begin(2, 0f, 0f, 40f, true))
        gate.clear()
        val count = motion.size
        session.move(2, 40f, 40f)
        session.end(2)
        assertEquals(count, motion.size)
        assertEquals(KeyEvent.ACTION_UP to a, keys.last())
    }
}
