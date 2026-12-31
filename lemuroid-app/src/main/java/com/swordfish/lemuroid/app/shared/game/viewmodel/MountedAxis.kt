package com.swordfish.lemuroid.app.shared.game.viewmodel

import androidx.compose.ui.geometry.Offset

/** A finger takes temporary ownership of player one's left stick. Retain held physical directions. */
internal class MountedAxis {
    private var touching = false
    private var underlying = Offset.Zero

    fun accept(
        x: Float,
        y: Float,
    ): Boolean {
        underlying = Offset(x, y)
        return !touching
    }

    fun touch(point: Offset?): Offset {
        touching = point != null
        return point ?: underlying
    }

    fun reset(): Boolean {
        val active = touching
        underlying = Offset.Zero
        touching = false
        return active
    }
}
