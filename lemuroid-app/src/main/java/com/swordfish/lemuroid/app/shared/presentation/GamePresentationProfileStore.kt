package com.swordfish.lemuroid.app.shared.presentation

import android.content.Context
import android.content.SharedPreferences

/**
 * Durable persistence for per-game presentation profiles, following the app's
 * existing SharedPreferences pattern (as in UnifiedSetupStore / CartridgeQuickSetup).
 *
 * The whole profile set lives under one key as a [PresentationProfileCodec]
 * document. Loading goes through [PresentationProfileApplication.load]: a corrupt
 * value produces the global default plus a surfaced recovery state — never a crash —
 * and the corrupt value stays in place until the next successful save replaces it.
 * [save] uses `commit()` and reports its result, so a failed write is visible to the
 * caller instead of silently dropping the user's choices.
 */
class GamePresentationProfileStore(
    private val preferences: SharedPreferences,
) {
    fun load(): PresentationProfileLoad = PresentationProfileApplication.load(preferences.getString(KEY_PROFILES, null))

    /** True only when the value was durably written; false leaves stored state untouched. */
    fun save(profiles: GamePresentationProfiles): Boolean =
        preferences
            .edit()
            .putString(KEY_PROFILES, PresentationProfileCodec.encode(profiles))
            .commit()

    companion object {
        private const val KEY_PROFILES = "game_presentation_profiles_v1"

        fun open(context: Context): GamePresentationProfileStore =
            GamePresentationProfileStore(
                context.getSharedPreferences("cartdeck_game_presentation", Context.MODE_PRIVATE),
            )
    }
}
