package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.provider.Settings
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import kotlin.math.sin

internal val LocalDraftCart =
    staticCompositionLocalOf {
        com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity()
    }

@Composable
internal fun Celebration(
    success: Boolean,
    event: CartEvent = CartEvent.ACHIEVEMENT,
) {
    val clock = LocalStudioClock.current
    LaunchedEffect(success, event) { if (success) clock?.signal(event) }
}

@Composable
internal fun Modifier.navigationLift(selected: Boolean): Modifier {
    val a = LocalShelfAppearance.current
    if (!selected || Adjustment.Interface.read(a) == 0) return this
    val clock = studioClock(a) ?: return this
    val style = remember(a) { MotionStyle(a) }
    return graphicsLayer {
        val t = ((clock.time.longValue - clock.reaction) / 420f).coerceIn(0f, 1f)
        translationY = -sin(t*3.14159f) * style.amount * 5f
    }
}

internal class StudioClock {
    val time = mutableLongStateOf(0L)
    var users by mutableIntStateOf(0)
    var reaction by mutableLongStateOf(0L)

    var cue by mutableStateOf(CartEvent.HELLO)
    var cueTime by mutableLongStateOf(0L)

    private var pending: CartEvent? = null
    private var lastReturn = 0

    fun entered(revision: Int) {
        if (revision > lastReturn) {
            lastReturn = revision
            signal(CartEvent.RETURN)
        } else if (revision == 0 && time.longValue == 0L && cue == CartEvent.HELLO) {
            signal(CartEvent.HELLO)
        }
    }

    fun launch(approved: Boolean) {
        if (approved) signal(CartEvent.LAUNCH)
    }

    fun applied(confirmed: Boolean) {
        if (confirmed) signal(CartEvent.APPLIED)
    }

    fun advance(delta: Long) {
        time.longValue += delta
        if (time.longValue - cueTime >= 1600L) pending?.let { signal(it) }
    }

    fun signal(event: CartEvent) {
        // Achievement reveal and return can arrive in either order in the same frame.
        if (time.longValue - cueTime < 1600L &&
            (
                (cue == CartEvent.RETURN && event == CartEvent.ACHIEVEMENT) ||
                    (cue == CartEvent.ACHIEVEMENT && event == CartEvent.RETURN)
            )
        ) {
            pending = event
            return
        }
        pending = null
        cue = event
        cueTime = time.longValue
        react()
    }

    fun react() {
        reaction = time.longValue
    }
}

internal val LocalStudioClock = staticCompositionLocalOf<StudioClock?> { null }

@Composable
internal fun LivingCollection(
    enabled: Boolean,
    event: Any?,
    appearance: ShelfAppearance,
    content: @Composable () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val clock = remember { StudioClock() }
    val used = clock.users > 0
    var allowed by remember { mutableStateOf(android.animation.ValueAnimator.areAnimatorsEnabled()) }
    LaunchedEffect(event) { clock.react() }
    LaunchedEffect(enabled, lifecycle, used) {
        if (!enabled) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            allowed = scale > 0f && android.animation.ValueAnimator.areAnimatorsEnabled()
            if (!allowed || !used) return@repeatOnLifecycle
            clock.react()
            var previous = 0L
            while (isActive) {
                withInfiniteAnimationFrameNanos { now ->
                    if (previous == 0L) previous = now
                    val delta = now - previous
                    if (delta >= 30000000L) {
                        clock.advance((delta.coerceAtMost(100000000L) / 1000000f / scale).toLong())
                        previous = now
                    }
                }
            }
        }
    }
    val currentSection = remember { mutableStateOf<String?>(null) }
    CompositionLocalProvider(
        LocalSectionFocus provides currentSection,
        LocalShelfEditor provides remember { mutableStateOf(false) },
        LocalStudioClock provides if (enabled && allowed) clock else null,
    ) {
        com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme(appearance, content)
    }
}

@Composable
internal fun studioClock(a: ShelfAppearance): StudioClock? {
    val clock = LocalStudioClock.current ?: return null
    if (a.highContrast || a.reducedMotion || Adjustment.Motion.read(a) == 1 ||
        Adjustment.Energy.read(a) == 0
    ) {
        return null
    }
    DisposableEffect(clock) {
        clock.users++
        onDispose { clock.users-- }
    }
    return clock
}

