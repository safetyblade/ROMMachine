package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.util.AtomicFile
import com.swordfish.lemuroid.app.shared.coreoptions.CoreOption
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.libretrodroid.Variable
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** Only options actually reported by the selected installed core are offered. */
class DisplayEngineOptions(private val context: Context) {
    @Serializable data class Option(
        val key: String,
        val title: String,
        val values: List<String>,
        val labels: List<String>,
    )

    enum class GraphicsCategory(val title: String, val detail: String) {
        RESOLUTION("HD 3D", "Internal rendering resolution"),
        TEXTURES("HD Textures", "Texture scaling and enhancement"),
        EDGES("Edge Quality", "Anti-aliasing"),
        FILTERING("Texture Clarity", "Texture filtering"),
    }

    private val json = Json { ignoreUnknownKeys = true }

    private fun file(namespace: String): File {
        @Suppress("DEPRECATION")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        val hash =
            MessageDigest.getInstance("SHA-256").digest("$version:$namespace".toByteArray())
                .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "cartdeck/display-capabilities/$hash.json")
    }

    fun read(namespace: String): List<Option> =
        runCatching {
            AtomicFile(file(namespace)).openRead().use { json.decodeFromString<List<Option>>(it.reader().readText()) }
        }.getOrDefault(emptyList())

    fun record(
        namespace: String,
        config: SystemCoreConfig,
        variables: Array<Variable>,
    ): List<Option> {
        // A core may not have registered its variables when the view first resumes.
        // An empty early report must not overwrite a previously discovered same-build catalogue.
        if (variables.isEmpty()) return emptyList()
        val exposed = (config.exposedSettings + config.exposedAdvancedSettings).associateBy { it.key }
        val options =
            variables.mapNotNull { variable ->
                val core =
                    runCatching { CoreOption.fromLibretroDroidVariable(variable) }.getOrNull()
                        ?: return@mapNotNull null
                val setting = exposed[core.variable.key]
                if (setting == null) {
                    if (config.coreID != CoreID.PCSX_REARMED || core.variable.key != PSX_ENHANCED_RESOLUTION) {
                        return@mapNotNull null
                    }
                    if (core.optionValues.toSet() != setOf("disabled", "enabled")) return@mapNotNull null
                    return@mapNotNull Option(
                        PSX_ENHANCED_RESOLUTION,
                        "Enhanced resolution",
                        core.optionValues,
                        core.optionValues.map { if (it == "enabled") "2× native" else "Native" },
                    )
                }
                if (!isDisplayKey(setting.key)) return@mapNotNull null
                val exposedOption = com.swordfish.lemuroid.app.shared.coreoptions.LemuroidCoreOption(setting, core)
                Option(
                    setting.key,
                    exposedOption.getDisplayName(context),
                    exposedOption.getEntriesValues(),
                    exposedOption.getEntries(context),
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

        fun namespace(
            system: String,
            config: SystemCoreConfig,
        ) = "$system:${config.coreID.name}"

        fun graphicsCategory(key: String): GraphicsCategory? {
            val normalized = key.lowercase()
            return when {
                normalized == PSX_ENHANCED_RESOLUTION ||
                    normalized in setOf("dolphin_efb_scale", "citra_resolution_factor", "play_res_multi") ||
                    listOf("internal_resolution", "rendering_resolution", "render_resolution")
                        .any { it in normalized } ->
                    GraphicsCategory.RESOLUTION
                listOf("texture_scaling", "texture_upscale").any { it in normalized } ->
                    GraphicsCategory.TEXTURES
                listOf("anti_aliasing", "antialiasing", "msaa", "ssaa").any { it in normalized } ->
                    GraphicsCategory.EDGES
                listOf("texture_filter", "anisotropic", "bilinear_filtering").any { it in normalized } ->
                    GraphicsCategory.FILTERING
                else -> null
            }
        }

        /** Layout options remain core-owned, including touch-screen geometry. */
        fun isPresentationKey(key: String): Boolean =
            listOf(
                "screen_layout", "screens_layout", "layout_option", "aspect_ratio", "widescreen",
                "screen_gap", "screen_position", "overscan", "integer_scale", "integer_scaling",
            ).any { it in key.lowercase() }

        fun isDisplayKey(key: String): Boolean =
            graphicsCategory(key) != null ||
                listOf(
                    "screen_layout", "screens_layout", "layout_option", "aspect_ratio", "widescreen",
                    "screen_gap", "screen_position", "video_filter", "colorization", "colourization", "palette",
                    "internal_resolution", "rendering_resolution", "render_resolution", "texture_filter",
                    "texture_scaling", "texture_upscale", "anisotropic", "anti_aliasing", "antialiasing",
                    "integer_scale", "integer_scaling", "overscan", "brightness", "contrast", "saturation", "gamma",
                ).any { it in key.lowercase() }
    }
}
