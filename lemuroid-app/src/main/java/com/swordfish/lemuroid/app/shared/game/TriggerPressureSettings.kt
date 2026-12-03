package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.view.KeyEvent

internal class TriggerPressureSettings(
    context: Context,
    private val cartridge: String?,
    private val host: Host,
) {
    enum class Host(val key: String, val leftLabel: String, val rightLabel: String) {
        HAKUX("hakux", "LT", "RT"),
        XENIA("xenia", "LT", "RT"),
        ARMSX2("armsx2", "L2", "R2"),
    }

    private val preferences = context.getSharedPreferences("cartdeck_touch_pressure", Context.MODE_PRIVATE)

    enum class Scope(val label: String) { TOUCH("Touch"), PHYSICAL("Gamepad"), BOTH("Both") }

    data class Limit(val percent: Int = 100, val scope: Scope = Scope.TOUCH) {
        init {
            require(percent in 5..95 || percent == 100)
        }

        val touch: Int get() = if (scope == Scope.PHYSICAL) 100 else percent
        val physical: Int get() = if (scope == Scope.TOUCH) 100 else percent
    }

    fun limit(button: Int): Limit {
        val id = cartridge ?: return Limit()
        val key = key(id, button)
        val percent = preferences.getInt(key, 100).takeIf { it in 5..95 } ?: 100
        val scopeName = preferences.getString("$key.scope", null)
        val scope = Scope.entries.firstOrNull { it.name == scopeName } ?: Scope.TOUCH
        return Limit(percent, scope)
    }

    fun save(
        button: Int,
        limit: Limit,
    ) {
        val id = cartridge ?: return
        val key = key(id, button)
        preferences.edit().putInt(key, limit.percent).putString("$key.scope", limit.scope.name).apply()
    }

    private fun key(
        cartridge: String,
        button: Int,
    ): String {
        val channel =
            when (button) {
                KeyEvent.KEYCODE_BUTTON_L2 -> "lt"
                KeyEvent.KEYCODE_BUTTON_R2 -> "rt"
                else -> error("Unsupported trigger")
            }
        return "${host.key}.$channel.$cartridge"
    }
}
