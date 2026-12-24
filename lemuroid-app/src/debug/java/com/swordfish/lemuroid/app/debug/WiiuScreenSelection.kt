package com.swordfish.lemuroid.app.debug

/** Cemu exposes a cycle key. Only advance after a different native frame mask confirms the previous pulse. */
internal data class WiiuScreenSelection(
    val target: Int = 0,
    val visited: Int = 0,
    val staleFrames: Int = 0,
    val unavailable: Boolean = false,
) {
    fun observe(
        mask: Int,
        pulse: () -> Unit,
    ): WiiuScreenSelection {
        if (target !in 1..3) return this
        if (mask == target) return WiiuScreenSelection()
        val bit = if (mask in 1..3) 1 shl mask else 0
        if (bit == 0 || visited and bit != 0) {
            return if (staleFrames >= 49) {
                WiiuScreenSelection(unavailable = true)
            } else {
                copy(staleFrames = staleFrames + 1)
            }
        }
        pulse()
        return copy(visited = visited or bit, staleFrames = 0)
    }
}
