package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect

// Stored as bounded numeric overrides in the existing draft, named design and portable palette.
internal enum class Adjustment(
    val group: CreatorDomain,
    val title: String,
    val default: Int,
    val bounds: IntRange,
    val options: List<String> = emptyList(),
) {
    Gap(CreatorDomain.SHELF, "Extra row spacing", 0, 0..20),
    Rail(CreatorDomain.SHELF, "Shelf thickness", 9, 5..18),
    Backdrop(CreatorDomain.SHELF, "Background detail", 100, 0..100),
    Frame(CreatorDomain.CARTRIDGES, "Frame weight", 100, 50..180),
    Cover(CreatorDomain.CARTRIDGES, "Artwork scale", 100, 80..100),
    Title(CreatorDomain.CARTRIDGES, "Title alignment", 0, 0..2, listOf("Start", "Centre", "End")),
    Pad(CreatorDomain.HARDWARE, "Control fill opacity", 100, 40..100),
    Sweep(CreatorDomain.LIGHTING, "Shelf rail motion", 0, 0..2, listOf("Still", "Right", "Left")),
    Speed(CreatorDomain.LIGHTING, "Sweep duration", 4, 2..8),
    Motion(
        CreatorDomain.MOTION,
        "Motion preset",
        0,
        0..4,
        listOf("Collection", "Still", "Subtle", "Ambient", "Showcase"),
    ),
    Character(
        CreatorDomain.MOTION,
        "CARTY",
        0,
        0..7,
        listOf("Collection", "Classic", "Playful", "Relaxed", "Arcade", "Robot", "Floating", "Still"),
    ),
    Energy(CreatorDomain.MOTION, "Intensity", 75, 0..100),
    Tempo(CreatorDomain.MOTION, "Speed", 100, 25..175),
    Direction(CreatorDomain.MOTION, "Direction", 0, 0..3, listOf("Collection", "Right", "Left", "Up")),
    Atmosphere(
        CreatorDomain.MOTION,
        "Backdrop",
        0,
        0..14,
        listOf(
            "Collection",
            "Still",
            "Aurora",
            "Stars",
            "Reflection",
            "Scan",
            "Fireflies",
            "Snow",
            "Rain",
            "Clouds",
            "Underwater",
            "Cosmic",
            "Petals",
            "Glitter",
            "Geometry",
        ),
    ),
    Sheen(
        CreatorDomain.MATERIALS,
        "Cartridge finish",
        0,
        0..19,
        listOf(
            "Collection",
            "Still",
            "Brushed",
            "Polished",
            "Prism",
            "Foil",
            "Frost",
            "Edge",
            "Chrome",
            "Pearl",
            "Iridescent",
            "Holographic",
            "Glitter",
            "Resin",
            "Circuit",
            "Satin",
            "Glass",
            "Ceramic",
            "Embossed",
            "Gradient",
        ),
    ),
    Pulse(
        CreatorDomain.MOTION,
        "Upper rail",
        0,
        0..9,
        listOf(
            "Collection",
            "Still",
            "Breathe",
            "Sequence",
            "Alternate",
            "Cascade",
            "Wave",
            "Spectrum",
            "Cycle",
            "Reactive",
        ),
    ),
    Lower(
        CreatorDomain.MOTION,
        "Lower rail",
        0,
        0..9,
        listOf(
            "Linked",
            "Still",
            "Breathe",
            "Sequence",
            "Alternate",
            "Cascade",
            "Wave",
            "Spectrum",
            "Cycle",
            "Reactive",
        ),
    ),
    HardwareFinish(
        CreatorDomain.MOTION,
        "Hardware finish",
        0,
        0..19,
        listOf(
            "Collection",
            "Still",
            "Brushed",
            "Polished",
            "Prism",
            "Foil",
            "Frost",
            "Edge",
            "Chrome",
            "Pearl",
            "Iridescent",
            "Holographic",
            "Glitter",
            "Resin",
            "Circuit",
            "Satin",
            "Glass",
            "Ceramic",
            "Embossed",
            "Gradient",
        ),
    ),
    World(
        CreatorDomain.MOTION,
        "Scenery",
        0,
        0..6,
        listOf(
            "Collection",
            "Prism",
            "Grove",
            "Chrome",
            "Polar",
            "Disco",
            "Plain",
        ),
    ),
    Tint(
        CreatorDomain.MOTION,
        "Ambient ink",
        0,
        0..5,
        listOf(
            "Design",
            "Champagne",
            "Mint",
            "Orchid",
            "Ice",
            "Coral",
        ),
    ),
    Trace(CreatorDomain.MATERIALS, "Contour light", 0, 0..100),
    Origin(CreatorDomain.MOTION, "Motion source", 0, 0..Int.MAX_VALUE),
    Layer(
        CreatorDomain.MOTION,
        "Second atmosphere",
        0,
        0..14,
        Atmosphere.options.mapIndexed {
                i,
                n,
            ->
            if (i == 0)"None" else n
        },
    ),
    Source(CreatorDomain.MOTION, "Edition origin", 0, 0..5),
    Density(CreatorDomain.MOTION, "Particle density", 65, 0..100),
    Depth(CreatorDomain.MOTION, "Layer depth", 55, 0..100),
    Flow(CreatorDomain.MOTION, "Energy layer", 0, 0..4, listOf("Collection", "Off", "Ripples", "Ribbons", "Embers")),
    Drift(CreatorDomain.MATERIALS, "Moving colour", 1, 0..1, listOf("Off", "On")),
    Interface(CreatorDomain.MOTION, "Navigation", 1, 0..1, listOf("Still", "Lift")),
    Hardware(CreatorDomain.MOTION, "Hardware glint", 1, 0..1, listOf("Off", "On")),
    ;

    val key get() = "studio.$name"

    fun read(appearance: ShelfAppearance): Int =
        appearance.custom[key]?.takeIf { it in bounds.first.toLong()..bounds.last.toLong() }?.toInt() ?: default

    fun factor(appearance: ShelfAppearance) = read(appearance) / 100f

    companion object {
        fun valid(
            key: String,
            value: Long,
        ): Boolean = entries.any { it.key == key && value in it.bounds.first.toLong()..it.bounds.last.toLong() }
    }
}

