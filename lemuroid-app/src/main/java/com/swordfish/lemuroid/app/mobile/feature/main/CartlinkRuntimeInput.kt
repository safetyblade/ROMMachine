package com.swordfish.lemuroid.app.mobile.feature.main

import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Local-only post-forward observations. No subscriber may consume or inject emulator input. */
internal class CartlinkRuntimeInput(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    data class Event(
        val sequence: Long,
        val epoch: Long,
        val atMs: Long,
        val port: Int,
        val kind: String,
        val code: Int,
        val down: Boolean? = null,
        val x: Float? = null,
        val y: Float? = null,
    )

    private val stream =
        MutableSharedFlow<Event>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<Event> = stream.asSharedFlow()
    private var enabled = false
    private var sequence = 0L
    private var epoch = 0L
    private val axes = mutableMapOf<Pair<Int, Int>, Pair<Float, Float>>()
    private val held = mutableSetOf<Pair<Int, Int>>()

    @Synchronized
    fun configure(value: Boolean) {
        if (enabled == value) return
        enabled = value
        reset()
    }

    @Synchronized
    fun reset() {
        axes.clear()
        held.clear()
        epoch++
        stream.tryEmit(Event(++sequence, epoch, clock(), 0, "reset", 0))
    }

    @Synchronized
    fun button(
        port: Int,
        code: Int,
        action: Int,
    ) {
        if (!enabled || port !in 0..3 || action !in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) return
        val key = port to code
        val down = action == KeyEvent.ACTION_DOWN
        if (down && !held.add(key)) return
        if (!down && !held.remove(key)) return
        stream.tryEmit(Event(++sequence, epoch, clock(), port, "button", code, down))
    }

    @Synchronized
    fun motion(
        port: Int,
        source: Int,
        x: Float,
        y: Float,
    ) {
        if (!enabled || port !in 0..3 || !x.isFinite() || !y.isFinite()) return
        val pair = x.coerceIn(-1f, 1f) to y.coerceIn(-1f, 1f)
        if (axes.put(port to source, pair) == pair) return
        stream.tryEmit(Event(++sequence, epoch, clock(), port, "axis", source, x = pair.first, y = pair.second))
    }
}
