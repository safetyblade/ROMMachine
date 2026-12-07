package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.libretrodroid.Variable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DisplayEngineOptionsTest {
    @Test fun graphicsCategoriesRecogniseConfiguredCoreKeysWithoutInventingCapabilities() {
        val category = DisplayEngineOptions.GraphicsCategory.RESOLUTION
        val resolutionKeys =
            listOf(
                "ppsspp_internal_resolution",
                "reicast_internal_resolution",
                "dolphin_efb_scale",
                "citra_resolution_factor",
                "play_res_multi",
            )
        for (key in resolutionKeys) {
            assertEquals(category, DisplayEngineOptions.graphicsCategory(key))
        }
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.TEXTURES,
            DisplayEngineOptions.graphicsCategory("ppsspp_texture_scaling_level"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.EDGES,
            DisplayEngineOptions.graphicsCategory("renderer_msaa"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.FILTERING,
            DisplayEngineOptions.graphicsCategory("play_bilinear_filtering"),
        )
        assertEquals(null, DisplayEngineOptions.graphicsCategory("dolphin_cpu_core"))
    }

    @Test fun psxEnhancedResolutionRequiresExactActiveCoreReport() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val config = GameSystem.findById("psx").systemCoreConfigs.first()
        val catalogue = DisplayEngineOptions(context)
        val namespace = DisplayEngineOptions.namespace("psx", config)
        val key = DisplayEngineOptions.PSX_ENHANCED_RESOLUTION
        assertEquals(DisplayEngineOptions.GraphicsCategory.RESOLUTION, DisplayEngineOptions.graphicsCategory(key))
        val entries =
            catalogue.record(
                namespace,
                config,
                arrayOf(
                    Variable(key, "disabled", "Enhanced Resolution; disabled|enabled"),
                    Variable("pcsx_rearmed_neon_enhancement_no_main", "disabled", "Speed hack; disabled|enabled"),
                ),
            )
        assertEquals(listOf(key), entries.map { it.key })
        assertEquals(listOf("Native", "2× native"), entries.single().labels)
        assertEquals(emptyList<DisplayEngineOptions.Option>(), catalogue.record(namespace, config, emptyArray()))
        assertEquals(entries, catalogue.read(namespace))
    }

    @Test fun catalogueContainsOnlyActuallyReportedAndExposedDisplayChoices() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val config = GameSystem.findById("nds").systemCoreConfigs.first()
        val catalogue = DisplayEngineOptions(context)
        val namespace = DisplayEngineOptions.namespace("nds", config)
        val entries =
            catalogue.record(
                namespace,
                config,
                arrayOf(
                    Variable("desmume_screens_layout", "top/bottom", "Layout; top/bottom|left/right"),
                    Variable("desmume_frameskip", "1", "Frameskip; 0|1|2"),
                    Variable("unexposed_widescreen", "disabled", "Wide; enabled|disabled"),
                ),
            )
        assertEquals(listOf("desmume_screens_layout"), entries.map { it.key })
        assertEquals(listOf("top/bottom", "left/right"), entries.single().values)
        assertEquals(entries, catalogue.read(namespace))
        assertEquals(emptyList<DisplayEngineOptions.Option>(), catalogue.read("another:core"))
        assertFalse(DisplayEngineOptions.isDisplayKey("melonds_jit_enable"))
        assertTrue(DisplayEngineOptions.isDisplayKey("ppsspp_internal_resolution"))
        assertTrue(DisplayEngineOptions.isDisplayKey("renderer_texture_filter"))
        assertTrue(DisplayEngineOptions.isDisplayKey("renderer_anisotropic_filtering"))
    }
}
