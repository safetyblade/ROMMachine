package com.swordfish.lemuroid.app.shared.game.pc

import android.content.Context

/**
 * Android storage adapter for PcJourneyProgressRepository: one
 * SharedPreferences entry per cartridge, holding the PcJourneyProgressCodec
 * encoding. Preferences are the established lightweight store for this layer
 * (compare GemRatingLocalStore's discovery/shelf preferences); the codec owns
 * the format, this class only owns where the string lives.
 */
class PcJourneyProgressStore(
    context: Context,
) : PcJourneyProgressStorage {
    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun read(cartridgeId: String): String? = preferences.getString(key(cartridgeId), null)

    override fun write(
        cartridgeId: String,
        encoded: String,
    ) {
        preferences.edit().putString(key(cartridgeId), encoded).apply()
    }

    override fun remove(cartridgeId: String) {
        preferences.edit().remove(key(cartridgeId)).apply()
    }

    private fun key(cartridgeId: String): String = "journey:$cartridgeId"

    companion object {
        private const val PREFERENCES_NAME = "pc_journey_progress_v1"

        fun repository(context: Context): PcJourneyProgressRepository =
            PcJourneyProgressRepository(PcJourneyProgressStore(context))
    }
}
