package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.content.SharedPreferences
import com.swordfish.lemuroid.lib.library.SystemID

/** Disc speed behaviour for disc based systems. Accurate timing is always the safe default. */
enum class DiscSpeedProfile {
    ACCURATE_TIMING,
    FAST_LOADING,
}

/**
 * Pure resolution rules for [DiscTimingPreferences], kept free of Android types so they can be
 * unit tested on the JVM. A game value wins over the system value, and fast loading is only
 * ever resolved when it was explicitly stored as an opt in.
 */
object DiscTimingResolution {
    fun resolveProfile(
        gameProfile: DiscSpeedProfile?,
        systemProfile: DiscSpeedProfile?,
    ): DiscSpeedProfile = gameProfile ?: systemProfile ?: DiscSpeedProfile.ACCURATE_TIMING

    fun resolveReadAhead(
        gameEnabled: Boolean?,
        systemEnabled: Boolean?,
    ): Boolean = gameEnabled ?: systemEnabled ?: false
}

/**
 * User controlled disc timing selection. Games play with accurate disc timing unless the
 * player explicitly opts a game, or a whole system, into fast loading.
 *
 * The selection is a playback preference only. It does not change a game's library or
 * database identity.
 */
class DiscTimingPreferences(
    private val preferences: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences("cartdeck_disc_timing_v1", Context.MODE_PRIVATE),
    )

    data class Request(val timing: DiscSpeedProfile = DiscSpeedProfile.ACCURATE_TIMING, val readAhead: Boolean = false)

    // Numeric rows can be reused on reindex. The legacy store has no owner receipt.
    // Only an independently verified row-to-cartridge mapping permits migration.
    private fun prefix(
        system: SystemID,
        cartridgeId: String,
    ): String {
        require(cartridgeId.isNotBlank())
        return "v2_${system.dbname}_${cartridgeId}_"
    }

    fun requested(
        system: SystemID,
        cartridgeId: String,
    ): Request {
        val key = prefix(system, cartridgeId)
        return Request(
            storedProfile(key + "profile") ?: DiscSpeedProfile.ACCURATE_TIMING,
            storedBoolean(key + "ahead") ?: false,
        )
    }

    fun store(
        system: SystemID,
        cartridgeId: String,
        request: Request,
    ): Boolean {
        val key = prefix(system, cartridgeId)
        return preferences.edit().putString(key + "profile", request.timing.name)
            .putBoolean(key + "ahead", request.readAhead).commit()
    }

    fun migrateVerified(
        system: SystemID,
        row: Int,
        cartridgeId: String,
        previousOwner: String?,
    ): Boolean {
        if (previousOwner != cartridgeId || row <= 0) return false
        val key = prefix(system, cartridgeId)
        if (preferences.contains(key + "profile") || preferences.contains(key + "ahead")) return false
        val profile = storedProfile(gamePreferenceKey(system, row))
        val ahead = storedBoolean(gameReadAheadKey(system, row))
        if (profile == null && ahead == null) return false
        return store(system, cartridgeId, Request(profile ?: DiscSpeedProfile.ACCURATE_TIMING, ahead ?: false))
    }

    // v1 compatibility only. Do not use row IDs or inherited acceleration on the launch path.
    fun discSpeedProfile(
        systemId: SystemID,
        gameId: Int,
    ): DiscSpeedProfile =
        DiscTimingResolution.resolveProfile(
            storedProfile(gamePreferenceKey(systemId, gameId)),
            storedProfile(systemPreferenceKey(systemId)),
        )

    fun systemDiscSpeedProfile(systemId: SystemID): DiscSpeedProfile =
        storedProfile(systemPreferenceKey(systemId)) ?: DiscSpeedProfile.ACCURATE_TIMING

    fun isGameOverrideSet(
        systemId: SystemID,
        gameId: Int,
    ): Boolean = preferences.contains(gamePreferenceKey(systemId, gameId))

    fun isSystemOverrideSet(systemId: SystemID): Boolean = preferences.contains(systemPreferenceKey(systemId))

    fun setSystemProfile(
        systemId: SystemID,
        profile: DiscSpeedProfile,
    ): Boolean = preferences.edit().putString(systemPreferenceKey(systemId), profile.name).commit()

    fun setGameProfile(
        systemId: SystemID,
        gameId: Int,
        profile: DiscSpeedProfile,
    ): Boolean = preferences.edit().putString(gamePreferenceKey(systemId, gameId), profile.name).commit()

    fun restoreSystemDefault(systemId: SystemID): Boolean =
        preferences.edit().remove(systemPreferenceKey(systemId)).commit()

    fun restoreGameDefault(
        systemId: SystemID,
        gameId: Int,
    ): Boolean = preferences.edit().remove(gamePreferenceKey(systemId, gameId)).commit()

    fun isReadAheadEnabled(
        systemId: SystemID,
        gameId: Int,
    ): Boolean =
        DiscTimingResolution.resolveReadAhead(
            storedBoolean(gameReadAheadKey(systemId, gameId)),
            storedBoolean(systemReadAheadKey(systemId)),
        )

    fun isSystemReadAheadEnabled(systemId: SystemID): Boolean =
        preferences.getBoolean(systemReadAheadKey(systemId), false)

    fun isGameReadAheadOverrideSet(
        systemId: SystemID,
        gameId: Int,
    ): Boolean = preferences.contains(gameReadAheadKey(systemId, gameId))

    fun setSystemReadAhead(
        systemId: SystemID,
        enabled: Boolean,
    ): Boolean = preferences.edit().putBoolean(systemReadAheadKey(systemId), enabled).commit()

    fun setGameReadAhead(
        systemId: SystemID,
        gameId: Int,
        enabled: Boolean,
    ): Boolean = preferences.edit().putBoolean(gameReadAheadKey(systemId, gameId), enabled).commit()

    fun restoreSystemReadAheadDefault(systemId: SystemID): Boolean =
        preferences.edit().remove(systemReadAheadKey(systemId)).commit()

    fun restoreGameReadAheadDefault(
        systemId: SystemID,
        gameId: Int,
    ): Boolean = preferences.edit().remove(gameReadAheadKey(systemId, gameId)).commit()

    private fun storedProfile(key: String): DiscSpeedProfile? =
        preferences.getString(key, null)?.let { stored ->
            DiscSpeedProfile.values().firstOrNull { it.name == stored }
        }

    private fun storedBoolean(key: String): Boolean? =
        if (preferences.contains(key)) preferences.getBoolean(key, false) else null

    private fun systemPreferenceKey(systemId: SystemID) = "profile_system_${systemId.dbname}"

    private fun gamePreferenceKey(
        systemId: SystemID,
        gameId: Int,
    ) = "profile_game_${systemId.dbname}_$gameId"

    private fun systemReadAheadKey(systemId: SystemID) = "read_ahead_system_${systemId.dbname}"

    private fun gameReadAheadKey(
        systemId: SystemID,
        gameId: Int,
    ) = "read_ahead_game_${systemId.dbname}_$gameId"

    companion object {
        const val FAST_LOADING_WARNING: String =
            "Fast loading can break games that depend on disc timing. Cutscenes may play at the " +
                "wrong speed and textures may corrupt. Use accurate timing if a game misbehaves."
    }
}
