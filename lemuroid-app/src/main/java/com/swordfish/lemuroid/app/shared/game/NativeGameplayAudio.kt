package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.swordfish.lemuroid.lib.library.SystemID

/** UI-thread volume state for a single native game process. */
internal class NativeGameplayAudio(
    context: Context,
    private val system: SystemID,
    private val cartridge: String?,
    private val setGain: (Int) -> Unit,
) {
    private val appContext = context.applicationContext
    private val store = GameplayAudioSettings(context)
    private val focus = GameplayAudioFocus(context) { apply() }
    var selection by mutableStateOf(store.read(system, cartridge))
        private set
    var available by mutableStateOf(false)
        private set

    fun start(inForeground: Boolean = true) {
        try {
            setGain(0)
            available = true
            if (inForeground) foreground()
        } catch (_: UnsatisfiedLinkError) {
            available = false
            focus.release()
        }
    }

    fun foreground() {
        if (!available) return
        focus.acquire(selection.behaviour)
        apply()
    }

    fun background() {
        if (available) focus.release()
    }

    fun close() {
        background()
        available = false
    }

    fun update(override: GameplayAudio?) {
        if (!available || cartridge == null) return
        selection = override ?: store.inherited(system)
        focus.updateBehaviour(selection.behaviour)
        apply()
        store.save(cartridge, override)
    }

    private fun apply() {
        if (available) {
            val gain = focus.effectivePercent(selection)
            setGain(gain)
            // Void setter: native acknowledgement is not exposed.
            SessionDiagnostics.audio(appContext, gain, acknowledged = null)
        }
    }
}
