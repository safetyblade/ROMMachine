package com.swordfish.lemuroid.app.shared.game.xbox360

import android.content.Context
import android.view.KeyEvent

internal class XeniaTouchPressureSettings(context: Context, private val cartridge: String?) {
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
                else -> error("Unsupported Xenia trigger")
            }
        return "xenia.$channel.$cartridge"
    }
}
