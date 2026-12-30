package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.SystemCoreConfig

/** Dimensions are the measured glass after cutouts, controller panels and utility rail. */
internal data class DualGlass(
    val landscape: Boolean,
    val virtual: Boolean,
    val width: Float,
    val height: Float,
    val controlsFit: Boolean,
) {
    val measured: Boolean
        get() = width.isFinite() && height.isFinite() && width > 0 && height > 0

    fun sideBySide(
        threeDS: Boolean,
        requested: String,
        clipped: Boolean = false,
    ): Boolean {
        if (requested == "Stacked") return false
        if (requested == "Side-by-side" && !landscape) return !virtual || controlsFit
        if (!clipped || requested != "Auto") {
            if (!landscape) return false
            if (!virtual) return true
            if (!controlsFit) return false
        }
        if (!measured) return false
        // Both panels have equal native heights. Citra's top panel is wider.
        val top = if (threeDS) 400f else 256f
        val bottom = if (threeDS) 320f else 256f
        val rows = if (threeDS) 240f else 192f
        val horizontal = minOf(width / (top + bottom), height / rows)
        val vertical = minOf(width / top, height / (2 * rows))
        // Sum the actual panel pixels, excluding the unused strip beside the 3DS lower screen.
        val pixels = (top + bottom) * rows
        return pixels * horizontal * horizontal >= pixels * vertical * vertical * 1.05f
    }
}

internal object DualScreen {
    const val LAYOUT = "layout"
    const val ORIENTATION = "orientation"
    val orientations = listOf("Auto", "Force Portrait", "Force Landscape")
    private val keys = setOf("melonds_screen_layout1", "desmume_screens_layout", "citra_layout_option")

    fun supports(key: String) = key in keys

    fun namespace(system: String) = "$system:dual"

    fun hybrid(value: String) = value.contains("hybrid", ignoreCase = true)

    fun label(value: String): String =
        when (value) {
            "top-bottom", "top/bottom", "Default Top-Bottom Screen" -> "Stacked"
            "left-right", "left/right", "Side by Side" -> "Side-by-side"
            else -> value
        }

    fun selection(
        snapshot: DisplaySettingsStore.Snapshot,
        system: String,
        engine: String,
        key: String,
    ): String {
        val field = "${namespace(system)}:$LAYOUT"
        val legacy = "$engine:$key"
        val own = snapshot.own.engineOptions
        val inherited = snapshot.effective.engineOptions
        return label(own[field] ?: own[legacy] ?: inherited[field] ?: inherited[legacy] ?: "Auto")
    }

    fun variable(
        snapshot: DisplaySettingsStore.Snapshot,
        system: String,
        config: SystemCoreConfig,
        options: List<DisplayEngineOptions.Option>,
        glass: DualGlass,
    ): CoreVariable? {
        val option = options.firstOrNull { supports(it.key) } ?: return null
        val engine = DisplayEngineOptions.namespace(system, config)
        val choice = selection(snapshot, system, engine, option.key)
        val requested = choice
        val explicit = option.values.firstOrNull { hybrid(it) && it == requested }
        val side =
            glass.sideBySide(
                option.key == "citra_layout_option",
                requested,
                clipped = com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped,
            )
        val target = if (side) "Side-by-side" else "Stacked"
        val value = explicit ?: option.values.firstOrNull { label(it) == target } ?: return null
        return CoreVariable(option.key, value)
    }
}
