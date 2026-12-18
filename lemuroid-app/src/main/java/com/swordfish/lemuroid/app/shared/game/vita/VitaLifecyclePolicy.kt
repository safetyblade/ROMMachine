package com.swordfish.lemuroid.app.shared.game.vita

/** Vita has one gameplay port and must never route input to an inactive session. */
internal object VitaLifecyclePolicy {
    // Android screenshot tools can steal focus or pause the window. Keep the last
    // presentation intact while independently revoking every gameplay input.
    fun retainDeck(
        running: Boolean,
        presented: Boolean,
        menuOpen: Boolean,
        quitting: Boolean,
    ): Boolean = !quitting && (running || presented || menuOpen)

    fun allowsGameplay(
        resumed: Boolean,
        focused: Boolean,
        running: Boolean,
        quitting: Boolean,
        menuOpen: Boolean,
        nativeAcceptsInput: Boolean,
    ): Boolean = resumed && focused && running && !quitting && !menuOpen && nativeAcceptsInput

    fun selectedDevice(devices: List<Pair<Int, Int?>>): Int? = devices.firstOrNull { (_, port) -> port == 0 }?.first

    fun acceptsController(
        selected: Int?,
        device: Int,
    ): Boolean = selected != null && selected == device

    fun acceptsKeyDown(
        alreadyHeld: Boolean,
        repeatCount: Int,
    ): Boolean = alreadyHeld || repeatCount == 0
}
