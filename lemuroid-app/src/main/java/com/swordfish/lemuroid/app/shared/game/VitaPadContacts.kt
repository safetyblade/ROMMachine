package com.swordfish.lemuroid.app.shared.game

/** One independent normalized contact per panel. Android may emit both keys and axes. */
internal class VitaPadContacts {
    private var keys = 0
    private var triggers = 0
    private var active = 0
    private var x = .5f
    private var y = .5f

    fun key(
        front: Boolean,
        down: Boolean,
        emit: (Int, Int, Float, Float) -> Boolean,
    ) {
        val bit = if (front) 1 else 2
        keys = if (down) keys or bit else keys and bit.inv()
        publish(false, emit)
    }

    fun motion(
        rx: Float,
        ry: Float,
        right: Float,
        left: Float,
        emit: (Int, Int, Float, Float) -> Boolean,
    ) {
        fun normalized(value: Float) = if (value.isFinite()) ((value + 1f) / 2).coerceIn(0f, 1f) else .5f
        val moved = normalized(rx) != x || normalized(ry) != y
        x = normalized(rx)
        y = normalized(ry)
        triggers = (if (right > .5f) 1 else 0) or (if (left > .5f) 2 else 0)
        publish(moved, emit)
    }

    fun clear(emit: (Int, Int, Float, Float) -> Boolean) {
        keys = 0
        triggers = 0
        publish(false, emit)
        active = 0
        x = .5f
        y = .5f
    }

    private fun publish(
        moved: Boolean,
        emit: (Int, Int, Float, Float) -> Boolean,
    ) {
        for (i in 0..1) {
            val bit = 1 shl i
            val pressed = (keys or triggers) and bit != 0
            val held = active and bit != 0
            val action =
                when {
                    pressed && !held -> 0
                    !pressed && held -> 2
                    pressed && moved -> 1
                    else -> continue
                }
            if (emit(action, 32 + i, x, y)) active = if (pressed) active or bit else active and bit.inv()
        }
    }
}