// Background, finish, character, rail cadence and direction. Ink always follows the authored palette.
internal data class Choreography(val sky: Int, val finish: Int, val character: Int, val rail: Int, val direction: Int)

internal object MotionLibrary {
    private val recipes =
        buildMap<String, Choreography> {
            fun group(
                ids: String,
                sky: Int,
                finish: Int,
                character: Int,
                rail: Int,
                direction: Int,
            ) {
                ids.split(" ").forEach { put(it, Choreography(sky, finish, character, rail, direction)) }
            }
            group("ascension", 4, 8, 8, 5, 3)
            group("phantom-spirit", 9, 16, 13, 6, 2)
            group("roxy-retro-lounge", 5, 10, 2, 7, 1)
            group("ring-general", 4, 18, 11, 9, 3)
            group("speed-foundry", 14, 14, 14, 5, 1)
            group("three-kingdoms relic-archive relic-kingdom", 12, 18, 8, 5, 3)
            group("arcana-gilded-002 duel-archive", 13, 18, 10, 8, 3)
            group("thunder thunder-circuit mecha-hangar", 14, 14, 5, 5, 3)
            group("fusion-sentinel emerald-reactor", 5, 13, 5, 6, 3)
            group("ocean tidal-pearl mermaid-cove", 10, 9, 15, 6, 1)
            group("beach-league coral-horizon", 10, 13, 16, 8, 1)
            group("orange street-five fare-rush", 4, 15, 14, 5, 1)
            group("kart-workshop rally-roadbook circuit-grand-prix", 14, 8, 17, 5, 1)
            group("crimson ember-carbon final-round impact-yard boss-rush", 4, 18, 11, 9, 2)
            group("violet orbital-vanguard orbit-navigator orbital-archive", 11, 11, 12, 8, 3)
            group("deep-signal aerial-ace", 9, 16, 12, 6, 3)
            group("stealth-acid-001 night-recon", 8, 14, 5, 5, 2)
            group("carbon obsidian-theatre midnight-disc indigo-vault", 5, 15, 8, 6, 2)
            group("ice glacier-chrome crystal-eternity", 7, 16, 13, 6, 1)
            group("crystal-portable moon-prism", 13, 9, 15, 8, 1)
            group("wildbound-forge-003 pocket-expedition creature-sanctuary", 6, 17, 17, 6, 1)
            group("dungeon-rest fairy-garden", 6, 9, 9, 8, 1)
            group("rhythm-district remix-lab", 14, 11, 14, 7, 3)
            group("neon-hearts starlight-stage ribbon-tempo", 13, 10, 2, 7, 3)
            group("rose-gold petal-circuit peach-court", 12, 9, 15, 6, 1)
            group("sweet-quest sunbeam-social", 9, 17, 16, 8, 1)
            group("strawberry-sprint glitter-arena", 13, 12, 14, 7, 1)
            group("buzzer-beater baseline-rival counter-attack", 4, 19, 11, 9, 1)
            group("last-over oval-legends", 9, 15, 8, 5, 1)
            group("city-sandbox survivor-academy", 8, 16, 12, 6, 1)
            group("signature-005 light-004", 1, 17, 1, 2, 1)
            group("evolution-lab polygon-playground motion-studio", 14, 13, 9, 7, 2)
            group("disc-dawn dual-deck twin-pocket", 14, 19, 5, 5, 2)
            group("velocity-cobalt street-pocket pocket-advance circuit-ring", 4, 14, 4, 5, 2)
            group("retro-1989 pixel-museum eight-bit-revival sixteen-bit-dream dos-workshop", 5, 18, 4, 5, 1)
            group("arcade-strafe pocket-chromatic", 5, 11, 4, 7, 2)
            group("c11-prism-palace", 14, 9, 15, 7, 3)
            group("c11-enchanted-grove", 6, 13, 9, 6, 1)
            group("c11-chrome-society", 4, 8, 8, 2, 2)
            group("c11-midnight-aurora", 2, 16, 13, 8, 3)
            group("c11-disco-dream", 13, 11, 14, 7, 2)
        }

    fun find(id: String?) =
        recipes[
            id.orEmpty().removePrefix("c06-").removePrefix("c07-")
                .removePrefix("heritage-").removePrefix("c08-"),
        ]
}

internal fun String.motionKey(): Int = hashCode() and Int.MAX_VALUE

private val motionSources by lazy {
    CartdeckCuratedDesigns.designs.associate { it.id.motionKey() to it.id }
}

