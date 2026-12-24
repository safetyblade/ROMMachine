package com.swordfish.lemuroid.app.debug

/** Cemu exposes a cycle key. Only advance after a different native frame mask confirms the previous pulse. */
internal data class WiiuScreenSelection(val target: Int = 0, val visited: Int = 0) {
    fun observe(
        mask: Int,
        pulse: () -> Unit,
    ): WiiuScreenSelection {
        if (mask !in 1..3 || target !in 1..3) return this
        if (mask == target) return WiiuScreenSelection()
        val bit = 1 shl mask
        if (visited and bit != 0) return this
        pulse()
        return copy(visited = visited or bit)
    }
}
