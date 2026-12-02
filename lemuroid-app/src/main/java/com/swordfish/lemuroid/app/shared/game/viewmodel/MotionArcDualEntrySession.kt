package com.swordfish.lemuroid.app.shared.game.viewmodel

/** One touch owns the aim axes and, for Action Entry, a held native action. */
internal class MotionArcDualEntrySession(
    private val aim: (Float, Float) -> Unit,
    private val action: (Int, Boolean) -> Boolean,
) {
    private var enabled = false
    private var primary = 0
    private var sensitivity = 45
    private var invertX = false
    private var invertY = false
    private var owner: Long? = null
    private var firing = false
    private var originX = 0f
    private var originY = 0f
    private var radius = 1f
    private val downEntries = mutableSetOf<Int>()

    companion object {
        // Host-only direction IDs; never forward them as native axis IDs.
        const val AIM_SOURCE = 9501
        const val ACTION_SOURCE = 9502

        fun isEntry(source: Int): Boolean = source == AIM_SOURCE || source == ACTION_SOURCE
    }

    fun configure(
        active: Boolean,
        key: Int,
        speed: Int,
        horizontalInverted: Boolean = false,
        verticalInverted: Boolean = false,
    ) {
        if (enabled == active && primary == key && sensitivity == speed &&
            invertX == horizontalInverted && invertY == verticalInverted
        ) {
            return
        }
        cancel()
        if (!active) downEntries.clear()
        enabled = active
        primary = key
        sensitivity = speed
        invertX = horizontalInverted
        invertY = verticalInverted
    }

    /** PadKit already reports displacement from the initial contact, with Y pointing up. */
    fun padKitDirection(
        source: Int,
        x: Float?,
        y: Float?,
    ) {
        if (!isEntry(source)) return
        val id = source.toLong()
        if (x == null || y == null) {
            downEntries.remove(source)
            end(id)
            return
        }
        if (!enabled) return
        if (downEntries.add(source)) {
            begin(id, 0f, 0f, 1f, source == ACTION_SOURCE)
        }
        move(id, x, y)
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
        // Match the ordinary PadKit-to-native axis convention, then apply user inversion once.
        val (dx, dy) = MotionArcAimCurve.shapeTouch((x - originX) / radius, (originY - y) / radius, sensitivity)
        aim(if (invertX) -dx else dx, if (invertY) -dy else dy)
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
