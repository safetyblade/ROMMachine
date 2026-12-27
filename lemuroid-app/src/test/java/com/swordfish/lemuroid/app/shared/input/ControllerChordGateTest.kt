package com.swordfish.lemuroid.app.shared.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerChordGateTest {
    private val keys = setOf(106, 107)

    @Test fun chordNeverLeaksAndInvokesOnceAcrossRepeatAndRelease() {
        val gate = ControllerChordGate()
        assertTrue(gate.route(1, 106, true, keys).consumed)
        val complete = gate.route(1, 107, true, keys)
        assertTrue(complete.invoke)
        assertTrue(complete.replay.isEmpty())
        assertFalse(gate.route(1, 107, true, keys).invoke)
        assertTrue(gate.route(1, 106, false, keys).replay.isEmpty())
        assertTrue(gate.route(1, 107, false, keys).replay.isEmpty())
        assertFalse(gate.route(1, 107, false, keys).invoke)
    }

    @Test fun independentPressReplaysMatchedPairAndDevicesCannotCompleteEachOthersChord() {
        val gate = ControllerChordGate()
        gate.route(1, 106, true, keys)
        assertFalse(gate.route(2, 107, true, keys).invoke)
        assertEquals(
            listOf(ControllerChordGate.Edge(106, true), ControllerChordGate.Edge(106, false)),
            gate.route(1, 106, false, keys).replay,
        )
        gate.retainDevices(setOf(1))
        assertTrue(gate.route(2, 107, false, keys).replay.isEmpty())
        assertFalse(gate.route(1, 96, true, keys).consumed)
    }

    @Test fun changingConfigurationAndRepeatedBackCannotReplayOrInvokeCanceledPress() {
        val gate = ControllerChordGate()
        assertFalse(gate.route(1, 96, true, emptySet()).consumed)
        gate.route(1, 106, true, keys)
        gate.route(1, 106, false, keys, canceled = true)
        assertTrue(gate.route(1, 106, false, keys).replay.isEmpty())
        assertFalse(gate.route(1, 96, true, setOf(108, 109)).consumed)
    }

    @Test fun menuHandoffSwallowsOpeningReleaseThenClosesOnceOnTheNextCompleteRelease() {
        val gate = ControllerChordGate(invokeOnRelease = true)
        val keys = setOf(106, 107)

        fun press(
            k: Int,
            down: Boolean,
        ) = gate.route(7, k, down, keys)
        for (k in keys) check(press(k, false) == ControllerChordGate.Decision(true))
        for (k in keys) check(press(k, true) == ControllerChordGate.Decision(true))
        check(!press(106, false).invoke)
        check(press(107, false).invoke)
        check(!press(107, false).invoke)
        val hat = ControllerHatEdges()
        check(hat.navigation(0f, 0f, 0f, 1f) == listOf(20 to true))
        check(hat.navigation(0f, 1f, 1f, 0f).isEmpty())
        check(hat.navigation(0f, 0f, 0f, 0f) == listOf(20 to false))
    }

    @Test fun timedMenuHoldSurvivesUntilReleaseAndCannotFireLate() {
        val pair = setOf(108, 109)
        val gate = ControllerChordGate()
        gate.route(1, 108, true, pair)
        val stale = requireNotNull(gate.pendingHold(1, 108))
        assertTrue(gate.route(1, 109, true, pair).invoke)
        assertFalse(stale())
        assertFalse(gate.route(1, 109, true, pair).invoke)
        gate.clear()
        gate.route(1, 109, true, pair)
        val unplugged = requireNotNull(gate.pendingHold(1, 109))
        gate.retainDevices(emptySet())
        gate.route(1, 109, true, pair)
        assertFalse(unplugged())
        assertTrue(requireNotNull(gate.pendingHold(1, 109))())
        assertFalse(gate.route(1, 108, true, pair).invoke)
        assertEquals(listOf(ControllerChordGate.Edge(109, false)), gate.route(1, 109, false, pair).replay)
        gate.clear()
        gate.route(1, 108, true, pair)
        val quick = requireNotNull(gate.pendingHold(1, 108))
        assertEquals(listOf(true, false), gate.route(1, 108, false, pair).replay.map { it.down })
        assertFalse(quick())
    }
}
