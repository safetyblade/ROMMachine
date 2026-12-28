package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.min

/**
 * A player's cosmetic lighting recipe. The default OFF matches the original
 * shipped app exactly. No emulator, input, audio, camera or ROM dependencies.
 */
data class CartdeckLighting(
    val mode: String = MODE_OFF,
    val intensity: Int = 65,
    val colour: Long? = null,
    val zones: Set<String> = DEFAULT_ZONES,
    val finish: String = FINISH_GLOW,
    val zoneOverrides: Map<String, ZoneLight> = emptyMap(),
    val baseline: Int = 100,
) {
    companion object {
        const val MODE_OFF = "off"
        const val MODE_STATIC = "static"
        const val MODE_FEEDBACK = "feedback"
        const val MODE_CONTROLLER = "controller"

        const val FINISH_SOLID = "solid"
        const val FINISH_GLOW = "glow"
        const val FINISH_NEON = "neon"
        val finishes =
            linkedMapOf(
                FINISH_SOLID to "Solid",
                FINISH_GLOW to "Glow",
                FINISH_NEON to "Neon",
            )

        const val SCREEN = "screen"
        const val SIDE_RAILS = "side-rails"
        const val CONTROL_WELLS = "control-wells"
        const val SHELF_RAIL = "shelf-rail"

        val availableZones =
            linkedMapOf(
                SCREEN to "Screen surround",
                SIDE_RAILS to "Side rails",
                CONTROL_WELLS to "Control wells",
                SHELF_RAIL to "Cartridge shelf rail",
                "cartridge-edge" to "Cartridge edge",
                "ambient" to "Shelf ambience",
            )
        val DEFAULT_ZONES: Set<String> = setOf(SCREEN, SIDE_RAILS, CONTROL_WELLS, SHELF_RAIL)
    }

    fun validate(): CartdeckLighting {
        require(mode in setOf(MODE_OFF, MODE_STATIC, MODE_FEEDBACK, MODE_CONTROLLER)) { "Unsupported lighting mode" }
        require(finish in finishes) { "Unsupported lighting finish" }
        require(intensity in 0..100) { "Invalid lighting intensity" }
        require(colour == null || colour in 0L..0xFFFFFFFFL) { "Invalid lighting colour" }
        require(zones.all { it in availableZones }) { "Unsupported lighting zone" }
        require(baseline in 1..100)
        zoneOverrides.forEach { (id, z) -> z.validate(id) }
        return this
    }

    fun active(
        zone: String,
        highContrast: Boolean = false,
    ): Boolean =
        !highContrast && mode != MODE_OFF && intensity > 0 && zone in zones && zoneOverrides[zone]?.intensity != 0

    /**
     * Game Feedback adds no more than 35% of the baseline intensity, capped
     * at 100. Static and shelf-preview appearances never receive an event.
     */
    fun tint(
        accent: Color,
        feedbackStrength: Float = 0f,
    ): Color {
        val strength =
            if ((mode == MODE_FEEDBACK || mode == MODE_CONTROLLER) && feedbackStrength.isFinite()) {
                feedbackStrength.coerceIn(0f, 1f)
            } else {
                0f
            }
        val baseline = intensity.toFloat()
        val boost = min(baseline * 0.35f, 100f - baseline) * strength
        return (colour?.let { Color(it.toInt()) } ?: accent)
            .copy(alpha = ((baseline + boost) / 100f) * 0.78f)
    }
}

/** Static manufacturing-style LED tracks; bounds are validated before drawing. */
internal object CartdeckLightingGeometry {
    fun candidates(
        frame: Rect,
        video: Rect,
        controls: List<Rect>,
        thickness: Float,
        gap: Float,
        settings: CartdeckLighting,
        protectedRects: List<Rect> = emptyList(),
    ): List<Rect> {
        if (settings.mode == CartdeckLighting.MODE_OFF || settings.intensity == 0) return emptyList()
        if (frame.width <= thickness * 4 || frame.height <= thickness * 4) return emptyList()
        val strips = mutableListOf<Rect>()
        val t = thickness.coerceAtLeast(1f)
        val margin = maxOf(gap, t + 1f)
        if (CartdeckLighting.SCREEN in settings.zones) {
            // Place trim OUTSIDE the measured emulator aperture, never over a video pixel.
            val left = video.left - margin
            val right = video.right + margin
            val top = video.top - margin
            val bottom = video.bottom + margin
            strips += Rect(left, top, right, top + t)
            strips += Rect(left, bottom - t, right, bottom)
            strips += Rect(left, top, left + t, bottom)
            strips += Rect(right - t, top, right, bottom)
        }
        if (CartdeckLighting.SIDE_RAILS in settings.zones) {
            val y0 = frame.top + frame.height * 0.22f
            val y1 = frame.top + frame.height * 0.48f
            strips += Rect(frame.left + margin, y0, frame.left + margin + t, y1)
            strips += Rect(frame.right - margin - t, y0, frame.right - margin, y1)
        }
        if (CartdeckLighting.CONTROL_WELLS in settings.zones) {
            controls.take(12).forEach { control ->
                val half = control.width * 0.35f
                val cx = control.center.x
                strips +=
                    Rect(
                        cx - half,
                        control.bottom + margin,
                        cx + half,
                        control.bottom + margin + t,
                    )
            }
        }
        val blocked = listOf(video) + controls + protectedRects
        return strips.filter { strip ->
            strip.width > 0f && strip.height > 0f &&
                strip.left >= frame.left && strip.right <= frame.right &&
                strip.top >= frame.top && strip.bottom <= frame.bottom &&
                blocked.none { obstacle ->
                    strip.left < obstacle.right && strip.right > obstacle.left &&
                        strip.top < obstacle.bottom && strip.bottom > obstacle.top
                }
        }
    }
}

