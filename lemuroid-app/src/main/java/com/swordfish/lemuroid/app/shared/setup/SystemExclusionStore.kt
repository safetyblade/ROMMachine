package com.swordfish.lemuroid.app.shared.setup

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Durable persistence for B2-03 system exclusions, following the app's existing
 * SharedPreferences pattern. A missing or corrupt value loads as no exclusions, so
 * a damaged preference can never leave systems hidden with no way back.
 */
class SystemExclusionStore(
    private val preferences: SharedPreferences,
) {
    fun load(): SystemExclusionState =
        SystemExclusionCodec.decode(preferences.getString(KEY_STATE, null)) ?: SystemExclusionState()

    /** Visibility is a view projection, never a library index or delete operation. */
    fun observe(): Flow<SystemExclusionState> =
        callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == KEY_STATE) trySend(load())
                }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            trySend(load())
            awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    fun save(state: SystemExclusionState) {
        preferences.edit().putString(KEY_STATE, SystemExclusionCodec.encode(state)).apply()
    }

    companion object {
        private const val KEY_STATE = "excluded_systems"

        fun open(context: Context): SystemExclusionStore =
            SystemExclusionStore(context.getSharedPreferences("cartdeck_system_management", Context.MODE_PRIVATE))
    }
}
