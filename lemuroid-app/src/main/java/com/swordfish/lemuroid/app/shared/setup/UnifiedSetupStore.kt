package com.swordfish.lemuroid.app.shared.setup

import android.content.Context
import android.content.SharedPreferences

/**
 * Durable persistence for Unified Setup, following the app's existing
 * SharedPreferences pattern (as in CartridgeQuickSetup). The in-progress draft and
 * the completed record are stored under separate keys: a cancelled or interrupted
 * session can resume from its draft, and finishing setup replaces the draft with the
 * record. Corrupt values decode to null and are treated as absent (recovery, B2-01).
 */
class UnifiedSetupStore(
    private val preferences: SharedPreferences,
) {
    fun loadDraft(): SetupDraft? = UnifiedSetupCodec.decodeDraft(preferences.getString(KEY_DRAFT, null))

    fun saveDraft(draft: SetupDraft) {
        preferences.edit().putString(KEY_DRAFT, UnifiedSetupCodec.encodeDraft(draft)).apply()
    }

    fun loadRecord(): SetupRecord? = UnifiedSetupCodec.decodeRecord(preferences.getString(KEY_RECORD, null))

    fun saveRecord(record: SetupRecord) {
        preferences
            .edit()
            .putString(KEY_RECORD, UnifiedSetupCodec.encodeRecord(record))
            .remove(KEY_DRAFT)
            .remove(KEY_SKIPPED)
            .remove(KEY_GUIDANCE_REVIEWED)
            .apply()
    }

    fun clearDraft() {
        preferences.edit().remove(KEY_DRAFT).apply()
    }

    fun skipSetup() {
        preferences.edit().putBoolean(KEY_SKIPPED, true).apply()
    }

    fun finishGuidance() {
        preferences.edit().putBoolean(KEY_GUIDANCE_REVIEWED, true).apply()
    }

    val shouldOfferSetup: Boolean
        get() =
            !isCompleted &&
                !preferences.getBoolean(KEY_SKIPPED, false) &&
                !preferences.getBoolean(KEY_GUIDANCE_REVIEWED, false)

    val isCompleted: Boolean
        get() = loadRecord() != null

    companion object {
        private const val KEY_DRAFT = "unified_setup_draft"
        private const val KEY_RECORD = "unified_setup_record"
        private const val KEY_SKIPPED = "unified_setup_skipped"
        private const val KEY_GUIDANCE_REVIEWED = "unified_setup_guidance_reviewed"

        fun open(context: Context): UnifiedSetupStore =
            UnifiedSetupStore(context.getSharedPreferences("cartdeck_unified_setup", Context.MODE_PRIVATE))
    }
}
