package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.library.GameSystem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DualScreenTest {
    @Test
    fun directLandscapeRequiresBothMeasuredDimensions() {
        val glass = DualGlass(true, true, 800f, 360f, true)
        assertEquals(true, glass.measured)
        assertEquals(false, glass.copy(width = 0f).measured)
        assertEquals(false, glass.copy(height = Float.NaN).measured)
        assertEquals(false, glass.copy(width = Float.POSITIVE_INFINITY).measured)
    }

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun consoleAndCartridgeChoicesResolveOnlyToSupportedVariables() {
        val store = DisplaySettingsStore(folder.root)
        val seen = mutableSetOf<String>()
        for (system in listOf("nds", "3ds")) {
            val console = DualScreen.namespace(system)
            val choices = setOf("Auto", "Stacked", "Side-by-side")
            val game = "$system-test"
            store.setEngineOption(null, console, DualScreen.LAYOUT, "Stacked", choices)
            store.setEngineOption(game, console, DualScreen.LAYOUT, "Auto", choices)
            for (config in GameSystem.findById(system).systemCoreConfigs) {
                val options = DisplayEngineOptions.authoritativeOptions(config)
                val option = options.firstOrNull { DualScreen.supports(it.key) } ?: continue
                seen.add(option.key)
                val tv = DualGlass(true, false, 1920f, 1080f, true)

                fun selected(
                    id: String,
                    glass: DualGlass,
                ) = DualScreen.variable(store.read(id), system, config, options, glass)?.value
                assertEquals(option.values[0], selected("other", tv))
                assertEquals(option.values[1], selected(game, tv))
                assertEquals(option.values[0], selected(game, tv.copy(landscape = false)))
            }
        }
        assertEquals(setOf("melonds_screen_layout1", "desmume_screens_layout", "citra_layout_option"), seen)
    }
}
