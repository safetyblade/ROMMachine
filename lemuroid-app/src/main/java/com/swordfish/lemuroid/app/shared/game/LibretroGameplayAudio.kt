package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.os.SystemClock
import com.swordfish.lemuroid.lib.library.SystemID

/** Connects the active Activity to the patched output sink. Older host builds retain legacy mute. */
internal class LibretroGameplayAudio(
    context: Context,
    private val system: SystemID,
    private val cartridge: String,
) {
    private val appContext = context.applicationContext
    private val settings = GameplayAudioSettings(context)
    private val session = SystemClock.elapsedRealtimeNanos().coerceAtLeast(1)
    private val focus = GameplayAudioFocus(context, ::apply)
    private var selection = settings.read(system, cartridge)

    val available =
        try {
            System.loadLibrary("libretrodroid")
            nativeGain(session, 0, true)
        } catch (_: UnsatisfiedLinkError) {
            false
        }

    val muted: Boolean get() = selection.muted

    fun foreground() {
        if (!available) return
        selection = settings.read(system, cartridge)
        focus.acquire(selection.behaviour)
        apply()
    }

    fun background() {
        if (available) focus.release()
    }

    fun close() {
        if (!available) return
        focus.release()
        nativeGain(session, -1, false)
    }

    fun setMuted(muted: Boolean) {
        selection = selection.copy(muted = muted)
        settings.save(cartridge, selection)
        apply()
    }

    private fun apply() {
        if (available) {
            val gain = focus.effectivePercent(selection)
            val applied = nativeGain(session, gain, false)
            SessionDiagnostics.audio(appContext, gain, applied)
        }
    }

    private external fun nativeGain(
        session: Long,
        percent: Int,
        begin: Boolean,
    ): Boolean
}
