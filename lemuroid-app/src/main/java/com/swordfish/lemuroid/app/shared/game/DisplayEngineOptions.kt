package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.util.AtomicFile
import com.swordfish.lemuroid.app.shared.coreoptions.CoreOption
import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.libretrodroid.Variable
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Authoritative pre-gameplay and runtime-verified display capabilities for Libretro cores.
 * Only keys verified in the pinned core binaries or exposed by SystemCoreConfig are surfaced.
 */
class DisplayEngineOptions(private val context: Context) {
    @Serializable data class Option(
        val key: String,
        val title: String,
        val values: List<String>,
        val labels: List<String>,
        val restartRequired: Boolean = false,
    )

    enum class GraphicsCategory(val title: String, val detail: String) {
        LIGHTING("Lighting and colour", "Higher precision can change the original shading or dithering."),
        PERFORMANCE("Performance", "Threading and frame pacing"),
        WIDESCREEN(
            "Widescreen",
            "Native aspect, game patches and geometry hacks are separate. Patches only affect supported titles.",
        ),
        RESOLUTION("HD 3D", "Internal rendering resolution"),
        TEXTURES("HD Textures", "Texture scaling and enhancement"),
        EDGES("Edge Quality", "Anti-aliasing"),
        FILTERING("Texture Clarity", "Texture filtering and colour clarity"),
    }

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun file(namespace: String): File {
        @Suppress("DEPRECATION")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        val hash =
            MessageDigest.getInstance("SHA-256").digest("$version:$namespace".toByteArray())
                .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "cartdeck/display-capabilities/$hash.json")
    }

    fun hasDiscovered(namespace: String): Boolean {
        val target = file(namespace)
        return target.exists() || File(target.path + ".bak").exists()
    }

    fun read(namespace: String): List<Option> =
        runCatching {
            AtomicFile(file(namespace)).openRead().use { json.decodeFromString<List<Option>>(it.reader().readText()) }
        }.getOrDefault(emptyList())

    /**
     * Returns live-discovered capabilities for [namespace] when the installed core has already
     * reported them, or the pinned binary-verified authoritative capabilities before first launch.
     */
    fun readEffective(
        namespace: String,
        config: SystemCoreConfig?,
    ): List<Option> {
        if (hasDiscovered(namespace)) return read(namespace)
        return config?.let { authoritativeOptions(it) }.orEmpty()
    }

    /**
     * Resolves valid saved SmartVisual core variables for [namespace] to apply at startup
     * (before retro_load_game) or on resume.
     */
    fun startupOverrides(
        namespace: String,
        config: SystemCoreConfig,
        display: DisplaySettingsStore.Choices,
    ): List<CoreVariable> {
        val known = readEffective(namespace, config)
        return known.mapNotNull { option ->
            val saved = display.engineOptions["$namespace:${option.key}"]
            saved?.takeIf { it in option.values }?.let { CoreVariable(option.key, it) }
        }
    }

    fun record(
        namespace: String,
        config: SystemCoreConfig,
        variables: Array<Variable>,
    ): List<Option> {
        // A core may not have registered its variables when the view first resumes.
        // An empty early report must not overwrite a previously discovered same-build catalogue.
        if (variables.isEmpty()) return emptyList()
        val exposed = (config.exposedSettings + config.exposedAdvancedSettings).associateBy { it.key }
        val authoritative = authoritativeOptions(config).associateBy { it.key }
        val options =
            variables.mapNotNull { variable ->
                val core =
                    runCatching { CoreOption.fromLibretroDroidVariable(variable) }.getOrNull()
                        ?: return@mapNotNull null
                val known = authoritative[core.variable.key]
                if (known != null) {
                    val reportedValues = core.optionValues
                    val filteredPairs =
                        known.values.zip(known.labels).filter { (value, _) -> value in reportedValues } +
                            reportedValues.filter { DualScreen.supports(known.key) && DualScreen.hybrid(it) }
                                .map { it to it }
                    if (filteredPairs.isNotEmpty()) {
                        return@mapNotNull Option(
                            key = known.key,
                            title = known.title,
                            values = filteredPairs.map { it.first },
                            labels = filteredPairs.map { it.second },
                            restartRequired = known.restartRequired,
                        )
                    }
                    // If the core reported valid values outside our subset, preserve the core's
                    // exact reported values rather than dropping a live capability.
                    if (reportedValues.isNotEmpty()) {
                        val labelByValue = known.values.zip(known.labels).toMap()
                        return@mapNotNull Option(
                            key = known.key,
                            title = known.title,
                            values = reportedValues,
                            labels = reportedValues.map { labelByValue[it] ?: friendlyLabel(it) },
                            restartRequired = known.restartRequired,
                        )
                    }
                    return@mapNotNull null
                }
                val setting = exposed[core.variable.key] ?: return@mapNotNull null
                if (!isDisplayKey(setting.key)) return@mapNotNull null
                val exposedOption = com.swordfish.lemuroid.app.shared.coreoptions.LemuroidCoreOption(setting, core)
                Option(
                    key = setting.key,
                    title = exposedOption.getDisplayName(context),
                    values = exposedOption.getEntriesValues(),
                    labels = exposedOption.getEntries(context),
                    restartRequired = isRestartRequiredKey(setting.key),
                )
            }.filter { it.values.isNotEmpty() }
        val target = file(namespace)
        check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
        val atomic = AtomicFile(target)
        val output = atomic.startWrite()
        try {
            output.write(json.encodeToString(options).toByteArray())
            atomic.finishWrite(output)
        } catch (
            error: Throwable,
        ) {
            atomic.failWrite(output)
            throw error
        }
        return options
    }

    companion object {
        const val PSX_ENHANCED_RESOLUTION = "pcsx_rearmed_neon_enhancement_enable"
        const val PSX_ENHANCED_TEXTURE_FIXUP = "pcsx_rearmed_neon_enhancement_tex_adj_v2"
        const val PSX_DITHERING = "pcsx_rearmed_dithering"
        const val PSX_OVERSCAN = "pcsx_rearmed_show_overscan"

        fun namespace(
            system: String,
            config: SystemCoreConfig,
        ) = "$system:${config.coreID.name}"

        /**
         * Binary-verified authoritative display options for CARTDECK's pinned Libretro cores.
         * Every key and value matches the exact pinned upstream source / shipped ARM64 ELF.
         */
        fun authoritativeOptions(config: SystemCoreConfig): List<Option> =
            when (config.coreID) {
                CoreID.PCSX_REARMED, CoreID.PCSX_REARMED_MODERN ->
                    listOf(
                        Option(
                            key = PSX_ENHANCED_RESOLUTION,
                            title = "Enhanced resolution",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Native", "2× native"),
                            restartRequired = false,
                        ),
                        Option(
                            key = PSX_ENHANCED_TEXTURE_FIXUP,
                            title = "Enhanced resolution texture fixup",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                        Option(
                            key = PSX_DITHERING,
                            title = "PS1 colour dithering",
                            values = listOf("disabled", "enabled", "force"),
                            labels = listOf("Off", "Authentic", "Always on"),
                            restartRequired = false,
                        ),
                        Option(
                            key = PSX_OVERSCAN,
                            title = "Horizontal overscan",
                            values = listOf("disabled", "auto", "hack"),
                            labels = listOf("Cropped", "Show overscan", "Widescreen border"),
                            restartRequired = false,
                        ),
                    )
                CoreID.MUPEN64_PLUS_NEXT ->
                    listOf(
                        Option(
                            key = "mupen64plus-43screensize",
                            title = "Internal 4:3 resolution",
                            values = listOf("320x240", "640x480", "960x720", "1280x960"),
                            labels = listOf("Native (320×240)", "2× (640×480)", "3× (960×720)", "4× (1280×960)"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "mupen64plus-FXAA",
                            title = "FXAA anti-aliasing",
                            values = listOf("0", "1"),
                            labels = listOf("Off", "On"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "mupen64plus-BilinearMode",
                            title = "Texture filtering",
                            values = listOf("standard", "3point"),
                            labels = listOf("Standard", "Authentic N64 3-point"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "mupen64plus-aspect",
                            title = "Aspect ratio",
                            values = listOf("4:3", "16:9", "16:9 adjusted"),
                            labels = listOf("Original (4:3)", "Widescreen (16:9)", "Widescreen hack (16:9)"),
                            restartRequired = true,
                        ),
                    )
                CoreID.PPSSPP, CoreID.PPSSPP_MODERN ->
                    listOf(
                        Option(
                            key = "ppsspp_internal_resolution",
                            title = "Rendering resolution",
                            values = listOf("480x272", "960x544", "1440x816", "1920x1088"),
                            labels = listOf("Native (1×)", "2× (960×544)", "3× (1440×816)", "4× (1920×1088)"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "ppsspp_texture_scaling_level",
                            title = "Texture upscaling",
                            values = listOf("disabled", "2x", "3x", "4x", "5x"),
                            labels = listOf("Off", "2×", "3×", "4×", "5×"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "ppsspp_texture_scaling_type",
                            title = "Texture upscale style",
                            values = listOf("xbrz", "hybrid", "bicubic", "hybrid_bicubic"),
                            labels = listOf("xBRZ", "Hybrid", "Bicubic", "Hybrid + Bicubic"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "ppsspp_texture_deposterize",
                            title = "Reduce texture banding",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "ppsspp_texture_anisotropic_filtering",
                            title = "Anisotropic filtering",
                            values = listOf("disabled", "2x", "4x", "8x", "16x"),
                            labels = listOf("Off", "2×", "4×", "8×", "16×"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "ppsspp_texture_filtering",
                            title = "Texture filtering",
                            values = listOf("Auto", "Nearest", "Linear", "Auto max quality"),
                            labels = listOf("Auto", "Nearest (sharp)", "Linear (smooth)", "Auto max quality"),
                            restartRequired = false,
                        ),
                    )
                CoreID.FLYCAST_MODERN ->
                    listOf(
                        Option(
                            key = "reicast_internal_resolution",
                            title = "Internal resolution",
                            values = listOf("640x480", "800x600", "960x720", "1280x960"),
                            labels =
                                listOf("Native (640×480)", "1.25× (800×600)", "1.5× (960×720)", "2× (1280×960)"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "reicast_texupscale",
                            title = "xBRZ texture upscaling",
                            values = listOf("1", "2", "4"),
                            labels = listOf("Off", "2×", "4×"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "reicast_anisotropic_filtering",
                            title = "Anisotropic filtering",
                            values = listOf("off", "2", "4", "8", "16"),
                            labels = listOf("Off", "2×", "4×", "8×", "16×"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "reicast_mipmapping",
                            title = "Mipmapping",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "reicast_threaded_rendering",
                            title = "Threaded rendering",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "reicast_vblank_pacing",
                            title = "VBlank pacing",
                            values = listOf("enabled", "disabled"),
                            labels = listOf("On", "Off"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "reicast_widescreen_cheats",
                            title = "Game-specific widescreen patches",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "reicast_widescreen_hack",
                            title = "Widescreen geometry hack",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                    )
                CoreID.DOLPHIN_MODERN ->
                    listOf(
                        Option(
                            key = "dolphin_efb_scale",
                            title = "Internal resolution",
                            values = listOf("1", "2", "3"),
                            labels = listOf("Native (1×)", "2× (720p target)", "3× (1080p target)"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_anti_aliasing",
                            title = "Anti-aliasing",
                            values = listOf("0", "1", "2"),
                            labels = listOf("Off", "2× MSAA", "4× MSAA"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_pixel_lighting",
                            title = "Per-pixel lighting",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Original lighting", "Per-pixel · higher GPU load"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_force_true_color",
                            title = "Colour precision",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Original dithering", "24-bit colour"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_force_texture_filtering_mode",
                            title = "Texture filtering",
                            values = listOf("0", "1", "2"),
                            labels = listOf("Game default", "Nearest · crisp", "Linear · smooth"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_max_anisotropy",
                            title = "Anisotropic filtering",
                            values = listOf("0", "1", "2", "3", "4"),
                            labels = listOf("Off (1×)", "2×", "4×", "8×", "16×"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_widescreen",
                            title = "Wii system widescreen",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Standard (4:3)", "Wide (16:9)"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "dolphin_aspect_ratio",
                            title = "Aspect ratio",
                            values = listOf("0", "1", "2"),
                            labels = listOf("Auto", "Force wide (16:9)", "Force standard (4:3)"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "dolphin_widescreen_hack",
                            title = "Widescreen geometry hack",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                    )
                CoreID.CITRA ->
                    listOf(
                        Option(
                            key = "citra_resolution_factor",
                            title = "Internal resolution",
                            values = listOf("1x (Native)", "2x", "3x", "4x"),
                            labels = listOf("Native (1×)", "2×", "3×", "4×"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "citra_texture_sampling",
                            title = "Texture sampling",
                            values = listOf("Game Controlled", "Nearest Neighbor", "Linear"),
                            labels = listOf("Game default", "Nearest (sharp)", "Linear (smooth)"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "citra_layout_option",
                            title = "Dual-screen layout",
                            values = listOf("Default Top-Bottom Screen", "Side by Side"),
                            labels = listOf("Top / Bottom", "Side by Side"),
                            restartRequired = false,
                        ),
                    )
                CoreID.DESMUME ->
                    listOf(
                        Option(
                            key = "desmume_internal_resolution",
                            title = "Internal 3D resolution",
                            values = listOf("256x192", "512x384", "768x576", "1024x768"),
                            labels = listOf("Native (1×)", "2× (512×384)", "3× (768×576)", "4× (1024×768)"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "desmume_gfx_texture_scaling",
                            title = "xBRZ texture scaling",
                            values = listOf("1", "2", "4"),
                            labels = listOf("Off (1×)", "2×", "4×"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "desmume_gfx_texture_smoothing",
                            title = "Texture smoothing",
                            values = listOf("disabled", "enabled"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "desmume_screens_layout",
                            title = "Dual-screen layout",
                            values = listOf("top/bottom", "left/right"),
                            labels = listOf("Top / Bottom", "Left / Right"),
                            restartRequired = false,
                        ),
                    )
                CoreID.MELONDS ->
                    listOf(
                        Option(
                            key = "melonds_opengl_filtering",
                            title = "Texture filtering",
                            values = listOf("nearest", "linear"),
                            labels = listOf("Nearest (sharp)", "Linear (smooth)"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "melonds_screen_layout1",
                            title = "Dual-screen layout",
                            values = listOf("top-bottom", "left-right"),
                            labels = listOf("Top / Bottom", "Left / Right"),
                            restartRequired = false,
                        ),
                    )
                CoreID.PLAY_MODERN ->
                    listOf(
                        Option(
                            key = "play_res_multi",
                            title = "Internal resolution",
                            values = listOf("1x", "2x", "4x"),
                            labels = listOf("Native (1×)", "2×", "4×"),
                            restartRequired = true,
                        ),
                        Option(
                            key = "play_bilinear_filtering",
                            title = "Bilinear texture filtering",
                            values = listOf("false", "true"),
                            labels = listOf("Off", "On"),
                            restartRequired = false,
                        ),
                        Option(
                            key = "play_presentation_mode",
                            title = "Presentation mode",
                            values = listOf("Fit Screen", "Fill Screen", "Original Size"),
                            labels = listOf("Fit screen", "Fill screen", "Original size"),
                            restartRequired = false,
                        ),
                    )
                else -> emptyList()
            }

        private fun friendlyLabel(raw: String): String =
            when (raw.lowercase()) {
                "disabled", "off", "false" -> "Off"
                "enabled", "on", "true" -> "On"
                else -> raw.replaceFirstChar { it.uppercase() }
            }

        private fun isRestartRequiredKey(key: String): Boolean {
            val normalized = key.lowercase()
            return normalized in
                setOf(
                    "dolphin_efb_scale",
                    "dolphin_anti_aliasing",
                    "dolphin_force_texture_filtering_mode",
                    "dolphin_max_anisotropy",
                    "citra_resolution_factor",
                    "play_res_multi",
                    "reicast_anisotropic_filtering",
                    "mupen64plus-43screensize",
                    "mupen64plus-fxaa",
                    "mupen64plus-aspect",
                    "desmume_internal_resolution",
                    "desmume_gfx_texture_scaling",
                )
        }

        fun graphicsCategory(key: String): GraphicsCategory? {
            if (key in setOf("dolphin_pixel_lighting", "dolphin_force_true_color")) return GraphicsCategory.LIGHTING
            if (key in setOf("reicast_threaded_rendering", "reicast_vblank_pacing"))return GraphicsCategory.PERFORMANCE
            if (key in setOf("reicast_widescreen_cheats", "reicast_widescreen_hack", "dolphin_widescreen_hack")) {
                return GraphicsCategory.WIDESCREEN
            }
            val normalized = key.lowercase()
            return when {
                normalized in
                    setOf(
                        PSX_ENHANCED_RESOLUTION,
                        "dolphin_efb_scale",
                        "citra_resolution_factor",
                        "play_res_multi",
                        "mupen64plus-43screensize",
                        "desmume_internal_resolution",
                    ) ||
                    listOf("internal_resolution", "rendering_resolution", "render_resolution")
                        .any { it in normalized } ->
                    GraphicsCategory.RESOLUTION
                normalized in
                    setOf(
                        PSX_ENHANCED_TEXTURE_FIXUP,
                        "reicast_texupscale",
                        "ppsspp_texture_deposterize",
                        "citra_texture_filter",
                    ) ||
                    listOf("texture_scaling", "texture_upscale").any { it in normalized } ->
                    GraphicsCategory.TEXTURES
                normalized in setOf("mupen64plus-fxaa", "dolphin_anti_aliasing") ||
                    listOf("anti_aliasing", "antialiasing", "msaa", "ssaa", "fxaa").any { it in normalized } ->
                    GraphicsCategory.EDGES
                normalized in
                    setOf(
                        PSX_DITHERING,
                        "mupen64plus-bilinearmode",
                        "reicast_mipmapping",
                        "citra_texture_sampling",
                        "desmume_gfx_texture_smoothing",
                        "melonds_opengl_filtering",
                    ) ||
                    listOf("texture_filter", "anisotropic", "anisotropy", "bilinear_filtering")
                        .any { it in normalized } ->
                    GraphicsCategory.FILTERING
                else -> null
            }
        }

        /** Layout options remain core-owned, including touch-screen geometry. */
        fun isPresentationKey(key: String): Boolean {
            if (graphicsCategory(key) == GraphicsCategory.WIDESCREEN)return false
            val normalized = key.lowercase()
            return normalized in
                setOf(
                    "mupen64plus-aspect",
                    "play_presentation_mode",
                    PSX_OVERSCAN,
                    "wswan_rotate_display",
                    "handy_rot",
                ) ||
                listOf(
                    "screen_layout", "screens_layout", "layout_option", "aspect_ratio", "widescreen",
                    "screen_gap", "screen_position", "overscan", "integer_scale", "integer_scaling",
                ).any { it in normalized }
        }

        fun isDisplayKey(key: String): Boolean {
            val normalized = key.lowercase()
            return graphicsCategory(key) != null ||
                isPresentationKey(key) ||
                listOf(
                    "video_filter", "ntsc_filter", "lcd_filter", "stella_filter", "dark_filter",
                    "colorization", "colourization", "color_correction", "palette",
                    "mix_frames", "interframe_blending",
                    "brightness", "contrast", "saturation", "gamma",
                ).any { it in normalized }
        }
    }
}
