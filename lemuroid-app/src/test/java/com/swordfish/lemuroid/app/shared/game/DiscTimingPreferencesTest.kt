package com.swordfish.lemuroid.app.shared.game

import android.content.SharedPreferences
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscTimingPreferencesTest {
    @Test
    fun defaultProfileIsAccurateTiming() {
        assertEquals(
            DiscSpeedProfile.ACCURATE_TIMING,
            DiscTimingResolution.resolveProfile(gameProfile = null, systemProfile = null),
        )
    }

    @Test
    fun fastLoadingOnlyWhenExplicitlyStored() {
        assertEquals(
            DiscSpeedProfile.FAST_LOADING,
            DiscTimingResolution.resolveProfile(gameProfile = null, systemProfile = DiscSpeedProfile.FAST_LOADING),
        )
        assertEquals(
            DiscSpeedProfile.FAST_LOADING,
            DiscTimingResolution.resolveProfile(
                gameProfile = DiscSpeedProfile.FAST_LOADING,
                systemProfile = DiscSpeedProfile.ACCURATE_TIMING,
            ),
        )
    }

    @Test
    fun gameProfileWinsOverSystemProfile() {
        assertEquals(
            DiscSpeedProfile.ACCURATE_TIMING,
            DiscTimingResolution.resolveProfile(
                gameProfile = DiscSpeedProfile.ACCURATE_TIMING,
                systemProfile = DiscSpeedProfile.FAST_LOADING,
            ),
        )
    }

    @Test
    fun readAheadDefaultsOffAndGameValueWins() {
        assertFalse(DiscTimingResolution.resolveReadAhead(gameEnabled = null, systemEnabled = null))
        assertTrue(DiscTimingResolution.resolveReadAhead(gameEnabled = null, systemEnabled = true))
        assertFalse(DiscTimingResolution.resolveReadAhead(gameEnabled = false, systemEnabled = true))
        assertTrue(DiscTimingResolution.resolveReadAhead(gameEnabled = true, systemEnabled = false))
    }

    @Test
    fun fastLoadingWarningNamesTheRisk() {
        assertTrue(DiscTimingPreferences.FAST_LOADING_WARNING.contains("Fast loading can break"))
        assertTrue(DiscTimingPreferences.FAST_LOADING_WARNING.contains("disc timing"))
    }

    @Test
    fun persistenceDefaultsToAccurateTimingAndReadAheadOff() {
        val preferences = DiscTimingPreferences(FakeSharedPreferences())
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, preferences.discSpeedProfile(SystemID.PSX, 1))
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, preferences.systemDiscSpeedProfile(SystemID.PSX))
        assertFalse(preferences.isReadAheadEnabled(SystemID.PSX, 1))
        assertFalse(preferences.isSystemReadAheadEnabled(SystemID.PSX))
    }

    @Test
    fun persistenceGameOverrideBeatsSystemValue() {
        val preferences = DiscTimingPreferences(FakeSharedPreferences())
        assertTrue(preferences.setSystemProfile(SystemID.PSX, DiscSpeedProfile.ACCURATE_TIMING))
        assertTrue(preferences.setGameProfile(SystemID.PSX, 7, DiscSpeedProfile.FAST_LOADING))
        assertEquals(DiscSpeedProfile.FAST_LOADING, preferences.discSpeedProfile(SystemID.PSX, 7))
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, preferences.discSpeedProfile(SystemID.PSX, 8))
        assertTrue(preferences.isGameOverrideSet(SystemID.PSX, 7))
        assertFalse(preferences.isGameOverrideSet(SystemID.PSX, 8))
    }

    @Test
    fun persistenceSystemValueUsedWhenNoGameOverride() {
        val preferences = DiscTimingPreferences(FakeSharedPreferences())
        assertTrue(preferences.setSystemProfile(SystemID.PSX, DiscSpeedProfile.FAST_LOADING))
        assertEquals(DiscSpeedProfile.FAST_LOADING, preferences.discSpeedProfile(SystemID.PSX, 3))
        assertEquals(DiscSpeedProfile.FAST_LOADING, preferences.systemDiscSpeedProfile(SystemID.PSX))
        assertTrue(preferences.isSystemOverrideSet(SystemID.PSX))
    }

    @Test
    fun persistenceRestoreGameDefaultReturnsResolutionToSystemValue() {
        val preferences = DiscTimingPreferences(FakeSharedPreferences())
        preferences.setSystemProfile(SystemID.PSX, DiscSpeedProfile.FAST_LOADING)
        preferences.setGameProfile(SystemID.PSX, 5, DiscSpeedProfile.ACCURATE_TIMING)
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, preferences.discSpeedProfile(SystemID.PSX, 5))
        assertTrue(preferences.restoreGameDefault(SystemID.PSX, 5))
        assertFalse(preferences.isGameOverrideSet(SystemID.PSX, 5))
        assertEquals(DiscSpeedProfile.FAST_LOADING, preferences.discSpeedProfile(SystemID.PSX, 5))
        assertTrue(preferences.restoreSystemDefault(SystemID.PSX))
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, preferences.discSpeedProfile(SystemID.PSX, 5))
    }

    @Test
    fun persistenceReadAheadToggleAndRestoreDefaults() {
        val preferences = DiscTimingPreferences(FakeSharedPreferences())
        assertFalse(preferences.isReadAheadEnabled(SystemID.PSX, 2))
        assertTrue(preferences.setSystemReadAhead(SystemID.PSX, true))
        assertTrue(preferences.isReadAheadEnabled(SystemID.PSX, 2))
        assertTrue(preferences.isSystemReadAheadEnabled(SystemID.PSX))
        assertTrue(preferences.setGameReadAhead(SystemID.PSX, 2, false))
        assertTrue(preferences.isGameReadAheadOverrideSet(SystemID.PSX, 2))
        assertFalse(preferences.isReadAheadEnabled(SystemID.PSX, 2))
        assertTrue(preferences.isReadAheadEnabled(SystemID.PSX, 4))
        assertTrue(preferences.restoreGameReadAheadDefault(SystemID.PSX, 2))
        assertFalse(preferences.isGameReadAheadOverrideSet(SystemID.PSX, 2))
        assertTrue(preferences.isReadAheadEnabled(SystemID.PSX, 2))
        assertTrue(preferences.restoreSystemReadAheadDefault(SystemID.PSX))
        assertFalse(preferences.isReadAheadEnabled(SystemID.PSX, 2))
    }

    @Test
    fun verifiedOwnershipIsRequiredAndRowReuseCannotTransferAnOverride() {
        val prefs = DiscTimingPreferences(FakeSharedPreferences())
        val ps2 = SystemID.PLAYSTATION_2
        prefs.setGameProfile(ps2, 7, DiscSpeedProfile.FAST_LOADING)
        prefs.setGameReadAhead(ps2, 7, true)
        assertFalse(prefs.migrateVerified(ps2, 7, "new", "old"))
        assertFalse(prefs.migrateVerified(ps2, 7, "new", null))
        assertTrue(prefs.migrateVerified(ps2, 7, "old", "old"))
        assertFalse(prefs.migrateVerified(ps2, 7, "old", "old"))
        assertEquals(DiscSpeedProfile.FAST_LOADING, prefs.requested(ps2, "old").timing)
        assertTrue(prefs.requested(ps2, "old").readAhead)
        assertEquals(DiscTimingPreferences.Request(), prefs.requested(ps2, "new"))
        assertEquals(DiscTimingPreferences.Request(), prefs.requested(SystemID.PSX, "old"))
    }

    /** In memory [SharedPreferences] for JVM tests. Editor writes land on commit or apply. */
    private class FakeSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(
            key: String?,
            defValue: String?,
        ): String? = values[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(
            key: String?,
            defValue: Int,
        ): Int = values[key] as? Int ?: defValue

        override fun getLong(
            key: String?,
            defValue: Long,
        ): Long = values[key] as? Long ?: defValue

        override fun getFloat(
            key: String?,
            defValue: Float,
        ): Float = values[key] as? Float ?: defValue

        override fun getBoolean(
            key: String?,
            defValue: Boolean,
        ): Boolean = values[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(
                key: String?,
                value: String?,
            ): SharedPreferences.Editor = apply { pending[key!!] = value }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = apply { pending[key!!] = values?.toSet() }

            override fun putInt(
                key: String?,
                value: Int,
            ): SharedPreferences.Editor = apply { pending[key!!] = value }

            override fun putLong(
                key: String?,
                value: Long,
            ): SharedPreferences.Editor = apply { pending[key!!] = value }

            override fun putFloat(
                key: String?,
                value: Float,
            ): SharedPreferences.Editor = apply { pending[key!!] = value }

            override fun putBoolean(
                key: String?,
                value: Boolean,
            ): SharedPreferences.Editor = apply { pending[key!!] = value }

            override fun remove(key: String?): SharedPreferences.Editor =
                apply {
                    removals.add(key!!)
                    pending.remove(key)
                }

            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

            override fun commit(): Boolean {
                if (clearAll) values.clear()
                removals.forEach { values.remove(it) }
                values.putAll(pending)
                return true
            }

            override fun apply() {
                commit()
            }
        }
    }
}
