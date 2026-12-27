package com.swordfish.lemuroid.app.shared.game.vita

/** A launch can own a session long before its guest has submitted any video. */
internal class VitaStartup {
    enum class Stage(val message: String) {
        ENGINE("Starting the Vita engine…"),
        GUEST("Starting the game…"),
        LAYOUT("Measuring the gameplay surface…"),
        FRAME("Waiting for the first game frame…"),
        PRESENTED("Game frame presented"),
    }

    private var foregroundSince: Long? = null
    private var elapsed = 0L

    fun foreground(now: Long) {
        if (foregroundSince == null) foregroundSince = now
    }

    fun background(now: Long) {
        foregroundSince?.let { elapsed += now - it }
        foregroundSince = null
    }

    fun expired(now: Long): Boolean = elapsed + (foregroundSince?.let { now - it } ?: 0L) >= 90_000L

    fun guestBufferPresented(
        alignedAndRunning: Boolean,
        width: Int,
        height: Int,
        nativePresent: (Int, Int) -> Boolean,
    ): Boolean = alignedAndRunning && width > 0 && height > 0 && nativePresent(width, height)

    fun stage(
        active: Boolean,
        running: Boolean,
        aligned: Boolean,
        presented: Boolean,
    ): Stage =
        when {
            !active -> Stage.ENGINE
            !running -> Stage.GUEST
            !aligned -> Stage.LAYOUT
            !presented -> Stage.FRAME
            else -> Stage.PRESENTED
        }
}
