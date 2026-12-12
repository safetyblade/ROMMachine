package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import android.content.SharedPreferences

/**
 * Lightweight persisted freshness memory for GEM discovery (Stage 3C.01).
 *
 * Remembers recently shown work keys per discovery mode and advances a persisted
 * session seed on each visit so reopening GEM does not deterministically restart
 * on the same opening titles (such as GTA IV).
 */
internal class GemDiscoveryFreshnessStore(
    private val preferences: SharedPreferences,
) {
    fun nextSessionSeed(): Long {
        val counter = preferences.getLong(KEY_SESSION_COUNTER, 0L) + 1L
        preferences.edit().putLong(KEY_SESSION_COUNTER, counter).apply()
        val salt = System.currentTimeMillis() xor (counter * 0x9E3779B97F4A7C15UL.toLong())
        return if (salt == 0L) counter else salt
    }

    fun recentlyShown(mode: GemDiscoveryMode): Set<String> {
        val raw = preferences.getString(recentKey(mode), "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split('\n').mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() } }.toSet()
    }

    fun allRecentlyShown(): Map<GemDiscoveryMode, Set<String>> =
        GemDiscoveryMode.entries.associateWith { recentlyShown(it) }

    fun recordShown(
        mode: GemDiscoveryMode,
        workKeys: Collection<String>,
    ) {
        if (workKeys.isEmpty()) return
        val existing =
            preferences.getString(recentKey(mode), "").orEmpty()
                .split('\n')
                .mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() } }
                .toMutableList()
        for (key in workKeys) {
            val cleaned = key.replace('\n', ' ').trim()
            if (cleaned.isEmpty()) continue
            existing.remove(cleaned)
            existing.add(cleaned)
        }
        val trimmed =
            if (existing.size > MAX_RECENT_PER_MODE) {
                existing.takeLast(MAX_RECENT_PER_MODE)
            } else {
                existing
            }
        preferences.edit().putString(recentKey(mode), trimmed.joinToString("\n")).apply()
    }

    private fun recentKey(mode: GemDiscoveryMode): String = "recent_${mode.name}"

    companion object {
        private const val PREFS_NAME = "cartdeck-gem-freshness"
        private const val KEY_SESSION_COUNTER = "session_counter"
        private const val MAX_RECENT_PER_MODE = 60

        fun open(context: Context): GemDiscoveryFreshnessStore =
            GemDiscoveryFreshnessStore(
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
            )
    }
}
