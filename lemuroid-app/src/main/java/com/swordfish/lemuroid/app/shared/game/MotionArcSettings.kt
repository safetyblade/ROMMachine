package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.json.JSONException
import org.json.JSONObject

/** A separate, opt-in Wii control solution. Never rewrites Standard layout, pointer or mappings. */
internal class MotionArcSettings(context: Context) {
    private val preferences = context.getSharedPreferences("cartdeck_motionarc_v1", Context.MODE_PRIVATE)

    data class Selection(
        val enabled: Boolean = false,
        val primary: Int = KeyEvent.KEYCODE_BUTTON_A,
        val sensitivity: Int = 45,
        val invertX: Boolean = false,
        val invertY: Boolean = false,
    ) {
        fun active(
            system: SystemID,
            controller: TouchControllerID?,
        ): Boolean =
            enabled &&
                MotionArcCapabilityRegistry.resolve(
                    system,
                    controller,
                    MotionArcCapabilityRegistry.Host.DOLPHIN_LIBRETRO,
                ) != null
    }

    fun read(cartridge: String?): Selection =
        synchronized(writeLock) {
            if (cartridge.isNullOrBlank()) return@synchronized Selection()
            val stored = record(cartridge)
            stored?.let(::decode)?.let { return@synchronized it }

            val legacy = readLegacy(cartridge)
            val hasLegacy = preferences.contains("$cartridge.enabled")
            if (hasLegacy && !preferences.contains(recordKey(cartridge))) {
                writeRecord(cartridge, legacy)
            }
            legacy
        }

    fun save(
        cartridge: String,
        selection: Selection,
    ): Boolean =
        synchronized(writeLock) {
            if (cartridge.isBlank() || selection.primary !in PRIMARY_KEYS || selection.sensitivity !in 25..100) {
                return@synchronized false
            }
            val stored = record(cartridge)
            if (stored != null && stored.optInt("version") > RECORD_VERSION) return@synchronized false
            writeRecord(cartridge, selection)
        }

    private fun readLegacy(cartridge: String): Selection {
        val primary = preferences.getInt("$cartridge.primary", KeyEvent.KEYCODE_BUTTON_A)
        return Selection(
            preferences.getBoolean("$cartridge.enabled", false),
            primary.takeIf { it in PRIMARY_KEYS } ?: KeyEvent.KEYCODE_BUTTON_A,
            preferences.getInt("$cartridge.sensitivity", 45).coerceIn(25, 100),
            preferences.getBoolean("$cartridge.invertX", false),
            preferences.getBoolean("$cartridge.invertY", false),
        )
    }

    private fun record(cartridge: String): JSONObject? =
        preferences.getString(recordKey(cartridge), null)?.let {
            try {
                JSONObject(it)
            } catch (_: JSONException) {
                null
            }
        }

    private fun decode(record: JSONObject): Selection? {
        if (record.optInt("version") != RECORD_VERSION) return null
        val action = actions.firstOrNull { it.id == record.optString("action") } ?: return null
        val sensitivity = record.optInt("sensitivity")
        if (sensitivity !in 25..100) return null
        return try {
            Selection(
                enabled = record.getBoolean("enabled"),
                primary = action.keyCode,
                sensitivity = sensitivity,
                invertX = record.getBoolean("invertX"),
                invertY = record.getBoolean("invertY"),
            )
        } catch (_: JSONException) {
            null
        }
    }

    private fun writeRecord(
        cartridge: String,
        selection: Selection,
    ): Boolean {
        val action = actions.first { it.keyCode == selection.primary }
        // The version and migrated values share one preference transaction.
        val record =
            JSONObject()
                .put("version", RECORD_VERSION)
                .put("enabled", selection.enabled)
                .put("action", action.id)
                .put("sensitivity", selection.sensitivity)
                .put("invertX", selection.invertX)
                .put("invertY", selection.invertY)
        return preferences.edit().putString(recordKey(cartridge), record.toString()).commit()
    }

    private fun recordKey(cartridge: String): String = "$cartridge.selection"

    companion object {
        private const val RECORD_VERSION = 1
        private val writeLock = Any()
        private val actions = MotionArcCapabilityRegistry.wiiRelativePointer.actions
        val PRIMARY_KEYS = actions.map { it.keyCode }.toSet()
    }
}
