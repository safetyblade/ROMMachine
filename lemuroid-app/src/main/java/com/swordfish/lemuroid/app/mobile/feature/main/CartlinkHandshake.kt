package com.swordfish.lemuroid.app.mobile.feature.main

/** Providers accept one transferred port and immediately remove their window listener.
 * A retry must not invalidate a delayed acknowledgement on an earlier port.
 */
internal class CartlinkHandshake<T : Any>(private val close: (T) -> Unit) {
    private val pending = mutableListOf<T>()
    private var active: T? = null

    fun offer(channel: T): Boolean {
        if (active != null || pending.size >= 4) return false
        pending.add(channel)
        return true
    }

    fun accept(
        channel: T,
        ready: Boolean,
    ): Boolean {
        if (active != null) return active === channel
        if (!ready || pending.none { it === channel }) return false
        active = channel
        pending.filterNot { it === channel }.forEach(close)
        pending.clear()
        return true
    }

    fun dispose() {
        pending.forEach(close)
        pending.clear()
        active?.let(close)
        active = null
    }
}
