package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore.Choices
import com.swordfish.lemuroid.app.shared.game.SmartVisual.Shader
import com.swordfish.lemuroid.app.shared.settings.HDModeQuality
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.libretrodroid.ShaderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartVisualTest {
    @Test fun rendererReceivesTheActualExistingShaderVariants() {
        val gba = GameSystem.findById(SystemID.GBA.dbname)
        val defaults = Choices()
        assertEquals(ShaderConfig.LCD, ShaderChooser.getShaderForSystem(3, defaults, gba))
        assertEquals(ShaderConfig.CRT, ShaderChooser.getShaderForSystem(3, defaults.copy(filter = "crt"), gba))
        assertEquals(
            ShaderConfig.Default,
            ShaderChooser.getShaderForSystem(3, defaults.copy(imageQuality = ImageQuality.ORIGINAL), gba),
        )
        val enhanced = defaults.copy(imageQuality = ImageQuality.ENHANCED)
        assertTrue(ShaderChooser.getShaderForSystem(3, enhanced, gba) is ShaderConfig.CUT)
        assertTrue(ShaderChooser.getShaderForSystem(3, enhanced.copy(quality = 1), gba) is ShaderConfig.CUT2)
        assertTrue(ShaderChooser.getShaderForSystem(3, enhanced.copy(quality = 2), gba) is ShaderConfig.CUT3)
        assertTrue(ShaderChooser.getShaderForSystem(2, enhanced.copy(quality = 2), gba) is ShaderConfig.CUT)
    }

    @Test fun explicitProductLooksSelectDistinctRealShaderConfigurations() {
        val gba = GameSystem.findById(SystemID.GBA.dbname)

        fun look(
            mode: ImageQuality,
            gl: Int = 3,
        ) = ShaderChooser.getShaderForSystem(gl, Choices(imageQuality = mode), gba)

        assertEquals(ShaderConfig.Sharp, look(ImageQuality.SHARP_PIXELS))
        assertEquals(ShaderConfig.CRT, look(ImageQuality.CRT))
        assertEquals(ShaderConfig.LCD, look(ImageQuality.LCD))
        assertTrue(look(ImageQuality.ENHANCED_PLUS) is ShaderConfig.CUT3)
        assertTrue(look(ImageQuality.ENHANCED_PLUS, 2) is ShaderConfig.CUT)
        assertEquals(ShaderConfig.Default, look(ImageQuality.ENHANCED_PLUS, 1))
        val explicit = Choices(imageQuality = ImageQuality.ENHANCED_PLUS, quality = 0, filter = "crt")
        assertTrue(ShaderChooser.getShaderForSystem(3, explicit, gba) is ShaderConfig.CUT3)
    }

    @Test fun authenticTreatmentsHaveDistinctIdsAndSafeHostFallback() {
        val gba = GameSystem.findById(SystemID.GBA.dbname)
        val treatments = AuthenticDisplayBridge.Treatment.entries
        assertEquals(7, treatments.map { it.nativeId }.toSet().size)
        for (mode in ImageQuality.entries) {
            val treatment = AuthenticDisplayBridge.forQuality(mode) ?: continue
            val choices = Choices(imageQuality = mode, displayEffectStrength = 3)
            assertEquals(treatment, SmartVisual.resolve(choices, SystemID.GBA, true, 3).treatment)
            val expected = AuthenticDisplayBridge.config(treatment, 3) ?: ShaderConfig.Default
            assertEquals(expected, ShaderChooser.getShaderForSystem(3, choices, gba))
        }
        assertEquals(
            ShaderConfig.CRT,
            ShaderChooser.getShaderForSystem(3, Choices(imageQuality = ImageQuality.CRT), gba),
        )
    }

    @Test fun conservativeDefaultsUseLCDForHandheldsSharpForPixelsAndPassThroughFor3d() {
        for ((system, expected) in mapOf(
            SystemID.GB to Shader.LCD,
            SystemID.GBC to Shader.LCD,
            SystemID.GBA to Shader.LCD,
            SystemID.NDS to Shader.LCD,
            SystemID.SNES to Shader.SHARP,
            SystemID.PSX to Shader.SHARP,
            SystemID.PSP to Shader.UNFILTERED,
            SystemID.DREAMCAST to Shader.UNFILTERED,
        )) {
            assertEquals(system.name, expected, SmartVisual.resolve(Choices(), system, true, 3).shader)
        }
    }

    @Test fun everySystemKeepsOriginalUnenhancedAndNativeRendererIndependent() {
        for (system in SystemID.entries) {
            val original = Choices(filter = "crt", hd = true, imageQuality = ImageQuality.ORIGINAL)
            assertEquals(Shader.UNFILTERED, SmartVisual.resolve(original, system, true, 3).shader)
            for (mode in ImageQuality.entries) {
                assertEquals(
                    Shader.NATIVE,
                    SmartVisual.resolve(original.copy(imageQuality = mode), system, false, 3).shader,
                )
            }
        }
    }

    @Test fun enhancedHonoursExplicitTiersAndDowngradesByCapability() {
        val enhanced = Choices(quality = 2, imageQuality = ImageQuality.ENHANCED)
        val legacy = enhanced.copy(imageQuality = null, hd = true)
        for (choices in listOf(enhanced, legacy)) {
            assertEquals(
                SmartVisual.Selection(Shader.CUT, HDModeQuality.HIGH),
                SmartVisual.resolve(choices, SystemID.SNES, true, 3),
            )
            assertEquals(
                SmartVisual.Selection(Shader.CUT, HDModeQuality.LOW),
                SmartVisual.resolve(choices, SystemID.SNES, true, 2),
            )
            assertEquals(Shader.UNFILTERED, SmartVisual.resolve(choices, SystemID.SNES, true, 1).shader)
        }
        assertEquals(Shader.LEGACY_FILTER, SmartVisual.resolve(Choices(filter = "crt"), SystemID.GBA, true, 3).shader)
        assertEquals(
            Shader.LCD,
            SmartVisual.resolve(legacy.copy(imageQuality = ImageQuality.AUTOMATIC), SystemID.GBA, true, 3).shader,
        )
    }

    @Test
    fun wiiRecoveryBypassesAllFrontendEffectsWithoutChangingOtherSystems() {
        val wii = GameSystem.findById(SystemID.WII.dbname)
        val gc = GameSystem.findById(SystemID.GAMECUBE.dbname)
        for (mode in ImageQuality.entries) {
            val choices = Choices(imageQuality = mode, hd = true, quality = 2, filter = "crt")
            for (gl in 1..3) {
                assertEquals(ShaderConfig.Default, ShaderChooser.getShaderForSystem(gl, choices, wii))
            }
        }
        assertEquals(
            ShaderConfig.Default,
            ShaderChooser.getShaderForSystem(3, Choices(hd = true, quality = 2, filter = "crt"), wii),
        )
        assertTrue(
            ShaderChooser.getShaderForSystem(3, Choices(imageQuality = ImageQuality.ENHANCED_PLUS), gc)
                is ShaderConfig.CUT3,
        )
        assertTrue(!ShaderChooser.usesLiveShaderUpdates(SystemID.WII))
        assertTrue(ShaderChooser.usesLiveShaderUpdates(SystemID.GAMECUBE))
        assertTrue(ShaderChooser.usesLiveShaderUpdates(SystemID.GBA))
    }
}
