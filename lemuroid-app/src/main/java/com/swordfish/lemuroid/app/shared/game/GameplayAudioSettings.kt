package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile

internal enum class GameplayAudioBehaviour(val label: String) {
    MIX("Mix audio"),
    GAME_PRIORITY("Game priority"),
    EXTERNAL_PRIORITY("External audio priority"),
}

internal data class GameplayAudio(
    val volume: Int = 100,
    val muted: Boolean = false,
    val behaviour: GameplayAudioBehaviour = GameplayAudioBehaviour.MIX,
) {
    init {
        require(volume in 0..100)
    }

    val effectivePercent: Int get() = if (muted || behaviour == GameplayAudioBehaviour.EXTERNAL_PRIORITY) 0 else volume
}

internal class GameplayAudioSettings(
    context: Context,
    player: String = PlayerProfile.LEGACY_OWNER_ID,
) {
    private val preferences = context.getSharedPreferences("cartdeck_gameplay_audio", Context.MODE_PRIVATE)
    private val prefix = "player.${player.length}.$player."

    fun playerDefault(): GameplayAudio = read("default") ?: GameplayAudio()

    fun resetDefault(system: SystemID?) = write(system?.let { "system.${it.dbname}" } ?: "default", null)

    fun inherited(system: SystemID): GameplayAudio = read("system.${system.dbname}") ?: playerDefault()

    fun read(
        system: SystemID,
        cartridge: String?,
    ): GameplayAudio = cartridge?.let { read("cartridge.$it") } ?: inherited(system)

    fun save(
        cartridge: String,
        settings: GameplayAudio?,
    ) {
        write("cartridge.$cartridge", settings)
    }

    fun saveDefault(
        system: SystemID?,
        settings: GameplayAudio,
    ) {
        write(system?.let { "system.${it.dbname}" } ?: "default", settings)
    }

    private fun write(
        target: String,
        settings: GameplayAudio?,
    ) {
        val key = prefix + target
        val edit = preferences.edit()
        if (settings == null) {
            edit.remove(key).remove("$key.behaviour")
        } else {
            edit.putInt(key, settings.volume + if (settings.muted) 101 else 0)
            edit.putString("$key.behaviour", settings.behaviour.name)
        }
        edit.apply()
    }

    private fun read(key: String): GameplayAudio? =
        preferences.getInt(prefix + key, -1).takeIf { it in 0..201 }?.let {
            val behaviour = preferences.getString(prefix + key + ".behaviour", null)
            GameplayAudio(
                it % 101,
                it >= 101,
                GameplayAudioBehaviour.entries.firstOrNull { mode -> mode.name == behaviour }
                    ?: GameplayAudioBehaviour.MIX,
            )
        }
}