private val overlaySources by lazy {
    OverlayRecipe.collections.entries.associate { it.value.pattern to it.key }
}

internal class MotionStyle(a: ShelfAppearance) {
    // Named variants preserve artwork IDs even when the curated collection ID is cleared.
    private val collection =
        a.curatedDesignId ?: motionSources[Adjustment.Origin.read(a)]
            ?: StudioEleven.designs.getOrNull(Adjustment.Source.read(a) - 1)?.id
            ?: overlaySources[a.patternId] ?: a.patternId.removeSuffix("-pattern").takeIf {
            it.startsWith("c06-") || it.startsWith("c07-") || it.startsWith("c08-")
        }
    private val edition = StudioEleven.designs.firstOrNull { it.id == collection }
    val world = Adjustment.World.read(a).takeIf { it != 0 } ?: edition?.colours?.get("studio.Source")?.toInt() ?: 0
    private val recipe = MotionLibrary.find(collection)
    val ascension = collection == "c06-ascension"
    val flow = Adjustment.Flow.read(a).takeIf { it != 0 } ?: if (ascension) 4 else 1
    val trace =
        if (Adjustment.Trace.key in a.custom) {
            Adjustment.Trace.factor(a)
        } else if (ascension) {
            .78f
        } else {
            0f
        }
    val sky = Adjustment.Atmosphere.read(a).takeIf { it != 0 } ?: recipe?.sky ?: 1
    val second = Adjustment.Layer.read(a).takeIf { it in 2..14 && it != sky }
    val finish = Adjustment.Sheen.read(a).takeIf { it != 0 } ?: recipe?.finish ?: 1
    val collectionCharacter = recipe?.character ?: 1
    val character = Adjustment.Character.read(a).takeIf { it != 0 } ?: collectionCharacter
    val rail = Adjustment.Pulse.read(a).takeIf { it != 0 } ?: recipe?.rail ?: 1
    val direction = Adjustment.Direction.read(a).takeIf { it != 0 } ?: recipe?.direction ?: 1
    val amount =
        if (a.reducedMotion || a.highContrast) {
            0f
        } else {
            Adjustment.Energy.factor(a) *
                when (Adjustment.Motion.read(a)) {
                    1 -> 0f
                    2 -> .32f
                    4 -> 1.25f
                    else -> .72f
                }
        }
    val speed = Adjustment.Tempo.factor(a)
    val period = 6800 + (collection.orEmpty().hashCode() and 4095)

    // Positive offsets peak earlier. Higher row indices are physically lower.
    fun rowOffset(row: Int) = row * if (direction == 3) .15f else -.15f

    fun cycle(
        time: Long,
        offset: Float = 0f,
    ): Float {
        val raw = (time % (period * 10000L)).toFloat() * speed / period + offset
        return (raw % 1f).let { if (direction == 2) 1f - it else it }
    }
}

