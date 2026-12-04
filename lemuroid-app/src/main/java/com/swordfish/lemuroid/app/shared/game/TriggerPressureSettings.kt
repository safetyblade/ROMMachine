package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.view.KeyEvent

internal class TriggerPressureSettings(
    context: Context,
    private val cartridge: String?,
    private val host: Host,
    private val player: String = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID,
) {
    enum class Host(val key: String, val leftLabel: String, val rightLabel: String) {
        HAKUX("hakux", "LT", "RT"),
        XENIA("xenia", "LT", "RT"),
        ARMSX2("armsx2", "L2", "R2"),
    }

    private val supportedModifiers =
        setOf(
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_THUMBL,
            KeyEvent.KEYCODE_BUTTON_THUMBR,
        )

    private val preferences = context.getSharedPreferences("cartdeck_touch_pressure", Context.MODE_PRIVATE)

    enum class Scope(val label: String) { TOUCH("Touch"), PHYSICAL("Gamepad"), BOTH("Both") }

    enum class Defaults(val label: String) { CARTRIDGE("This game"), CONSOLE("Console"), PLAYER("Player") }

    data class Limit(val percent: Int = 100, val scope: Scope = Scope.TOUCH, val modifier: Int = 0) {
        init {
            require(percent in 5..95 || percent == 100)
        }

        val touch: Int get() = if (scope == Scope.PHYSICAL) 100 else percent
        val physical: Int get() = if (scope == Scope.TOUCH) 100 else percent
    }

    fun canOfferTouchPreset(): Boolean =
        cartridge != null &&
            triggerButtons.all { button ->
                !preferences.contains(key("player.$player.game.$cartridge", button)) &&
                    !preferences.contains(key(cartridge, button)) && limit(button) == Limit()
            }

    fun applyTouchPreset(percent: Int): Boolean {
        val game = cartridge ?: return false
        val limit = Limit(percent)
        if (!canOfferTouchPreset()) return false
        val editor = preferences.edit()
        triggerButtons.forEach { button -> write(editor, key("player.$player.game.$game", button), limit) }
        editor.apply()
        return true
    }

    fun limit(
        button: Int,
        target: Defaults = Defaults.CARTRIDGE,
    ): Limit {
        val playerKey = key("player.$player", button)
        val consoleKey = key("player.$player.console", button)
        val cartridgeKey = cartridge?.let { key("player.$player.game.$it", button) }
        val legacy =
            cartridge?.takeIf {
                player == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
            }?.let { key(it, button) }
        return when (target) {
            Defaults.CARTRIDGE ->
                cartridgeKey?.let(::read) ?: legacy?.let(::read) ?: read(consoleKey) ?: read(playerKey)
            Defaults.CONSOLE -> read(consoleKey) ?: read(playerKey)
            Defaults.PLAYER -> read(playerKey)
        } ?: Limit()
    }

    private fun read(key: String): Limit? {
        if (!preferences.contains(key)) return null
        val percent = preferences.getInt(key, 100).takeIf { it in 5..95 } ?: 100
        val scopeName = preferences.getString("$key.scope", null)
        val scope = Scope.entries.firstOrNull { it.name == scopeName } ?: Scope.TOUCH
        val modifier =
            preferences.getInt("$key.modifier", 0)
                .takeIf { it in supportedModifiers } ?: 0
        return Limit(percent, scope, modifier)
    }

    fun save(
        button: Int,
        limit: Limit,
        target: Defaults = Defaults.CARTRIDGE,
    ) {
        require(limit.modifier == 0 || limit.modifier in supportedModifiers)
        val owner = "player.$player"
        val id =
            when (target) {
                Defaults.CARTRIDGE -> cartridge?.let { "$owner.game.$it" } ?: return
                Defaults.CONSOLE -> "$owner.console"
                Defaults.PLAYER -> owner
            }
        val editor = preferences.edit()
        write(editor, key(id, button), limit)
        editor.apply()
    }

    private fun write(
        editor: android.content.SharedPreferences.Editor,
        key: String,
        limit: Limit,
    ) {
        editor.putInt(
            key,
            limit.percent,
        ).putString("$key.scope", limit.scope.name).putInt("$key.modifier", limit.modifier)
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
        return if (cartridge == "player.$player") "$channel.$cartridge" else "${host.key}.$channel.$cartridge"
    }

    companion object {
        private val triggerButtons = listOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)
    }
}
