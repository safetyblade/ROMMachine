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
    @Test fun runtimeFlycastOptionsSurviveRestartAndStayCartridgeLocal() {
        val config =
            com.swordfish.lemuroid.lib.library.NativeGameSystems.configurations().first {
                it.id == com.swordfish.lemuroid.lib.library.SystemID.DREAMCAST
            }.systemCoreConfigs.first()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val options = DisplayEngineOptions(context)
        val key = "reicast_threaded_rendering"
        val namespace = DisplayEngineOptions.namespace("dc", config)
        val reported =
            options.record(
                namespace,
                config,
                arrayOf(
                    Variable(key, "disabled", "Threaded rendering; disabled|enabled"),
                    Variable("reicast_vblank_pacing", "enabled", "VBlank pacing; disabled|enabled"),
                    Variable("reicast_widescreen_cheats", "disabled", "Widescreen cheats; disabled|enabled"),
                ),
            )
        assertEquals(3, reported.size)
        assertTrue(reported.all { it.restartRequired })
        assertEquals(DisplayEngineOptions.GraphicsCategory.PERFORMANCE, DisplayEngineOptions.graphicsCategory(key))
        val store = DisplaySettingsStore(context)
        store.setEngineOption("dc-1", namespace, key, "enabled", reported.first { it.key == key }.values.toSet())

        fun overrides(id: String) =
            DisplayEngineOptions(
                context,
            ).startupOverrides(namespace, config, store.read(id).effective)
        assertEquals("enabled", overrides("dc-1").single { it.key == key }.value)
        assertFalse(overrides("dc-2").any { it.key == key })
        assertEquals("disabled", config.defaultSettings.single { it.key == key }.value)
        assertEquals("enabled", config.defaultSettings.single { it.key == "reicast_vblank_pacing" }.value)
    }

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

    @Test fun psxModernCoreDiscoversAndPersistsGraphicsAndProvidesPreGameplayCapabilities() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val modernConfig =
            GameSystem.findById("psx").systemCoreConfigs.first()
                .copy(coreID = com.swordfish.lemuroid.lib.library.CoreID.PCSX_REARMED_MODERN)
        val catalogue = DisplayEngineOptions(context)
        val namespace = DisplayEngineOptions.namespace("psx", modernConfig)

        // Pre-gameplay authoritative capabilities are immediately available before first launch.
        val beforeLaunch = catalogue.readEffective(namespace, modernConfig)
        assertTrue(beforeLaunch.any { it.key == DisplayEngineOptions.PSX_ENHANCED_RESOLUTION })
        assertTrue(beforeLaunch.any { it.key == DisplayEngineOptions.PSX_ENHANCED_TEXTURE_FIXUP })
        assertTrue(beforeLaunch.any { it.key == DisplayEngineOptions.PSX_DITHERING })
        assertTrue(beforeLaunch.any { it.key == DisplayEngineOptions.PSX_OVERSCAN })

        // Live core discovery records PCSX_REARMED_MODERN without excluding the modern CoreID.
        val recorded =
            catalogue.record(
                namespace,
                modernConfig,
                arrayOf(
                    Variable(
                        DisplayEngineOptions.PSX_ENHANCED_RESOLUTION,
                        "disabled",
                        "(GPU) Enhanced Resolution; disabled|enabled",
                    ),
                    Variable(
                        DisplayEngineOptions.PSX_ENHANCED_TEXTURE_FIXUP,
                        "enabled",
                        "(GPU) Enhanced Resolution Texture Adjustment; disabled|enabled",
                    ),
                    Variable(
                        DisplayEngineOptions.PSX_DITHERING,
                        "enabled",
                        "Dithering Pattern; disabled|enabled|force",
                    ),
                    Variable(
                        "pcsx_rearmed_neon_enhancement_no_main",
                        "disabled",
                        "Speed Hack; disabled|enabled",
                    ),
                ),
            )
        assertEquals(
            listOf(
                DisplayEngineOptions.PSX_ENHANCED_RESOLUTION,
                DisplayEngineOptions.PSX_ENHANCED_TEXTURE_FIXUP,
                DisplayEngineOptions.PSX_DITHERING,
            ),
            recorded.map { it.key },
        )
        // Reopening DisplayEngineOptions simulates app restart persistence.
        val reopened = DisplayEngineOptions(context)
        assertTrue(reopened.hasDiscovered(namespace))
        assertEquals(recorded, reopened.readEffective(namespace, modernConfig))

        // Startup overrides validate and pass saved Modern Graphics choices to GLRetroViewData.
        val savedChoices =
            DisplaySettingsStore.Choices(
                engineOptions =
                    mapOf(
                        "$namespace:${DisplayEngineOptions.PSX_ENHANCED_RESOLUTION}" to "enabled",
                        "$namespace:${DisplayEngineOptions.PSX_DITHERING}" to "disabled",
                        "$namespace:${DisplayEngineOptions.PSX_ENHANCED_TEXTURE_FIXUP}" to "invalid_value",
                    ),
            )
        val overrides = reopened.startupOverrides(namespace, modernConfig, savedChoices)
        assertEquals(
            mapOf(
                DisplayEngineOptions.PSX_ENHANCED_RESOLUTION to "enabled",
                DisplayEngineOptions.PSX_DITHERING to "disabled",
            ),
            overrides.associate { it.key to it.value },
        )
    }

    @Test fun n64PspDreamcastDolphinCategoriesAndRestartMetadataAreClassified() {
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.RESOLUTION,
            DisplayEngineOptions.graphicsCategory("mupen64plus-43screensize"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.EDGES,
            DisplayEngineOptions.graphicsCategory("mupen64plus-FXAA"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.FILTERING,
            DisplayEngineOptions.graphicsCategory("mupen64plus-BilinearMode"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.EDGES,
            DisplayEngineOptions.graphicsCategory("dolphin_anti_aliasing"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.FILTERING,
            DisplayEngineOptions.graphicsCategory("dolphin_max_anisotropy"),
        )
        assertEquals(
            DisplayEngineOptions.GraphicsCategory.TEXTURES,
            DisplayEngineOptions.graphicsCategory("reicast_texupscale"),
        )
        assertTrue(DisplayEngineOptions.isPresentationKey("mupen64plus-aspect"))
        assertTrue(DisplayEngineOptions.isPresentationKey("play_presentation_mode"))
        assertTrue(DisplayEngineOptions.isDisplayKey("gambatte_gbc_color_correction"))
        assertTrue(DisplayEngineOptions.isDisplayKey("mgba_color_correction"))

        val n64Config = GameSystem.findById("n64").systemCoreConfigs.first()
        val n64Authoritative = DisplayEngineOptions.authoritativeOptions(n64Config)
        assertTrue(n64Authoritative.first { it.key == "mupen64plus-43screensize" }.restartRequired)
        assertFalse(n64Authoritative.first { it.key == "mupen64plus-BilinearMode" }.restartRequired)
    }
}
