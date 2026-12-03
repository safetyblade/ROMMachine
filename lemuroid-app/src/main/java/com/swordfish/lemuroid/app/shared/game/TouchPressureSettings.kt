package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.view.KeyEvent

internal class TouchPressureSettings(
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

    fun limit(button: Int): Int =
        cartridge?.let { preferences.getInt(key(it, button), 100) }
            ?.takeIf { it in 5..95 } ?: 100

    fun save(
        button: Int,
        percent: Int,
    ) {
        require(percent in 5..95 || percent == 100)
        val id = cartridge ?: return
        preferences.edit().putInt(key(id, button), percent).apply()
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
