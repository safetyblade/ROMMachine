package com.swordfish.lemuroid.app.shared.input

import android.content.Context
import android.content.SharedPreferences

/**
 * Durable persistence for named mapping profiles, following the app's existing
 * SharedPreferences pattern (as in UnifiedSetupStore / CartridgeQuickSetup).
 *
 * The whole library lives under one key as a [MappingProfileCodec] document. Loading
 * is total: a missing or corrupt value falls back to
 * [MappingProfileLibraryState.default] — recovery, never a crash — and the corrupt
 * value is left in place until the next successful save replaces it. [save] uses
 * `commit()` and reports its result so the editor flow can honour its contract: a
 * failed persist leaves the previous profile untouched.
 */
class MappingProfileStore(
    private val preferences: SharedPreferences,
) {
    fun load(defaults: List<InputAssignment> = emptyList()): MappingProfileLibraryState =
        MappingProfileCodec.decode(preferences.getString(KEY_PROFILES, null))
            ?: MappingProfileLibraryState.default(defaults)

    /** True only when the value was durably written; false leaves stored state untouched. */
    fun save(state: MappingProfileLibraryState): Boolean =
        preferences
            .edit()
            .putString(KEY_PROFILES, MappingProfileCodec.encode(state))
            .commit()

    companion object {
        private const val KEY_PROFILES = "mapping_profiles_v1"

        fun open(context: Context): MappingProfileStore =
            MappingProfileStore(context.getSharedPreferences("cartdeck_mapping_profiles", Context.MODE_PRIVATE))
    }
}
