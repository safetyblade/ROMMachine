package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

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

    fun read(cartridge: String?): Selection {
        if (cartridge.isNullOrBlank()) return Selection()
        val primary = preferences.getInt("$cartridge.primary", KeyEvent.KEYCODE_BUTTON_A)
        return Selection(
            preferences.getBoolean("$cartridge.enabled", false),
            primary.takeIf { it in PRIMARY_KEYS } ?: KeyEvent.KEYCODE_BUTTON_A,
            preferences.getInt("$cartridge.sensitivity", 45).coerceIn(25, 100),
            preferences.getBoolean("$cartridge.invertX", false),
            preferences.getBoolean("$cartridge.invertY", false),
        )
    }

    fun save(
        cartridge: String,
        selection: Selection,
    ): Boolean {
        if (cartridge.isBlank() || selection.primary !in PRIMARY_KEYS || selection.sensitivity !in 25..100) {
            return false
        }
        return preferences.edit()
            .putBoolean("$cartridge.enabled", selection.enabled)
            .putInt("$cartridge.primary", selection.primary)
            .putInt("$cartridge.sensitivity", selection.sensitivity)
            .putBoolean("$cartridge.invertX", selection.invertX)
            .putBoolean("$cartridge.invertY", selection.invertY)
            .commit()
    }

    companion object {
        val PRIMARY_KEYS = MotionArcCapabilityRegistry.wiiRelativePointer.actions.map { it.keyCode }.toSet()
    }
}