@Composable
internal fun Modifier.livingFinish(
    a: ShelfAppearance,
    active: Boolean,
    seed: Int,
    layer: Int = 0,
    front: Boolean = false,
): Modifier {
    val style = remember(a) { MotionStyle(a) }
    val mode =
        when (layer) {
            1 -> style.sky
            2 ->
                if (Adjustment.Hardware.read(a) == 1) {
                    Adjustment.HardwareFinish.read(a).takeIf { it != 0 } ?: style.finish.takeIf { it >= 8 } ?: 7
                } else {
                    1
                }
            else -> style.finish
        }
    val wide = layer == 1
    val scenery = wide && (style.world in 1..5 || style.second != null || style.flow > 1)
    if (a.highContrast || (mode == 1 && !active && !scenery && (layer != 0 || style.trace == 0f)))return this
    val clock =
        if (mode == 1 && !active && style.trace == 0f && style.second == null && !scenery) {
            null
        } else {
            studioClock(
                a,
            )
        }
    val expanded = if (wide)mode >= 6 else mode >= 8
    if (clock == null && !expanded && !scenery)return this
    val ink =
        when (if (wide) Adjustment.Tint.read(a) else 0) {
            1 -> Color(0xFFFFE3A2)
            2 -> Color(0xFF88FFDD)
            3 -> Color(0xFFE4A1FF)
            4 -> Color(0xFFACEEFF)
            5 -> Color(0xFFFF9787)
            else -> LocalShelfMaterials.current.interactionAccent
        }
    val drift = Adjustment.Drift.read(a) == 1
    return this.graphicsLayer {
        if (active && clock != null) {
            val lift = style.amount * (1.3f + sin(clock.time.longValue * .002f))
            translationY = -lift
        }
    }.clipToBounds().drawWithCache {
        val extra =
            if (wide) {
                style.second?.let {
                    CollectionEffects(
                        size,
                        it,
                        ink,
                        0,
                        Adjustment.Density.factor(a) * .7f,
                        Adjustment.Depth.factor(a),
                        style.direction == 3,
                    )
                }
            } else {
                null
            }
        val energy =
            if (wide && style.flow > 1) {
                CollectionEffects(
                    size,
                    13 + style.flow,
                    ink,
                    0,
                    Adjustment.Density.factor(a),
                    Adjustment.Depth.factor(a),
                    style.direction == 3,
                )
            } else {
                null
            }
        val contour = if (layer == 0)ShellLight(size, front, mode, ink, style) else null
        val fx =
            if (layer != 0 && (expanded || scenery)) {
                CollectionEffects(
                    size,
                    mode,
                    ink,
                    style.world,
                    Adjustment.Density.factor(a),
                    Adjustment.Depth.factor(a),
                    style.direction == 3,
                )
            } else {
                null
            }
        val extent = if (style.direction == 3) size.height else size.width
        val strip = if (wide) extent * .52f else extent * .34f
        val tint = if (mode == 4 && !wide) Color(0xff77fff5) else ink
        val shine =
            listOf(
                Color.Transparent,
                tint,
                if (mode == 4 && !wide) Color(0xffff83db) else Color.White,
                Color.Transparent,
            )
        val brush =
            if (style.direction == 3) {
                Brush.verticalGradient(
                    shine,
                    0f,
                    strip,
                )
            } else {
                Brush.horizontalGradient(shine, 0f, strip)
            }
        val edge = Stroke((size.minDimension * .055f).coerceAtLeast(2f))
        val points =
            List(if (wide && mode == 3) 18 else 0) { i ->
                Offset(size.width * ((i * 47 + 9) % 101) / 101f, size.height * ((i * 29 + 1) % 97) / 97f)
            }
        onDrawWithContent {
            drawContent()
            val t = if (clock == null) .25f else style.cycle(clock.time.longValue, (seed and 15) / 16f)
            if (contour != null) {
                with(contour) { paint(if (drift)t else .25f, if (clock == null).43f else style.amount, active) }
                return@onDrawWithContent
            }
            if (energy != null) with(energy) { room(t, if (clock == null) .2f else style.amount) }
            if (extra != null)with(extra) { room((t + .37f) % 1f, if (clock == null).28f else style.amount * .68f) }
            if (fx != null) {
                val power = (if (clock == null) .43f else style.amount).coerceAtMost(1f)
                with(fx) {
                    if (wide)room(t, power) else material(t, power * (if (active)1f else .74f))
                }
            }
            if (mode == 1 || expanded || clock == null) return@onDrawWithContent
            val pulse = .52f - .45f * kotlin.math.cos(6.283f * t)
            val intensity = style.amount * if (active) 1f else .64f
            if (wide && mode == 2) {
                val x = size.width * (.5f + .45f * sin(6.283f * t))
                val y = size.height * (.5f + .32f * kotlin.math.cos(6.283f * t))
                drawCircle(ink, size.minDimension * .53f, Offset(x, y), intensity * .082f)
                drawCircle(ink, size.minDimension * .41f, Offset(size.width - x, size.height - y), intensity * .065f)
            } else if (wide && mode == 3) {
                points.forEachIndexed { i, p ->
                    drawCircle(ink, 1.8f + i % 3, p.copy(y = p.y + sin(t * 6.283f + i) * 7f), intensity * pulse)
                }
            } else if (wide && mode == 5) {
                val y = t * size.height
                drawRect(ink, Offset(0f, y), Size(size.width, 3f), intensity * .25f * pulse)
            } else if (wide || drift && mode != 7) {
                val x = (extent + strip) * (if (style.direction == 3) 1f - t else t) - strip
                val offset = if (style.direction == 3) Offset(0f, x) else Offset(x, 0f)
                val band = if (style.direction == 3) Size(size.width, strip) else Size(strip, size.height)
                val alpha =
                    if (wide) {
                        .12f
                    } else if (mode == 5) {
                        .54f
                    } else {
                        .32f
                    }

                translate(offset.x, offset.y) {
                    if (wide) {
                        drawRect(brush, size = band, alpha = alpha * intensity)
                    } else {
                        val thickness = size.minDimension * .045f
                        if (style.direction == 3) {
                            drawRect(brush, size = Size(thickness, strip), alpha = alpha * intensity)
                            drawRect(
                                brush,
                                Offset(size.width - thickness, 0f),
                                Size(thickness, strip),
                                alpha * intensity,
                            )
                        } else {
                            drawRect(brush, size = Size(strip, thickness), alpha = alpha * intensity)
                            drawRect(
                                brush,
                                Offset(0f, size.height - thickness),
                                Size(strip, thickness),
                                alpha * intensity,
                            )
                        }
                    }
                }
            }
            if (!wide && mode == 2) {
                repeat(4) { i ->
                    val top = (i + 1f) * size.minDimension * .009f
                    drawLine(Color.White, Offset(0f, top), Offset(size.width, top), alpha = intensity * pulse * .26f)
                }
            }
            if (!wide) {
                val gain =
                    when (mode) {
                        7 -> .55f
                        6 -> .16f
                        else -> .28f
                    }
                drawRoundRect(
                    if (mode == 6) Color.White else ink,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * .07f),
                    style = edge,
                    alpha = intensity * pulse * gain,
                )
            }
        }
    }
}

