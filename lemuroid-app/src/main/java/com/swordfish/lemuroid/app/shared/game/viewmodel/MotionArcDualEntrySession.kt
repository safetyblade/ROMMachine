package com.swordfish.lemuroid.app.shared.game.viewmodel

/** One touch owns the aim axes and, for Action Entry, a held native action. */
internal class MotionArcDualEntrySession(
    private val aim: (Float, Float) -> Unit,
    private val action: (Int, Boolean) -> Boolean,
) {
    private var enabled = false
    private var primary = 0
    private var sensitivity = 45
    private var owner: Long? = null
    private var firing = false
    private var originX = 0f
    private var originY = 0f
    private var radius = 1f

    fun configure(
        active: Boolean,
        key: Int,
        speed: Int,
    ) {
        if (enabled == active && primary == key && sensitivity == speed) return
        cancel()
        enabled = active
        primary = key
        sensitivity = speed
    }

    fun begin(
        id: Long,
        x: Float,
        y: Float,
        travel: Float,
        fire: Boolean,
    ): Boolean {
        if (!enabled || owner != null || !x.isFinite() || !y.isFinite() || !travel.isFinite() || travel <= 0f) {
            return false
        }
        owner = id
        originX = x
        originY = y
        radius = travel
        aim(0f, 0f)
        firing = fire && action(primary, true)
        if (fire && !firing) {
            owner = null
            return false
        }
        return true
    }

    fun move(
        id: Long,
        x: Float,
        y: Float,
    ) {
        if (owner != id) return
        val (dx, dy) = MotionArcAimCurve.shape((x - originX) / radius, (originY - y) / radius, sensitivity)
        aim(dx, dy)
    }

    fun end(id: Long) {
        if (owner == id) cancel()
    }

    fun cancel() {
        if (owner == null) return
        owner = null
        aim(0f, 0f)
        if (firing) action(primary, false)
        firing = false
    }

    /** The arbiter already released keys; invalidate the previous pointer without replaying UP. */
    fun gateCleared() {
        if (owner != null) aim(0f, 0f)
        owner = null
        firing = false
    }
}