/** Called only by the existing passive manufacturing shell Canvas. No timers. */
internal fun DrawScope.drawCartdeckLighting(
    lighting: CartdeckLighting,
    accent: Color,
    video: Rect?,
    controls: List<Rect>,
    brand: List<Rect>,
    highContrast: Boolean,
    thickness: Float,
    clearance: Float,
    feedbackStrength: Float = 0f,
) {
    if (video == null || highContrast || lighting.mode == CartdeckLighting.MODE_OFF) return
    val frame = Rect(0f, 0f, size.width, size.height)
    val blocked = listOf(video) + controls + brand
    for (id in lighting.zones) {
        if (id in shelfZones) continue
        val resolved = lighting.zone(id)
        val strips =
            CartdeckLightingGeometry.candidates(
                frame = frame,
                video = video,
                controls = controls,
                thickness = thickness,
                gap = clearance,
                settings = resolved.copy(zones = setOf(id)),
                protectedRects = brand,
            )
        val colour = resolved.tint(accent, feedbackStrength)
        strips.forEach { strip ->
            val safeHalo = emissionBounds(strip, frame, blocked, thickness * 1.8f)
            drawLightingFinish(strip, colour, resolved.finish, safeHalo)
        }
    }
}

/** Shared bounded emission for real hardware and the live appearance preview. */
internal fun DrawScope.drawLightingFinish(
    strip: Rect,
    light: Color,
    finish: String,
    safeHalo: Rect? = null,
) {
    val radius = minOf(strip.width, strip.height) / 2f
    if (radius <= 0f || light.alpha <= 0f) return

    fun layer(
        fraction: Float,
        colour: Color,
    ) {
        val inset = radius * fraction
        val bounds = Rect(strip.left + inset, strip.top + inset, strip.right - inset, strip.bottom - inset)
        drawRoundRect(
            color = colour,
            topLeft = bounds.topLeft,
            size = bounds.size,
            cornerRadius = CornerRadius(radius - inset),
        )
    }

    // The model reserves response headroom. Normalise only the emissive channel.
    val power = kotlin.math.sqrt((light.alpha / 0.78f).coerceIn(0f, 1f))
    val neon = finish == CartdeckLighting.FINISH_NEON
    val solid = finish == CartdeckLighting.FINISH_SOLID
    if (safeHalo != null && !solid) {
        for (step in 3 downTo 1) {
            val falloff = step / 3f
            val bounds = androidx.compose.ui.geometry.lerp(strip, safeHalo, falloff)
            drawRoundRect(
                light.copy(alpha = power * (if (neon) .25f else .18f) * (1.3f - falloff)),
                bounds.topLeft,
                bounds.size,
                CornerRadius(minOf(bounds.width, bounds.height) / 2f),
            )
        }
    }
    // A dark seat keeps a light strip legible on white and yellow shells.
    layer(0f, Color.Black.copy(alpha = power * .78f))
    layer(.12f, light.copy(alpha = power))
    if (!solid) {
        val core = androidx.compose.ui.graphics.lerp(light, Color.White, if (neon) .85f else .36f)
        layer(if (neon) .52f else .35f, core.copy(alpha = power))
    }
}

/** Shrink a glow independently on each obstructed side, keeping the LED itself fixed. */
internal fun emissionBounds(
    strip: Rect,
    frame: Rect,
    blocked: List<Rect>,
    spread: Float,
): Rect {
    var bounds = strip.inflate(spread).intersect(frame)
    for (obstacle in blocked) {
        if (!bounds.overlaps(obstacle)) continue
        bounds =
            when {
                obstacle.bottom <= strip.top -> bounds.copy(top = obstacle.bottom)
                obstacle.top >= strip.bottom -> bounds.copy(bottom = obstacle.top)
                obstacle.right <= strip.left -> bounds.copy(left = obstacle.right)
                obstacle.left >= strip.right -> bounds.copy(right = obstacle.left)
                else -> return strip
            }
    }
    return bounds
}