@Composable
internal fun MotionControls(
    a: ShelfAppearance,
    change: (Map<String, Long>) -> Unit,
    reset: (String) -> Unit,
    materials: Boolean = false,
) {
    Text(if (materials) "Material and contour" else "Combine an energy layer with two atmospheres.")
    val style = remember(a) { MotionStyle(a) }
    Text(
        listOf(
            Adjustment.Atmosphere.options[style.sky],
            Adjustment.Sheen.options[style.finish],
            Adjustment.Direction.options[style.direction],
            Adjustment.Flow.options[style.flow],
        ).joinToString(" · "),
    )
    val groups =
        remember {
            mapOf(
                "Rhythm" to listOf(Adjustment.Motion, Adjustment.Energy, Adjustment.Tempo, Adjustment.Direction),
                "Environment" to
                    listOf(
                        Adjustment.World, Adjustment.Atmosphere, Adjustment.Layer, Adjustment.Tint,
                        Adjustment.Density, Adjustment.Depth,
                    ),
                "Materials" to listOf(Adjustment.Sheen, Adjustment.Trace, Adjustment.Drift),
                "Rails" to listOf(Adjustment.Pulse, Adjustment.Lower),
                "Hardware" to listOf(Adjustment.Hardware, Adjustment.HardwareFinish),
                "Navigation" to listOf(Adjustment.Interface),
            )
        }
    var page by remember(materials) { mutableStateOf(if (materials) "Materials" else "Environment") }
    if (!materials) {
        Text("Energy layer")
        WorkshopTabs(Adjustment.Flow.options.indices.toList(), Adjustment.Flow.read(a), {
            Adjustment.Flow.options[it]
        }) { change(mapOf(Adjustment.Flow.key to it.toLong())) }
        TextButton(onClick = { reset(Adjustment.Flow.key) }) { Text("Reset energy layer") }
        if (a.highContrast || a.reducedMotion || style.amount == 0f) {
            Text("Motion is paused by the current accessibility or rhythm settings.")
        } else if (Adjustment.Density.read(a) == 0) {
            Text("Increase particle density to see energy effects.")
        }
        WorkshopTabs(groups.keys.filterNot { it == "Materials" }, page, { it }) { page = it }
    }
    groups.getValue(page).forEach { item ->
        val value = item.read(a)
        Text(item.title + if (item.options.isEmpty()) " · $value%" else "")
        if (item.options.isEmpty()) {
            Slider(
                value.toFloat(),
                { change(mapOf(item.key to it.toLong())) },
                valueRange = item.bounds.first.toFloat()..item.bounds.last.toFloat(),
            )
        } else {
            WorkshopTabs(
                item.options.indices.toList(),
                value,
                { item.options[it] },
                { change(mapOf(item.key to it.toLong())) },
            )
        }
        TextButton(onClick = { reset(item.key) }) { Text("Reset ${item.title.lowercase()}") }
    }
}
