package com.swordfish.lemuroid.app.shared.input

/** Buffer menu chord members so shortcuts cannot enter the guest; replay independent clicks on release. */
class ControllerChordGate(private val invokeOnRelease: Boolean = false) {
    data class Edge(val key: Int, val down: Boolean)

    data class Decision(
        val consumed: Boolean,
        val invoke: Boolean = false,
        val replay: List<Edge> = emptyList(),
    )

    private data class Pending(
        val keys: Set<Int>,
        val held: MutableSet<Int> = mutableSetOf(),
        var fired: Boolean = false,
        var independent: Boolean = false,
    )

    private val devices = mutableMapOf<Int, Pending>()

    fun route(
        device: Int,
        key: Int,
        down: Boolean,
        keys: Set<Int>,
        canceled: Boolean = false,
    ): Decision {
        if (canceled) {
            devices.remove(device)
            return Decision(true)
        }
        if (devices[device]?.held?.isEmpty() != false) {
            if (keys.size != 2) {
                devices.remove(device)
                return Decision(false)
            }
            if (devices[device]?.keys != keys) devices[device] = Pending(keys.toSet())
        }
        val state = devices[device] ?: return Decision(false)
        if (key !in state.keys || state.keys.size != 2) return Decision(false)
        if (down) {
            if (!state.held.add(key)) return Decision(true)
            if (state.independent) return Decision(true, replay = listOf(Edge(key, true)))
            if (!state.fired && state.held.containsAll(state.keys)) {
                state.fired = true
                return Decision(true, invoke = !invokeOnRelease)
            }
            return Decision(true)
        }
        if (!state.held.remove(key)) return Decision(true)
        val replay =
            when {
                state.fired -> emptyList()
                state.independent -> listOf(Edge(key, false))
                else -> listOf(Edge(key, true), Edge(key, false))
            }
        if (state.held.isEmpty()) devices.remove(device)
        return Decision(true, invoke = invokeOnRelease && state.fired && state.held.isEmpty(), replay = replay)
    }

    // A single Start/Select held beyond the chord window becomes a real gameplay hold.
    // Compare by identity so a delayed task cannot replay after release, unplug or a new press.
    internal fun pendingHold(
        device: Int,
        key: Int,
    ): (() -> Boolean)? {
        val state = devices[device] ?: return null
        if (state.fired || state.independent || state.held.singleOrNull() != key) return null
        return {
            val valid = devices[device] === state && !state.fired && !state.independent && key in state.held
            if (valid) state.independent = true
            valid
        }
    }

    fun retainDevices(ids: Set<Int>) {
        devices.keys.retainAll(ids)
    }

    fun clear() = devices.clear()
}
