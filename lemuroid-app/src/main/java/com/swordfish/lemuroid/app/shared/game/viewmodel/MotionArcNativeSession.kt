package com.swordfish.lemuroid.app.shared.game.viewmodel

import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.NativeProfile
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Response
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import kotlin.math.abs

/** Shares the existing native key arbiter's monitor with lifecycle clears and manual input. */
internal class MotionArcNativeSession(
    private val gate: PivotArcHeldInputGate,
    private val pressure: ((Int, Float) -> Unit)? = null,
    private val canBegin: () -> Boolean = { true },
    private val axis: (Stick, Float, Float) -> Unit,
) {
    data class Route(val profile: NativeProfile, val action: Int, val analogTrigger: Boolean = false)

    private data class Contact(val id: Long, val action: Boolean)

    private var route: Route? = null
    private var owner: Contact? = null

    fun configure(next: Route?) {
        synchronized(gate) {
            if (route == next) return
            release()
            route = next
            gate.setMotionArcKey(next?.takeUnless { it.analogTrigger }?.action)
        }
    }

    fun begin(
        id: Long,
        action: Boolean,
        width: Int,
        height: Int,
    ): Boolean =
        synchronized(gate) {
            val active = route ?: return@synchronized false
            if (width <= 0 || height <= 0 || owner != null || !canBegin()) return@synchronized false
            owner = Contact(id, action)
            axis(active.profile.stick, 0f, 0f)
            if (action) applyAction(active, true)
            true
        }

    /** Horizontal right and vertical down match the final Libretro touch dispatch. */
    fun move(
        id: Long,
        x: Float,
        y: Float,
    ) {
        synchronized(gate) {
            val active = route ?: return
            if (owner?.id != id || !x.isFinite() || !y.isFinite()) return
            val profile = active.profile
            val maximum = maxOf(abs(x), abs(y))
            val deadzone = profile.deadzonePercent / 100f
            val scale =
                if (maximum <= deadzone) {
                    0f
                } else {
                    val travel = ((maximum - deadzone) / (1f - deadzone)).coerceAtMost(1f)
                    val response = if (profile.response == Response.PRECISE) travel * travel else travel
                    response / maximum
                }
            axis(profile.stick, x * scale * if (profile.invertX) -1 else 1, y * scale * if (profile.invertY) -1 else 1)
        }
    }

    fun end(id: Long) {
        synchronized(gate) {
            if (owner?.id == id) release()
        }
    }

    fun gateCleared() {
        synchronized(gate) {
            route?.takeIf { owner != null }?.let {
                axis(it.profile.stick, 0f, 0f)
                if (owner?.action == true && it.analogTrigger) applyAction(it, false)
            }
            owner = null
        }
    }

    private fun release() {
        val contact = owner ?: return
        val active = checkNotNull(route)
        owner = null
        axis(active.profile.stick, 0f, 0f)
        if (contact.action) applyAction(active, false)
    }

    private fun applyAction(
        route: Route,
        down: Boolean,
    ) {
        if (route.analogTrigger) {
            checkNotNull(pressure)(route.action, if (down) route.profile.pressurePercent / 100f else 0f)
        } else {
            gate.setSource(route.action, SOURCE, down)
        }
    }

    companion object {
        private const val SOURCE = "motionarc-native-entry"
    }
}
