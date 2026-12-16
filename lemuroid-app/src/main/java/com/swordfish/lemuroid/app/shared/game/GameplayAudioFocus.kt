package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Owns one foreground gameplay focus request. All callbacks run on the UI thread. */
internal class GameplayAudioFocus(context: Context, private val onGainChanged: () -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null
    private var focusGain = 0
    private var activeBehaviour: GameplayAudioBehaviour? = null
    private var legacyListener: AudioManager.OnAudioFocusChangeListener? = null

    private fun focusChanged(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> setGain(100)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setGain(25)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS -> setGain(0)
        }
    }

    fun effectivePercent(settings: GameplayAudio): Int = settings.effectivePercent * focusGain / 100

    @Suppress("DEPRECATION")
    fun acquire(behaviour: GameplayAudioBehaviour = GameplayAudioBehaviour.MIX) {
        if (activeBehaviour == behaviour) return
        release()
        activeBehaviour = behaviour
        if (behaviour != GameplayAudioBehaviour.GAME_PRIORITY) {
            setGain(if (behaviour == GameplayAudioBehaviour.MIX) 100 else 0)
            return
        }
        if (manager == null) return
        if (Build.VERSION.SDK_INT < 26) {
            lateinit var owner: AudioManager.OnAudioFocusChangeListener
            owner =
                AudioManager.OnAudioFocusChangeListener { change ->
                    if (legacyListener === owner) focusChanged(change)
                }
            legacyListener = owner
            if (manager.requestAudioFocus(owner, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            ) {
                setGain(100)
            } else {
                legacyListener = null
                activeBehaviour = null
            }
            return
        }
        val attributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        lateinit var owner: AudioFocusRequest
        owner =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({ change ->
                    if (request === owner) focusChanged(change)
                }, Handler(Looper.getMainLooper()))
                .build()
        request = owner
        when (manager.requestAudioFocus(owner)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> setGain(100)
            AudioManager.AUDIOFOCUS_REQUEST_FAILED -> {
                request = null
                activeBehaviour = null
            }
        }
    }

    fun updateBehaviour(behaviour: GameplayAudioBehaviour) {
        if (activeBehaviour != null) acquire(behaviour)
    }

    @Suppress("DEPRECATION")
    fun release() {
        activeBehaviour = null
        if (Build.VERSION.SDK_INT >= 26) {
            val previous = request
            request = null
            previous?.let { manager?.abandonAudioFocusRequest(it) }
        } else {
            val previous = legacyListener
            legacyListener = null
            previous?.let { manager?.abandonAudioFocus(it) }
        }
        setGain(0)
    }

    private fun setGain(percent: Int) {
        if (focusGain == percent) return
        focusGain = percent
        onGainChanged()
    }
}