@Composable
internal fun WorkshopAdjustments(
    domain: CreatorDomain,
    draft: ShelfAppearance,
    change: (Map<String, Long>) -> Unit,
    reset: (String) -> Unit,
) {
    val items = Adjustment.entries.filter { it.group == domain && it.ordinal < Adjustment.Motion.ordinal }
    if (domain == CreatorDomain.MOTION || domain == CreatorDomain.MATERIALS) {
        MotionControls(draft, change, reset, domain == CreatorDomain.MATERIALS)
    }
    if (items.isEmpty()) return
    var expanded by remember(domain) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide fine adjustments" else "Fine adjustments")
    }
    if (!expanded) return
    if (domain == CreatorDomain.LIGHTING) {
        Text(
            "Rail lighting requires an active zone. Find animation in Motion & Effects.",
        )
    }
    items.forEach { item ->
        val value = item.read(draft)
        val update: (Int) -> Unit = {
            if (it == item.default) reset(item.key) else change(mapOf(item.key to it.toLong()))
        }
        if (item.options.isEmpty()) {
            val unit =
                when (item) {
                    Adjustment.Gap, Adjustment.Rail -> " dp"
                    Adjustment.Speed -> " s"
                    else -> "%"
                }
            Text("${item.title} · $value$unit")
            Slider(
                value = value.toFloat(),
                onValueChange = { update(it.toInt()) },
                valueRange = item.bounds.first.toFloat()..item.bounds.last.toFloat(),
                steps = if (item.bounds.last <= 20) item.bounds.last - item.bounds.first - 1 else 0,
            )
        } else {
            Text(item.title)
            WorkshopTabs(item.options.indices.toList(), value, { item.options[it] }, update)
        }
        TextButton(onClick = { reset(item.key) }) { Text("Reset ${item.title.lowercase()}") }
    }
}

@Composable
internal fun railMotion(appearance: ShelfAppearance): androidx.compose.runtime.State<Float>? {
    if (appearance.reducedMotion || appearance.highContrast ||
        !appearance.lighting.active(CartdeckLighting.SHELF_RAIL, false) ||
        Adjustment.Sweep.read(appearance) == 0 || appearance.lighting.zone(CartdeckLighting.SHELF_RAIL).intensity == 0
    ) {
        return null
    }
    val reverse = Adjustment.Sweep.read(appearance) == 2
    val clock = studioClock(appearance) ?: return null
    val period = Adjustment.Speed.read(appearance) * 1000L
    return remember(clock, reverse, period) {
        androidx.compose.runtime.derivedStateOf {
            val t = clock.time.longValue % period / period.toFloat()
            if (reverse) 1.2f - t * 1.4f else t * 1.4f - .2f
        }
    }
}

internal fun DrawScope.railShine(
    track: Rect,
    fraction: Float?,
    lighting: CartdeckLighting,
) {
    if (fraction == null || track.width <= 0f) return
    val middle = track.left + fraction * track.width
    val radius = track.width * .18f
    clipRect(track.left, track.top, track.right, track.bottom) {
        val shine = Color.White.copy(alpha = lighting.zone(CartdeckLighting.SHELF_RAIL).intensity * .006f)
        drawRect(
            Brush.horizontalGradient(
                listOf(Color.Transparent, shine, Color.Transparent),
                middle - radius,
                middle + radius,
            ),
        )
    }
}

internal fun ShelfAppearance.panelColour(
    key: String,
    fallback: Color,
    ink: Color,
): Color {
    val candidate = custom[key]?.let { Color(it.toInt()) } ?: return fallback
    return if (!highContrast && colorContrast(ink, candidate) >= 4.5f) candidate else fallback
}
