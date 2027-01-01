package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckViewportPolicy
import com.swordfish.lemuroid.app.shared.game.AuthenticDisplayBridge
import com.swordfish.lemuroid.app.shared.game.ColourTreatment
import com.swordfish.lemuroid.app.shared.game.DiscSpeedProfile
import com.swordfish.lemuroid.app.shared.game.DiscTimingPreferences
import com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.DualScreen
import com.swordfish.lemuroid.app.shared.game.GraphicsQuality
import com.swordfish.lemuroid.app.shared.game.ImageQuality
import com.swordfish.lemuroid.app.shared.game.NativeSmartVisual
import com.swordfish.lemuroid.app.shared.game.ShaderChooser
import com.swordfish.lemuroid.app.shared.game.SmartVisual
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.utils.android.getGLSLVersion
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun rememberDisplaySettings(cartridge: String?): DisplaySettingsStore.Snapshot {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { DisplaySettingsStore(context) }
    return remember(store, cartridge) { store.observe(cartridge?.takeIf { it.isNotBlank() }) }
        .collectAsState(
            DisplaySettingsStore.Snapshot(DisplaySettingsStore.Choices(), DisplaySettingsStore.Choices()),
        ).value
}

/** Same screen and persistence from Settings, cartridge Setup and the active host menu. */
@Composable
fun DisplaySettingsScreen(
    game: Game? = null,
    libretroHost: Boolean? = null,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    coreConfig: SystemCoreConfig? = null,
    initialSection: String? = null,
    openStudio: (() -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { DisplaySettingsStore(context) }
    val cartridge = game?.cartridgeId?.takeIf { it.isNotBlank() }
    val snapshot = rememberDisplaySettings(cartridge)
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDefaults by remember(cartridge) { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    var section by androidx.compose.runtime.saveable.rememberSaveable(initialSection) {
        mutableStateOf(initialSection ?: "Display")
    }
    val selectedEngine =
        remember(game, libretroHost, coreConfig) {
            game?.let { runCatching { EngineSelectionPreferences(context).select(it, null).engine }.getOrNull() }
        }
    val libretro = libretroHost ?: (game == null || selectedEngine?.host == NativeEngineRegistry.Host.LIBRETRO)
    val system = game?.let { GameSystem.findById(it.systemId).id }

    fun gcDefault(key: String): String? {
        if (system != com.swordfish.lemuroid.lib.library.SystemID.GAMECUBE) return null
        return when (key) {
            "dolphin_widescreen_hack" -> "disabled"
            "dolphin_aspect_ratio" -> "0"
            else -> null
        }
    }
    val effectsAvailable = libretro && (system == null || ShaderChooser.usesLiveShaderUpdates(system))
    val selectedConfig = coreConfig ?: selectedEngine?.config
    val namespace =
        game?.let {
                current ->
            selectedConfig?.let { DisplayEngineOptions.namespace(current.systemId, it) }
        }
    val initialEngineOptions =
        remember(selectedConfig) {
            selectedConfig?.let { DisplayEngineOptions.authoritativeOptions(it) }.orEmpty()
        }
    val engineCapabilityState =
        produceState(Pair(initialEngineOptions, false), namespace, selectedConfig) {
            value =
                withContext(Dispatchers.IO) {
                    if (namespace == null) {
                        emptyList<DisplayEngineOptions.Option>() to false
                    } else {
                        val catalogue = DisplayEngineOptions(context)
                        catalogue.readEffective(namespace, selectedConfig) to catalogue.hasDiscovered(namespace)
                    }
                }
        }.value
    val engineOptions =
        engineCapabilityState.first.filter {
            it.key != "dolphin_widescreen" || system == com.swordfish.lemuroid.lib.library.SystemID.WII
        }
    val engineDiscovered = engineCapabilityState.second
    val legacyPrefsSnapshot =
        produceState(emptyMap<String, Any?>(), game?.systemId) {
            value =
                withContext(Dispatchers.IO) {
                    if (game == null) {
                        emptyMap()
                    } else {
                        SharedPreferencesHelper.getSharedPreferences(context).all.toMap()
                    }
                }
        }.value

    fun save(
        field: String,
        value: String?,
    ) {
        scope.launch {
            message =
                withContext(Dispatchers.IO) {
                    runCatching { store.set(cartridge, field, value) }
                        .fold(
                            {
                                when {
                                    game == null -> "Saved as global default."
                                    field.endsWith("Border") || field in setOf("pixelPerfect", "screenScale") ->
                                        "Saved. Visible when the supported gameplay surface updates."
                                    effectsAvailable &&
                                        field in
                                        setOf(
                                            "imageQuality", "quality", "crtStrength", "lcdStrength",
                                            "displayEffectStrength", "colourTreatment", "colourStrength",
                                        ) ->
                                        "Saved. Live shader update supported; return to gameplay to verify."
                                    else -> "Saved. Reopen the game if the change is not visible."
                                }
                            },
                            { "Could not save display preferences. Existing values were retained." },
                        )
                }
        }
    }
    val editable = snapshot.error == null && (game == null || cartridge != null)

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.ImageProcessing() {
        if (game == null) Text("Screen effects", style = MaterialTheme.typography.titleLarge)
        Text("Image Quality", style = MaterialTheme.typography.titleMedium)
        Text(
            "Choose how gameplay looks. SmartVisual changes image processing, not game resolution or screen fit.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (effectsAvailable) {
            val legacy = SmartVisual.usesLegacyQuality(snapshot.effective)
            val current = snapshot.effective.imageQuality ?: ImageQuality.AUTOMATIC.takeUnless { legacy }
            if (legacy) {
                val previous = snapshot.effective
                val detail = if (previous.hd == true) "HD enhancement" else previous.filter ?: "Console default"
                Text("Custom · existing preference ($detail)")
            }
            val glEs = remember(context) { context.getGLSLVersion() }
            if (system != null) {
                val expected = SmartVisual.resolve(snapshot.effective, system, true, glEs)
                val description =
                    if (expected.shader == SmartVisual.Shader.AUTHENTIC && !AuthenticDisplayBridge.available) {
                        "Original output (saved effect requires compatible renderer)"
                    } else {
                        SmartVisual.describe(expected)
                    }
                Text("Expected on gameplay return: $description")
            }
            Text(
                "For pixel-art games, try Sharp Pixels before Enhanced or Enhanced+.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val qualityLooks =
                listOf(
                    Triple(
                        ImageQuality.AUTOMATIC,
                        "Automatic (recommended)",
                        "Chooses a console-aware finish. Does not increase game resolution.",
                    ),
                    Triple(
                        ImageQuality.ORIGINAL,
                        "Original",
                        "The unfiltered picture, just as the renderer outputs it.",
                    ),
                    Triple(
                        ImageQuality.SHARP_PIXELS,
                        "Sharp Pixels",
                        "Preserves crisp sprite outlines and pixel-art detail without edge smoothing.",
                    ),
                    Triple(
                        ImageQuality.ENHANCED,
                        "Enhanced",
                        "Smooths jagged edges. Can soften pixel-art sprites and text.",
                    ),
                    Triple(
                        ImageQuality.ENHANCED_PLUS,
                        "Enhanced+",
                        if (glEs >= 3) {
                            "Stronger edge smoothing. Can make pixel art look painted."
                        } else {
                            "Uses balanced smoothing on this device; fine sprite detail may soften."
                        },
                    ),
                )
            val styles =
                listOf(
                    Triple(ImageQuality.CRT, "CRT", "Classic television-style display treatment."),
                    Triple(ImageQuality.LCD, "LCD", "Handheld-style display treatment."),
                    Triple(
                        ImageQuality.ANALOGUE_COMPOSITE,
                        "Analogue Composite",
                        "Softens colour transitions.",
                    ),
                    Triple(
                        ImageQuality.ARCADE_MONITOR,
                        "Arcade Monitor",
                        "Phosphor stripes and scanline treatment.",
                    ),
                    Triple(
                        ImageQuality.MONOCHROME_GREEN,
                        "Monochrome · Green",
                        "Green handheld-inspired palette.",
                    ),
                    Triple(
                        ImageQuality.MONOCHROME_AMBER,
                        "Monochrome · Amber",
                        "Warm amber display palette.",
                    ),
                    Triple(
                        ImageQuality.MONOCHROME_GREY,
                        "Monochrome · Greyscale",
                        "Luminance without colour.",
                    ),
                    Triple(
                        ImageQuality.CEL_SHADED,
                        "Cel Shaded",
                        "Screen-space outlines and simplified colours.",
                    ),
                    Triple(
                        ImageQuality.CINEMATIC,
                        "Cinematic",
                        "Warm highlights and richer tonal contrast.",
                    ),
                )
            val activeStyle = styles.firstOrNull { it.first == current }
            if (activeStyle != null) Text("Saved visual style: ${activeStyle.second}")
            Text(
                "Illustrative look guides · not live game previews",
                style = MaterialTheme.typography.labelSmall,
            )
            for ((quality, label, detail) in qualityLooks + styles) {
                if (quality == ImageQuality.CRT) {
                    Text("Authentic displays", style = MaterialTheme.typography.titleMedium)
                }
                if (quality == ImageQuality.ANALOGUE_COMPOSITE) {
                    Text("More authentic displays", style = MaterialTheme.typography.titleMedium)
                }
                if (quality == ImageQuality.MONOCHROME_GREEN) {
                    Text("Authentic palettes", style = MaterialTheme.typography.titleMedium)
                }
                if (quality == ImageQuality.CEL_SHADED) {
                    Text("Artistic treatments", style = MaterialTheme.typography.titleMedium)
                    Text("Illustrated uses the existing Enhanced processing.")
                    GameMenuLink("Illustrated · Enhanced", enabled = editable) {
                        save("imageQuality", ImageQuality.ENHANCED.name)
                    }
                    GameMenuLink("Illustrated · Enhanced+", enabled = editable) {
                        save("imageQuality", ImageQuality.ENHANCED_PLUS.name)
                    }
                }
                val extended = AuthenticDisplayBridge.forQuality(quality) != null
                val supported = !extended || (AuthenticDisplayBridge.available && (glEs >= 2 || game == null))
                val active = current == quality
                Card(
                    modifier = Modifier.fillMaxWidth().semantics { selected = active },
                    colors =
                        CardDefaults.cardColors(
                            containerColor =
                                if (active) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                },
                        ),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SmartVisualLookGuide(quality)
                            Column(Modifier.weight(1f)) {
                                GameMenuLink(label, enabled = editable && supported) {
                                    save("imageQuality", quality.name)
                                }
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!supported) {
                            Text(
                                "Requires compatible SmartVisual renderer",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (active) {
                            Text(
                                if (supported) "SAVED LOOK" else "SAVED LOOK · NOT AVAILABLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val strengthField =
                            when (quality) {
                                ImageQuality.CRT -> "crtStrength"
                                ImageQuality.LCD -> "lcdStrength"
                                else -> if (extended && active) "displayEffectStrength" else null
                            }
                        if (strengthField != null) {
                            val strength =
                                when (strengthField) {
                                    "crtStrength" -> snapshot.effective.crtStrength
                                    "lcdStrength" -> snapshot.effective.lcdStrength
                                    else -> snapshot.effective.displayEffectStrength
                                } ?: 2
                            val strengthLabel =
                                listOf(
                                    "Soft",
                                    "Standard",
                                    "Strong",
                                )[strength.coerceIn(1, 3) - 1]
                            GameMenuLink(
                                "Effect intensity: $strengthLabel",
                                enabled = editable && AuthenticDisplayBridge.available && supported,
                            ) {
                                save(strengthField, (strength.coerceIn(1, 3) % 3 + 1).toString())
                            }
                            if (!AuthenticDisplayBridge.available) {
                                Text(
                                    "Adjustment requires compatible host",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }
            Text("Choose one look; styles replace enhancement rather than stacking filters.")
            Text(
                if (game == null) {
                    "Saved for supported games"
                } else {
                    "Live update supported; return to gameplay to verify."
                },
            )
            if (game == null) Text("Applies to supported renderers.")
        } else if (libretro) {
            Text("Image effects are disabled for this console to preserve gameplay compatibility.")
        } else {
            Text("Image Quality is controlled by this game's native renderer.")
        }
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.Scaling() {
        if (!libretro || (system != null && !CartdeckViewportPolicy.supportsPixelPerfect(system))) return
        Text("Precision scaling", style = MaterialTheme.typography.titleMedium)
        Text("Pixel Perfect fits whole source pixels inside the screen. Supported handhelds only.")
        GameMenuLink(
            "Pixel Perfect" + if (snapshot.effective.pixelPerfect == true) " · selected" else "",
            enabled = editable,
        ) {
            save("pixelPerfect", (snapshot.effective.pixelPerfect != true).toString())
        }

        Text("Uses proportional fit if the screen is too small. Image quality remains independent.")
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GraphicsOptions() {
        if (game == null) Text("Modern graphics", style = MaterialTheme.typography.titleMedium)
        val startupOptions =
            when (selectedEngine?.host) {
                NativeEngineRegistry.Host.XENIA_ANDROID -> listOf(NativeSmartVisual.xeniaFiltering)
                NativeEngineRegistry.Host.CEMU_VULKAN -> listOf(NativeSmartVisual.cemuResolution)
                NativeEngineRegistry.Host.ARMSX2_ANDROID ->
                    listOf(
                        NativeSmartVisual.armsx2Resolution,
                        NativeSmartVisual.armsx2Blending,
                        NativeSmartVisual.armsx2Widescreen,
                    )
                NativeEngineRegistry.Host.HAKUX_SDL3 ->
                    listOf(NativeSmartVisual.hakuxEdges, NativeSmartVisual.hakuxUpscale)
                else -> emptyList()
            }
        var consoleDefaults by androidx.compose.runtime.saveable.rememberSaveable(cartridge, namespace) {
            mutableStateOf(false)
        }
        val target = if (consoleDefaults) null else cartridge
        val editing = if (consoleDefaults) rememberDisplaySettings(null) else snapshot

        fun sourceLabel(key: String): String =
            when {
                key !in editing.effective.engineOptions -> "Inherited default"
                consoleDefaults -> "Console default"
                key in editing.own.engineOptions -> "This cartridge"
                else -> "Inherited from console"
            }
        if (!libretro && cartridge != null && startupOptions.isNotEmpty()) {
            Text("Graphics quality", style = MaterialTheme.typography.titleMedium)
            Text(if (consoleDefaults) "Editing console defaults for this engine." else "Editing this cartridge.")
            GameMenuLink(if (consoleDefaults) "Edit this game" else "Edit console defaults") {
                consoleDefaults = !consoleDefaults
            }
            val ns = startupOptions.first().namespace
            val keys =
                startupOptions.map { it.key } +
                    if (ns == NativeSmartVisual.ARMSX2_NAMESPACE) {
                        listOf(NativeSmartVisual.RENDERER)
                    } else {
                        emptyList()
                    }
            if (keys.any { "$ns:$it" in editing.own.engineOptions }) {
                GameMenuLink(
                    if (consoleDefaults) "Reset engine defaults" else "Use console graphics defaults",
                    enabled = editable,
                ) {
                    scope.launch {
                        message =
                            withContext(Dispatchers.IO) {
                                runCatching { store.updateEngineOptions(target, ns, keys.associateWith { null }) }.fold(
                                    { "Reopen the game to apply." }, { "Could not restore the graphics defaults." },
                                )
                            }
                    }
                }
            }
        }
        if (!libretro && cartridge != null) {
            for (option in startupOptions) {
                val key = "${option.namespace}:${option.key}"
                val saved = editing.effective.engineOptions[key]
                val blending = option == NativeSmartVisual.armsx2Blending
                val selected = option.values[saved] ?: if (blending) "Basic (default)" else "Engine default"
                var expanded by remember(key, target) { mutableStateOf(false) }
                GameMenuLink(option.title + " · " + selected + if (expanded) " −" else " +") { expanded = !expanded }
                Text(sourceLabel(key) + " · Reopen game to apply", style = MaterialTheme.typography.labelSmall)
                if (!expanded) continue
                if (blending) {
                    Text(
                        "Higher accuracy can improve shadows but may slow play. Game fixes can limit it.",
                    )
                    if (key in editing.own.engineOptions) {
                        GameMenuLink(if (consoleDefaults) "Restore Basic" else "Inherit blending", enabled = editable) {
                            scope.launch {
                                val reset =
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            store.updateEngineOptions(
                                                target,
                                                option.namespace,
                                                mapOf(option.key to null),
                                            )
                                        }.isSuccess
                                    }
                                message = if (reset) "Reopen to apply blending." else "Could not reset blending."
                            }
                        }
                    }
                }
                for ((value, label) in option.values) {
                    GameMenuLink(label + if (saved == value) " · saved" else "", enabled = editable) {
                        scope.launch {
                            message =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        store.setEngineOption(
                                            target, option.namespace, option.key, value, option.values.keys,
                                        )
                                    }.fold(
                                        { "Saved. Reopen the game to apply." },
                                        { "Display option was not saved." },
                                    )
                                }
                        }
                    }
                }
            }
        }
        if (!libretro && selectedEngine?.host == NativeEngineRegistry.Host.ARMSX2_ANDROID && cartridge != null) {
            val selected =
                editing.effective.engineOptions[
                    "${NativeSmartVisual.ARMSX2_NAMESPACE}:${NativeSmartVisual.RENDERER}",
                ] ?: NativeSmartVisual.armsx2Renderer(context, target)
            Text("Graphics backend", style = MaterialTheme.typography.titleMedium)
            Text("Requires reopening the game. Uses the stock system driver.")
            for (renderer in NativeSmartVisual.renderers) {
                GameMenuLink(renderer + if (selected == renderer) " · saved" else "", enabled = editable) {
                    scope.launch {
                        message =
                            withContext(Dispatchers.IO) {
                                runCatching { NativeSmartVisual.setArmsx2Renderer(context, target, renderer) }
                                    .fold(
                                        { "Saved. Reopen the game to apply $renderer." },
                                        { "Renderer preference was not saved." },
                                    )
                            }
                    }
                }
            }
        }
        val hasGraphics = engineOptions.any { DisplayEngineOptions.graphicsCategory(it.key) != null }
        if (game == null) {
            Text(
                "Open a cartridge's Setup or in-game Display menu to configure console-specific Modern Graphics.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (libretro && !hasGraphics) {
            Text(
                "This console's renderer does not expose additional 3D graphics controls.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val qualityOptions = engineOptions.filter { DisplayEngineOptions.graphicsCategory(it.key) != null }
        if (libretro && namespace != null && cartridge != null && qualityOptions.isNotEmpty()) {
            val original = GraphicsQuality.preset(qualityOptions, false)
            val enhanced = GraphicsQuality.preset(qualityOptions, true)

            fun applyBatch(changes: Map<String, String?>) {
                scope.launch {
                    message =
                        withContext(Dispatchers.IO) {
                            runCatching { store.updateEngineOptions(target, namespace, changes) }.fold(
                                { "Saved. Reopen the game to apply renderer changes." },
                                { "Could not save graphics. Check available storage." },
                            )
                        }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Graphics quality", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (consoleDefaults) {
                            "Editing console defaults for this engine. Game overrides still win."
                        } else {
                            "Editing this cartridge. Unchanged options follow console defaults."
                        },
                    )
                    GameMenuLink(if (consoleDefaults) "Edit this game" else "Edit console defaults") {
                        consoleDefaults = !consoleDefaults
                    }
                    if (original.isNotEmpty()) {
                        val state =
                            when {
                                original.all {
                                        (k, v) ->
                                    editing.effective.engineOptions["$namespace:$k"] == v
                                } -> "Original"
                                enhanced.all {
                                        (k, v) ->
                                    editing.effective.engineOptions["$namespace:$k"] == v
                                } -> "Enhanced"
                                original.keys.none { "$namespace:$it" in editing.effective.engineOptions } ->
                                    "Engine default"
                                else -> "Custom"
                            }
                        Text("Detail · $state")
                        Text(
                            "Higher detail may slow play. Screen size stays unchanged. Reopen to apply.",
                        )
                        GameMenuLink("Original detail", enabled = editable) { applyBatch(original) }
                        GameMenuLink("Enhanced detail", enabled = editable) { applyBatch(enhanced) }
                    }
                    Text("Custom · Adjust individual renderer options below.")
                    if (qualityOptions.any { "$namespace:${it.key}" in editing.own.engineOptions }) {
                        GameMenuLink(
                            if (consoleDefaults) "Reset engine defaults" else "Use console graphics defaults",
                            enabled = editable,
                        ) {
                            applyBatch(qualityOptions.associate { it.key to null })
                        }
                    }
                }
            }
        }
        if (!consoleDefaults) {
            if (system == com.swordfish.lemuroid.lib.library.SystemID.GAMECUBE) {
                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                    "gamecube_picture",
                    "Picture and widescreen help",
                    true,
                )
            }
            if (selectedConfig?.coreID == com.swordfish.lemuroid.lib.library.CoreID.DOLPHIN_MODERN &&
                cartridge != null && game != null && !com.swordfish.lemuroid.lib.game.rii.Riivolution.installed(game)
            ) {
                val enabled = snapshot.own.engineOptions["native:dolphin:wide_patch"] == "on"
                Text("Bundled widescreen patch", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Save in the game before switching. Reopen to apply or remove the patch on a matching " +
                        "ISO, GCM or Nintendo CISO. A match uses a wide frame without the hack. " +
                        "Reopen with the patch off to restore your settings. Resume may be skipped.",
                )
                GameMenuLink(
                    if (enabled) "Patch requested · Turn off" else "Off · Request patch",
                    enabled = editable,
                ) {
                    scope.launch {
                        message =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    store.setEngineOption(
                                        cartridge, "native:dolphin", "wide_patch",
                                        if (enabled) "off" else "on", setOf("off", "on"),
                                    )
                                }.fold({ "Saved. Reopen the game to apply." }, { "Patch setting was not saved." })
                            }
                    }
                }
            }
        }
        val groups =
            listOf(
                DisplayEngineOptions.GraphicsCategory.RESOLUTION,
                DisplayEngineOptions.GraphicsCategory.WIDESCREEN,
                DisplayEngineOptions.GraphicsCategory.TEXTURES,
                DisplayEngineOptions.GraphicsCategory.FILTERING,
                DisplayEngineOptions.GraphicsCategory.EDGES,
                DisplayEngineOptions.GraphicsCategory.LIGHTING,
                DisplayEngineOptions.GraphicsCategory.PERFORMANCE,
            )
        for (category in groups) {
            val matching =
                engineOptions.filter { DisplayEngineOptions.graphicsCategory(it.key) == category }
                    .takeIf { libretro && game != null && namespace != null }.orEmpty()
            if (matching.isEmpty()) continue
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(category.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        category.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    for (option in matching) {
                        val saved = editing.effective.engineOptions["$namespace:${option.key}"]
                        val prior =
                            legacyPrefsSnapshot[
                                CoreVariablesManager.computeSharedPreferenceKey(
                                    option.key,
                                    requireNotNull(game).systemId,
                                ),
                            ]
                        val inherited =
                            when (prior) {
                                is Boolean -> if (prior)"enabled" else "disabled"
                                is String -> prior
                                else -> null
                            }
                        val valueInUse =
                            saved ?: gcDefault(option.key) ?: inherited?.takeIf {
                                it in option.values
                            }
                                ?: selectedConfig?.defaultSettings?.firstOrNull { it.key == option.key }?.value
                        val label = valueInUse?.let { option.labels.getOrNull(option.values.indexOf(it)) ?: it }
                        val timingBadge = if (option.restartRequired)"Reopen game to apply" else "Applies live"
                        val key = "$namespace:${option.key}"
                        var expanded by remember(key, target) {
                            mutableStateOf(category == DisplayEngineOptions.GraphicsCategory.RESOLUTION)
                        }
                        GameMenuLink(
                            "${option.title}: ${label ?: "Core default"}" + if (expanded) " −" else " +",
                        ) { expanded = !expanded }
                        Text(
                            sourceLabel(key) + " · " + timingBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (!expanded) continue
                        for ((index, value) in option.values.withIndex()) {
                            val choice = option.labels.getOrElse(index) { value }
                            GameMenuLink(
                                choice + if (valueInUse == value) " · selected" else "",
                                enabled = editable,
                            ) {
                                scope.launch {
                                    message =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                store.setEngineOption(
                                                    target,
                                                    requireNotNull(namespace),
                                                    option.key,
                                                    value,
                                                    option.values.toSet(),
                                                )
                                            }.fold(
                                                {
                                                    if (option.restartRequired) {
                                                        "Saved. Reopen the game to apply."
                                                    } else {
                                                        "Saved. Applies on gameplay return."
                                                    }
                                                },
                                                { "Display option was not saved. Existing values retained." },
                                            )
                                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!libretro && cartridge != null && selectedEngine?.host == NativeEngineRegistry.Host.ARMSX2_ANDROID &&
            system == com.swordfish.lemuroid.lib.library.SystemID.PLAYSTATION_2
        ) {
            val timing = remember(context) { DiscTimingPreferences(context) }
            var request by remember(cartridge) { mutableStateOf(timing.requested(system, cartridge)) }
            Text("Performance", style = MaterialTheme.typography.titleMedium)
            var expanded by remember(cartridge) { mutableStateOf(false) }
            val profileName = if (request.timing == DiscSpeedProfile.FAST_LOADING) "Accelerated" else "Accurate"
            GameMenuLink("Disc loading · $profileName" + if (expanded) " −" else " +") { expanded = !expanded }
            if (expanded) {
                Text("This cartridge only. Reopen to apply. Read-ahead is managed by the engine.")
                Text(DiscTimingPreferences.FAST_LOADING_WARNING)
                for (profile in DiscSpeedProfile.values()) {
                    val label = if (profile == DiscSpeedProfile.FAST_LOADING) "Accelerated" else "Accurate (default)"
                    GameMenuLink(label + if (request.timing == profile) " · saved" else "", enabled = editable) {
                        val next = request.copy(timing = profile)
                        if (timing.store(system, cartridge, next)) {
                            request = next
                            message = "Reopen this game to apply disc timing."
                        } else {
                            message = "Could not save disc timing."
                        }
                    }
                }
            }
        }
        val colourAvailable =
            effectsAvailable && AuthenticDisplayBridge.colourAvailable &&
                (game == null || context.getGLSLVersion() >= 2)
        val colour = ColourTreatment.fromSaved(snapshot.effective.colourTreatment)
        if (game != null) {
            var open by remember(cartridge) { mutableStateOf(colour != ColourTreatment.OFF) }
            if (!colourAvailable && colour == ColourTreatment.OFF) return
            GameMenuLink("Advanced · Colour correction" + if (open) " −" else " +") { open = !open }
            if (!open) return
        } else {
            Text("Colour correction and accessibility", style = MaterialTheme.typography.titleMedium)
        }
        Text("Choose one colour treatment. It replaces the current look until switched off.")
        if (!colourAvailable) Text("Colour treatments require a compatible Libretro renderer.")
        for (treatment in ColourTreatment.entries) {
            val active = colour == treatment
            Card(
                Modifier.fillMaxWidth().semantics { selected = active },
                colors =
                    CardDefaults.cardColors(
                        containerColor =
                            if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                            },
                    ),
            ) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ColourLookGuide(treatment)
                    Column(Modifier.weight(1f)) {
                        GameMenuLink(
                            treatment.label,
                            enabled = editable && (colourAvailable || treatment == ColourTreatment.OFF),
                        ) {
                            save("colourTreatment", treatment.name)
                        }
                        if (active) Text("SAVED TREATMENT", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (colour != ColourTreatment.OFF) {
            for ((index, label) in listOf("Soft", "Standard", "Strong").withIndex()) {
                val strength = index + 1
                GameMenuLink(
                    label + if ((snapshot.effective.colourStrength ?: 2) == strength) " · selected" else "",
                    enabled = editable && colourAvailable,
                ) {
                    save("colourStrength", strength.toString())
                }
            }
        }
        Text("Colour distinction treatments are visual aids; individual results vary.")
        if (colour != ColourTreatment.OFF) {
            Text("Active colour treatment takes priority over the saved image look.")
        }
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.LayoutOptions() {
        Text("Screen fit and surrounds", style = MaterialTheme.typography.titleMedium)
        Text("Original proportions are preserved. Screen size does not change internal resolution.")
        val scaleAvailable =
            libretro &&
                (
                    system == null ||
                        CartdeckViewportPolicy.portraitMode(system) == CartdeckViewportPolicy.PortraitMode.STANDARD
                )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((percent, label) in listOf(100 to "Fit screen", 90 to "Compact", 75 to "Small")) {
                val active = (snapshot.effective.screenScale ?: 100) == percent
                DisplaySample(
                    "$label · $percent%",
                    active,
                    editable && scaleAvailable,
                    Modifier.weight(1f),
                    percent = percent,
                    alignment = snapshot.effective.alignment,
                ) {
                    save("screenScale", percent.toString())
                }
            }
        }
        if (!scaleAvailable) Text("Screen size is managed by this renderer or dual-screen layout.")
        if (libretro && scaleAvailable) {
            Text("Screen position", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((position, label) in listOf("top" to "Top", "center" to "Centre", "bottom" to "Bottom")) {
                    val active = (snapshot.effective.alignment ?: "center") == position
                    DisplaySample(
                        label,
                        active,
                        editable,
                        Modifier.weight(1f),
                        percent = snapshot.effective.screenScale ?: 100,
                        alignment = position,
                    ) {
                        save("alignment", position)
                    }
                }
            }
            if ((snapshot.effective.screenScale ?: 100) == 100) {
                Text(
                    "Position changes are visible at Compact or Small.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Text("Aspect ratio and layout", style = MaterialTheme.typography.titleMedium)
        Text("Original proportions are the default. Only verified renderer options are shown.")
        if (system == com.swordfish.lemuroid.lib.library.SystemID.GAMECUBE) {
            Text(
                "Auto follows the game. Choose Force standard for a fixed 4:3 picture. Turn off the " +
                    "geometry hack and bundled patch in Graphics for the original view.",
            )
        }
        val presentationOptions = engineOptions.filter { DisplayEngineOptions.isPresentationKey(it.key) }
        if (libretro && namespace != null && game != null) {
            if (presentationOptions.isEmpty()) {
                Text("No additional layout or overscan controls reported by this core.")
            }
            for (option in presentationOptions) {
                if (DualScreen.supports(option.key)) {
                    DualScreenSettings(
                        game.systemId,
                        namespace,
                        option,
                        store,
                        cartridge,
                        snapshot,
                        editable,
                    ) { message = it }
                    continue
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(option.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (option.restartRequired) "Reopen game to apply" else "Applies live",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val current =
                            snapshot.effective.engineOptions["$namespace:${option.key}"]
                                ?: gcDefault(option.key)
                                ?: selectedConfig?.defaultSettings?.firstOrNull { it.key == option.key }?.value
                        val activeIndex = option.values.indexOf(current)
                        if (activeIndex >= 0) {
                            DisplayOrientationGuide(
                                option.labels.getOrNull(activeIndex) ?: option.values[activeIndex],
                            )
                        }
                        for ((index, value) in option.values.withIndex()) {
                            val label = option.labels.getOrElse(index) { value }
                            GameMenuLink(
                                label + if (current == value) " · saved" else "",
                                enabled = editable,
                            ) {
                                scope.launch {
                                    message =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                store.setEngineOption(
                                                    cartridge,
                                                    namespace,
                                                    option.key,
                                                    value,
                                                    option.values.toSet(),
                                                )
                                            }.fold(
                                                {
                                                    if (option.restartRequired) {
                                                        "Saved. Reopen the game to apply."
                                                    } else {
                                                        "Saved. Return to gameplay to apply."
                                                    }
                                                },
                                                { "Layout option was not saved." },
                                            )
                                        }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text("Additional layout controls depend on the selected game and renderer.")
        }
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.Borders() {
        if (openStudio != null) GameMenuLink("Customisation Studio", onClick = openStudio) else GameMenuAppearanceLink()
        Text("Hardware uses the console border. Minimal and Off leave more room for gameplay.")
        for ((landscape, field) in listOf(true to "landscapeBorder", false to "portraitBorder")) {
            Text(
                if (landscape) "Landscape border" else "Portrait border",
                style = MaterialTheme.typography.titleMedium,
            )
            val options =
                listOf(
                    DisplaySettingsStore.Border.STANDARD,
                    DisplaySettingsStore.Border.MINIMAL,
                    DisplaySettingsStore.Border.OFF,
                )
            val own = if (landscape) snapshot.own.landscapeBorder else snapshot.own.portraitBorder
            Text(
                if (game == null) {
                    "Global default"
                } else if (own == null) {
                    "Inherited from global"
                } else {
                    "This cartridge"
                },
                style = MaterialTheme.typography.labelSmall,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (border in options) {
                    val touch =
                        !context.packageManager.hasSystemFeature(
                            android.content.pm.PackageManager.FEATURE_LEANBACK,
                        )
                    val selected = snapshot.effective.touchBorder(landscape, touch) == border
                    val label =
                        when (border) {
                            DisplaySettingsStore.Border.STANDARD -> "Hardware"
                            DisplaySettingsStore.Border.MINIMAL -> "Minimal"
                            DisplaySettingsStore.Border.OFF -> "Off"
                        }
                    DisplaySample(
                        label,
                        selected,
                        editable,
                        Modifier.weight(1f),
                        landscape = landscape,
                        border = border,
                    ) {
                        save(field, border.name)
                    }
                }
            }
            if ((if (landscape) snapshot.own.landscapeBorder else snapshot.own.portraitBorder) != null) {
                GameMenuLink(if (game == null) "Reset to Hardware" else "Inherit global border", enabled = editable) {
                    save(field, null)
                }
            }
        }
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.TechnicalOptions() {
        if (effectsAvailable && snapshot.effective.imageQuality == ImageQuality.ENHANCED) {
            val tier = snapshot.effective.quality ?: 0
            Text("Enhanced processing strength", style = MaterialTheme.typography.titleMedium)
            for ((index, label) in listOf("Balanced", "Advanced", "Maximum").withIndex()) {
                GameMenuLink(label + if (tier == index) " · selected" else "", enabled = editable) {
                    save("quality", index.toString())
                }
            }
        }
        val extraDisplayOptions =
            engineOptions.filter {
                DisplayEngineOptions.graphicsCategory(it.key) == null &&
                    !DisplayEngineOptions.isPresentationKey(it.key)
            }
        if (libretro && namespace != null && game != null && extraDisplayOptions.isNotEmpty()) {
            Text("Verified renderer options", style = MaterialTheme.typography.titleMedium)
            Text("Console-specific display options supported by this renderer.")
            extraDisplayOptions.forEach { option ->
                val legacy =
                    legacyPrefsSnapshot[
                        CoreVariablesManager.computeSharedPreferenceKey(option.key, game.systemId),
                    ]
                val legacyValue =
                    if (legacy is Boolean) {
                        if (legacy) "enabled" else "disabled"
                    } else {
                        legacy as? String
                    }
                val value =
                    snapshot.effective.engineOptions["$namespace:${option.key}"]
                        ?: legacyValue
                        ?: selectedConfig?.defaultSettings?.firstOrNull { it.key == option.key }?.value
                        ?: option.values.first()
                val index = option.values.indexOf(value).coerceAtLeast(0)
                GameMenuLink(
                    "${option.title}: ${option.labels.getOrElse(index) { option.values[index] }}",
                    enabled = editable,
                ) {
                    scope.launch {
                        message =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    store.setEngineOption(
                                        cartridge, namespace, option.key,
                                        option.values[(index + 1) % option.values.size], option.values.toSet(),
                                    )
                                }
                                    .fold(
                                        {
                                            if (option.restartRequired) {
                                                "Saved. Reopen the game to apply."
                                            } else {
                                                "Saved. Applies on gameplay return."
                                            }
                                        },
                                        { "Display option was not saved. Existing values retained." },
                                    )
                            }
                    }
                }
            }
        }
        if (effectsAvailable && snapshot.effective.imageQuality != null &&
            (if (cartridge == null) snapshot.effective else snapshot.own).hasLegacyQualityOverride()
        ) {
            GameMenuLink("Use previous image preference", enabled = editable) { save("imageQuality", null) }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    initialSection ?: "SmartVisual",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(onClick = { helpOpen = true }) { Text("Help") }
            }
            Text(
                if (game == null) "Global defaults · Existing overrides take priority" else game.displayName(),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (game != null) {
                val rendererLabel =
                    selectedConfig?.coreID?.coreDisplayName
                        ?: selectedEngine?.name
                        ?: if (libretro) "Libretro renderer" else "Native renderer"
                val discoveryLabel =
                    when {
                        !libretro -> "Native startup options"
                        engineDiscovered -> "Live-verified capabilities"
                        engineOptions.isNotEmpty() -> "Authoritative renderer capabilities"
                        else -> "Standard display pipeline"
                    }
                Text(
                    "Active renderer: $rendererLabel · $discoveryLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            snapshot.error?.let { Text(it) }
            if (game != null && cartridge == null) {
                Text(
                    "This cartridge needs a stable library identity before an override can be saved.",
                )
            }
            if (initialSection == null) {
                Text(
                    "Shared gameplay settings. Game and console overrides take priority. " +
                        "Change app and Shelf themes in Studio.",
                    style = MaterialTheme.typography.bodySmall,
                )
                androidx.compose.foundation.layout.Column {
                    for (pair in listOf("Display" to "Graphics", "Appearance" to "Advanced")) {
                        Row(Modifier.fillMaxWidth()) {
                            for (option in listOf(pair.first, pair.second)) {
                                androidx.compose.material3.FilterChip(
                                    selected = section == option,
                                    onClick = {
                                        section = option
                                    },
                                    modifier =
                                        Modifier.weight(
                                            1f,
                                        ),
                                    label = { Text(option + if (section == option) " · selected" else "") },
                                )
                            }
                        }
                    }
                }
                Text(
                    when (section) {
                        "Display" -> "Screen fit, precision scaling and layout"
                        "Graphics" -> "Picture presets and supported renderer effects"
                        "Appearance" -> "Gameplay borders and surrounds"
                        else -> "Advanced renderer adjustments"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }

            if (section == "Display") Scaling()
            if (section == "Graphics") {
                GraphicsOptions()
                ImageProcessing()
            }
            if (section == "Display") LayoutOptions()
            if (section == "Appearance") Borders()
            if (section == "Advanced") TechnicalOptions()
            if (section == "Graphics") SmartVisualFutureCatalogue()
            if (cartridge != null) {
                Text(
                    "Reset all display and graphics overrides for this game.",
                    style = MaterialTheme.typography.bodySmall,
                )
                GameMenuLink("Use Global Default", enabled = editable) { confirmDefaults = true }
                if (confirmDefaults) {
                    AlertDialog(
                        onDismissRequest = { confirmDefaults = false },
                        title = { Text("Reset this cartridge’s display and graphics?") },
                        text = {
                            Text(
                                "Remove all display and graphics overrides for " + game?.displayName().orEmpty() +
                                    ", including appearance. Other cartridges and global settings stay unchanged.",
                            )
                        },
                        dismissButton = { TextButton(onClick = { confirmDefaults = false }) { Text("Cancel") } },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmDefaults = false
                                scope.launch {
                                    message =
                                        withContext(Dispatchers.IO) {
                                            runCatching { store.useGlobal(cartridge) }.fold(
                                                { "Using global defaults." },
                                                { "Existing preferences were retained." },
                                            )
                                        }
                                }
                            }) { Text("Reset display and graphics") }
                        },
                    )
                }
            }

            message?.let { Text(it) }
        }
    }
    if (helpOpen) {
        AlertDialog(
            onDismissRequest = { helpOpen = false },
            title = { Text("Display help") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Global defaults apply unless a game has an override.")
                    Text("Original aspect preserves proportions. Border Off does not stretch or crop.")
                    Text("Original is unenhanced. Enhanced and Enhanced+ use supported display shaders.")
                    Text("Widescreen and other engine options appear only when supported.")
                    Text("Native renderers control their own scaling and positioning.")
                    Text("Supported shaders update live. Core options may require reopening the game.")
                    Text("Games never restart automatically.")
                }
            },
            confirmButton = { TextButton(onClick = { helpOpen = false }) { Text("Done") } },
        )
    }
}

/** Synthetic reference illustration; never presented as a measured shader or gameplay capture. */
@Composable
private fun SmartVisualLookGuide(quality: ImageQuality) {
    Canvas(Modifier.size(width = 84.dp, height = 56.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 16f

        fun pixel(
            x: Int,
            y: Int,
            w: Int,
            h: Int,
            color: Color,
        ) {
            drawRect(color, Offset(x * sx, y * sy), Size(w * sx, h * sy))
        }
        val palette =
            when (quality) {
                ImageQuality.MONOCHROME_GREEN -> listOf(0xFF92AD54, 0xFF465A29, 0xFFD2E28C, 0xFF26361B)
                ImageQuality.MONOCHROME_AMBER -> listOf(0xFFB77B39, 0xFF754A22, 0xFFFFD28B, 0xFF41290F)
                ImageQuality.MONOCHROME_GREY -> listOf(0xFFAAAAAA, 0xFF666666, 0xFFDDDDDD, 0xFF333333)
                ImageQuality.CEL_SHADED -> listOf(0xFF79B6D9, 0xFF315A49, 0xFFFFCA52, 0xFF17242A)
                ImageQuality.CINEMATIC -> listOf(0xFFB99D83, 0xFF344D48, 0xFFE6B06B, 0xFF2D333B)
                else -> listOf(0xFF91B7AA, 0xFF466C55, 0xFFE4B555, 0xFF393D36)
            }
        val sky = Color(palette[0])
        val land = Color(palette[1])
        val gold = Color(palette[2])
        val ink = Color(palette[3])
        drawRect(sky)
        pixel(0, 12, 24, 4, land)
        pixel(2, 6, 5, 6, land)
        pixel(4, 3, 2, 3, land)
        pixel(18, 7, 5, 5, land)
        if (quality == ImageQuality.ENHANCED || quality == ImageQuality.ENHANCED_PLUS) {
            drawCircle(gold, sx * 4f, Offset(sx * 12f, sy * 7f))
            drawCircle(gold, sx * 3f, Offset(sx * 12f, sy * 11f))
        } else {
            pixel(9, 3, 6, 2, gold)
            pixel(8, 5, 8, 5, gold)
            pixel(9, 10, 6, 3, gold)
        }
        pixel(10, 6, 1, 1, ink)
        pixel(13, 6, 1, 1, ink)
        if (quality in setOf(ImageQuality.CRT, ImageQuality.LCD, ImageQuality.ARCADE_MONITOR)) {
            for (line in 0..15 step 2) {
                pixel(0, line, 24, 1, ink.copy(alpha = 0.18f))
            }
        }
    }
}

@Composable
private fun DualScreenSettings(
    system: String,
    namespace: String,
    option: DisplayEngineOptions.Option,
    store: DisplaySettingsStore,
    cartridge: String?,
    snapshot: DisplaySettingsStore.Snapshot,
    editable: Boolean,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val defaults = rememberDisplaySettings(null)
    val console = DualScreen.namespace(system)
    val layouts =
        listOf("Auto") +
            option.values.map(DualScreen::label)
                .filter { it == "Stacked" || it == "Side-by-side" || DualScreen.hybrid(it) }.distinct()
    for (scopeId in listOf(null, cartridge).distinct()) {
        val settings = if (scopeId == null) defaults else snapshot
        Text(
            if (scopeId == null) "Console defaults" else "This cartridge",
            style = MaterialTheme.typography.titleSmall,
        )
        for ((key, choices) in listOf(
            DualScreen.ORIENTATION to DualScreen.orientations,
            DualScreen.LAYOUT to layouts,
        )) {
            val orientation = key == DualScreen.ORIENTATION
            Text(if (orientation) "Orientation" else "Screen layout")
            val selected =
                if (orientation) {
                    settings.effective.engineOptions["$console:$key"] ?: "Follow Controls"
                } else {
                    DualScreen.selection(settings, system, namespace, option.key)
                }
            DisplayOrientationGuide(selected)
            if (selected == "Follow Controls") Text("Following Controls orientation")
            for (choice in choices) {
                GameMenuLink(
                    choice + if (choice == selected) " · selected" else "",
                    enabled = editable,
                ) {
                    scope.launch {
                        onMessage(
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    store.setEngineOption(scopeId, console, key, choice, choices.toSet())
                                }.fold(
                                    { "Saved. Return to gameplay to apply." },
                                    { "Display choice was not saved." },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
    Text(
        "Auto uses stacked screens in portrait. In landscape, touch controls must fit beside both screens.",
    )
}

/** Render the real surround over a shared 4:3 sample, independent of gameplay configuration. */
@Composable
private fun DisplaySample(
    label: String,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    percent: Int = 100,
    alignment: String? = null,
    landscape: Boolean = true,
    border: DisplaySettingsStore.Border = DisplaySettingsStore.Border.OFF,
    onPick: () -> Unit,
) {
    val look = com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance()
    val w = if (landscape)740 else 393
    val h = if (landscape)360 else 852
    val bounds =
        if (landscape) {
            CartdeckViewportPolicy.NormalizedRect(
                0.2f,
                0.038f,
                0.8f,
                0.963f,
            )
        } else {
            CartdeckViewportPolicy.NormalizedRect(0.05f, 0.1f, 0.95f, 0.411f)
        }
    val fit = CartdeckViewportPolicy.scaledAperture(bounds, percent, alignment)
    val rect = androidx.compose.ui.geometry.Rect(fit.left * w, fit.top * h, fit.right * w, fit.bottom * h)
    val accent = MaterialTheme.colorScheme.primary
    Card(
        onClick = onPick,
        enabled = enabled,
        modifier =
            modifier.semantics {
                selected = active
            },
        border = if (active) androidx.compose.foundation.BorderStroke(2.dp, accent) else null,
    ) {
        androidx.compose.ui.layout.Layout(
            modifier =
                Modifier.fillMaxWidth().height(
                    if (landscape)64.dp else 102.dp,
                ),
            content = {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f),
                ) {
                    Box(Modifier.size(w.dp, h.dp).background(Color.Black)) {
                        Canvas(Modifier.size(w.dp, h.dp)) {
                            drawRect(accent, rect.topLeft, rect.size)
                            drawCircle(Color.White, rect.height * 0.18f, rect.center)
                        }
                        if (border != DisplaySettingsStore.Border.OFF) {
                            com.swordfish.lemuroid.app.mobile.feature.game.CartdeckConsoleShell(
                                look.tokens,
                                rect,
                                androidx.compose.ui.geometry.Rect(0f, 0f, w.toFloat(), h.toFloat()),
                                landscape,
                                minimal = border == DisplaySettingsStore.Border.MINIMAL,
                            )
                        }
                    }
                }
            },
        ) { children, c ->
            val preview = children.single().measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
            val factor = minOf(c.maxWidth.toFloat() / w, c.maxHeight.toFloat() / h)
            layout(c.maxWidth, c.maxHeight) {
                preview.placeWithLayer(
                    ((c.maxWidth - w * factor) / 2).toInt(),
                    ((c.maxHeight - h * factor) / 2).toInt(),
                ) {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = factor
                    scaleY = factor
                }
            }
        }
        Text(
            label + if (active)" · selected" else "",
            Modifier.padding(6.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun DisplayOrientationGuide(choice: String) {
    val colour = MaterialTheme.colorScheme.primary
    val ratio =
        when {
            choice.contains("16:9") -> 16f / 9f
            choice.contains("4:3") -> 4f / 3f
            choice.contains("portrait", true) -> 0.55f
            choice.contains("landscape", true) -> 1.85f
            choice == "Side-by-side" || choice == "Stacked" -> 4f / 3f
            else -> return
        }
    Canvas(Modifier.fillMaxWidth().height(64.dp)) {
        val vertical = choice == "Stacked"
        val horizontal = choice == "Side-by-side"
        val rows = if (vertical)2 else 1
        val columns = if (horizontal)2 else 1
        val h = minOf(size.height / rows, size.width / columns / ratio) * 0.9f
        val w = h * ratio
        repeat(rows * columns) { i ->
            val x = if (horizontal) (i - 0.5f) * (w + 4.dp.toPx()) else 0f
            val y = if (vertical) (i - 0.5f) * (h + 2.dp.toPx()) else 0f
            drawRect(colour, center + Offset(x - w / 2, y - h / 2), Size(w, h))
        }
    }
}
