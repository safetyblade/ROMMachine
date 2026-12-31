package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

private const val TAU = 6.2831855f

// Geometry, brushes and particle seeds are rebuilt only on a size or style change.
internal class CollectionEffects(
    bounds: Size,
    private val mode: Int,
    private val ink: Color,
    private val world: Int,
    density: Float,
    private val depth: Float,
    private val vertical: Boolean,
) {
    private val w = bounds.width
    private val h = bounds.height
    private val u = bounds.minDimension
    private val particles =
        List(if (mode in 2..17) (density * 36).toInt() else 0) { i ->
            Offset(((i * 37 + 13) % 101) / 101f, ((i * 53 + 5) % 97) / 97f)
        }
    private val frame = Stroke((u * .048f).coerceAtLeast(1f))
    private val corners = CornerRadius(u * .07f)
    private val accent = Color(0xFFFFB8E4)
    private val aqua = Color(0xFF83F8EE)
    private val sheen =
        Brush.linearGradient(
            when (mode) {
                8 -> listOf(Color.Black, Color.White, Color.DarkGray, Color.White, ink)
                9 -> listOf(Color.White, accent, aqua, Color.White)
                10, 11 -> listOf(aqua, accent, Color.Yellow, Color.Magenta, aqua)
                16 -> listOf(Color.White, Color.Transparent, Color.White)
                18 -> listOf(Color(0xFF9F662C), Color(0xFFFFEEB3), Color.White, Color(0xFFC68832))
                19 -> listOf(ink, aqua, accent, ink)
                else -> listOf(ink, Color.White, ink)
            },
            Offset.Zero,
            Offset(w, h),
        )
    private val motif =
        Path().apply {
            when (world) {
                1 ->
                    repeat(7) { i ->
                        moveTo(w * .62f, h * .38f)
                        lineTo(w * (i - 2) * .3f, 0f)
                        lineTo(w * (i - 1.6f) * .3f, 0f)
                        close()
                    }
                2 ->
                    repeat(11) { i ->
                        val x = if (i % 2 == 0)0f else w
                        val y = h * i * .09f
                        val end = if (i % 2 == 0)w * .24f else w * .76f
                        moveTo(x, y)
                        cubicTo(x, y - h * .08f, end, y - h * .06f, end, y - h * .12f)
                        cubicTo(end, y, x, y + h * .02f, x, y)
                    }
                4 ->
                    repeat(2) { layer ->
                        moveTo(0f, h * (.3f + layer * .1f))
                        cubicTo(.32f * w, h * .08f, .55f * w, h * .65f, w, .15f * h)
                        cubicTo(.7f * w, .67f * h, .28f * w, .1f * h, 0f, h * (.36f + layer * .1f))
                        close()
                    }
            }
        }

    fun DrawScope.room(
        t: Float,
        amount: Float,
    ) {
        val phase = TAU * t
        val base = .09f + depth * .09f
        translate(0f, sin(phase) * amount * depth * h * .025f) {
            when (world) {
                1, 2, 4 -> drawPath(motif, sheen, base)
                3 ->
                    repeat(6) { i ->
                        drawCircle(ink, u * (.25f + i * .065f), Offset(.88f * w, .23f * h), base, style = frame)
                    }
                5 ->
                    repeat(60) { i ->
                        val side = w / 10f
                        drawRect(
                            if (i % 2 == 0)accent else ink,
                            Offset(i % 10 * side, i / 10 * side),
                            Size(.89f * side, .89f * side),
                            base * (.5f + .3f * sin(phase + i)),
                        )
                    }
            }
        }
        particles.forEachIndexed { i, p ->
            val r = u * (.002f + i % 4 * .0011f)
            val flicker = .55f + .35f * sin(phase + i)
            val fall = ((p.y + t * (1 + i % 2)) % 1f) * h
            val x = w * (p.x + .032f * sin(phase + i) * depth)
            val point = Offset(x, if (vertical) h - fall else fall)
            val alpha = amount * flicker
            when (mode) {
                15 ->
                    if (i < 3) {
                        val ring = (t + i / 3f) % 1f
                        drawCircle(ink, u * (.08f + ring * .68f), center, amount * (1f - ring) * .44f, style = frame)
                    }
                16 -> {
                    val d = i.toFloat() / particles.size
                    val offset = .5f + .25f * depth * sin(phase + d * TAU)
                    val a = if (vertical) Offset(offset * w, (1f - d) * h) else Offset(d * w, offset * h)
                    val next = (i + 1f) / particles.size
                    val bend = .5f + .25f * depth * sin(phase + next * TAU)
                    val b = if (vertical) Offset(bend * w, (1f - next) * h) else Offset(next * w, bend * h)
                    drawLine(ink, a, b, u * .072f, alpha = amount * .12f)
                    drawLine(ink, a, b, u * .012f, alpha = amount * .46f)
                    drawLine(Color.White, a, b, u * .003f, alpha = alpha * .7f)
                }
                17 -> {
                    val spark = if (vertical) point else Offset(w * fall / h.coerceAtLeast(1f), p.y * h)
                    val fade = sin(3.14159f * fall / h.coerceAtLeast(1f)).coerceAtLeast(0f)
                    drawCircle(ink, r * 4f, spark, alpha * .22f * fade)
                    drawCircle(ink, r * 1.45f, spark, alpha * .92f * fade)
                    drawCircle(Color.White, r * .66f, spark, alpha * fade)
                }
                2 -> if (i < 3)drawCircle(ink, u * .35f, Offset(x, h * p.y), alpha * .12f)
                3 -> drawCircle(ink, r, Offset(x, h * p.y), alpha)
                4 -> if (i == 0)drawRect(ink, Offset(t * w, 0f), Size(w * .06f, h), alpha * .22f)
                5 -> if (i == 0)drawRect(ink, Offset(0f, t * h), Size(w, 2f), alpha * .45f)
                6 -> {
                    val light = Offset(x, h * (p.y + .04f * cos(phase + i)))
                    drawCircle(ink, r * 3, light, alpha * .22f)
                    drawCircle(Color.White, r, light, alpha)
                }
                7 -> drawCircle(Color.White, r, point, alpha)
                8 -> drawLine(ink, point, Offset(x - r * 2, fall + r * 7), r * .36f, alpha = alpha)
                9 ->
                    if (i % 3 == 0) {
                        drawOval(
                            ink,
                            Offset(w * ((p.x + t) % 1f) * 1.6f - w * .6f, p.y * h),
                            Size(w * .55f, r * 22),
                            alpha * .13f,
                        )
                    }
                10 ->
                    drawLine(
                        ink,
                        Offset(x, 0f),
                        Offset(x + w * .18f * sin(phase + p.y), h),
                        r * 6,
                        alpha = alpha * .09f,
                    )
                11 ->
                    drawCircle(
                        ink,
                        r,
                        Offset(w * (.5f + p.x * .55f * cos(phase + i)), h * (.5f + p.y * .55f * sin(phase + i))),
                        alpha,
                    )
                12 ->
                    rotate(
                        360 * t + i * 37f,
                        point,
                    ) { drawOval(if (i % 2 == 0)ink else accent, point, Size(r * 4, r * 2), alpha) }
                13 -> {
                    val a = Offset(x, h * p.y)
                    drawLine(ink, a - Offset(r * 2, 0f), a + Offset(r * 2, 0f), r * .6f, alpha = alpha)
                    drawLine(Color.White, a - Offset(0f, r * 2), a + Offset(0f, r * 2), r * .6f, alpha = alpha)
                }
                14 ->
                    rotate(90 * t, point) {
                        drawRect(
                            ink,
                            point - Offset(r * 6, r * 6),
                            Size(r * 12, r * 12),
                            alpha * .5f,
                            style = Stroke(r * .52f),
                        )
                    }
            }
        }
    }

    fun DrawScope.material(
        t: Float,
        amount: Float,
    ) {
        val pulse = .5f - .5f * cos(TAU * t)
        val strength = amount * (.52f + .26f * pulse)
        drawRoundRect(sheen, cornerRadius = corners, style = frame, alpha = strength)
        val width = u * .019f
        val n = if (mode == 15) 4 else 1
        repeat(n) { i ->
            val inset = width * (.4f + .36f * i)
            val start = if (vertical)Offset(inset, h * (1f - t)) else Offset(w * t, inset)
            val end = if (vertical)Offset(inset, h * (1f - t) - h * .17f) else Offset(w * t + w * .17f, inset)
            when (mode) {
                12 ->
                    repeat(18) { j ->
                        drawCircle(
                            Color.White,
                            width * .65f,
                            Offset(width, h * j / 18),
                            strength * (.5f + .5f * sin(TAU * t + j)),
                        )
                    }
                14 ->
                    repeat(9) { j ->
                        val at = Offset(w * (j + .5f) / 9f, width)
                        drawLine(ink, at, at + Offset(w * .065f, 0f), width * .38f, alpha = strength)
                        drawCircle(Color.White, width * .6f, at, strength * (.5f + .5f * sin(TAU * (t - j / 9f))))
                    }
                13, 17 ->
                    drawRoundRect(
                        if (mode == 13)ink else Color.White,
                        cornerRadius = corners,
                        style = frame,
                        alpha = amount * (if (mode == 13).16f else .38f),
                    )
                else ->
                    drawLine(
                        if (mode == 10 || mode == 11)lerp(aqua, accent, pulse) else Color.White,
                        start,
                        end,
                        if (n > 1)width * .25f else width,
                        alpha = strength,
                    )
            }
        }
        if (mode == 11) {
            repeat(12) { i ->
                drawLine(
                    ink,
                    Offset(w * i / 12, 0f),
                    Offset(w * i / 12 + width, width),
                    width * .52f,
                    alpha = strength,
                )
            }
        }
    }
}

internal fun DrawScope.illuminate(
    mode: Int,
    track: Rect,
    phase: Float,
    gain: Float,
    ink: Color,
    reaction: Float,
) {
    if (mode == 1)return
    val count = if (mode in 5..7) 24 else 1
    repeat(count) { i ->
        val x = i.toFloat() / count
        val wave = .5f - .5f * cos(TAU * (phase - x))
        val tint =
            when (mode) {
                7, 8 -> lerp(ink, Color(0xFFFFA4D8), wave)
                5 -> lerp(ink, Color.White, wave * .55f)
                else -> Color.White
            }
        val value =
            when (mode) {
                5 -> if ((x - phase + 1f) % 1f < .22f)1f else .08f
                9 -> reaction
                else -> wave
            }
        drawRect(
            tint,
            track.topLeft + Offset(track.width * x, 0f),
            Size(track.width / count, track.height),
            (gain * value).coerceIn(0f, 1f),
        )
    }
}

internal fun DrawScope.railCadence(
    style: MotionStyle,
    lower: Int,
    pulse: StudioClock?,
    track: Rect,
    lighting: CartdeckLighting,
    accent: Color,
    rowIndex: Int,
) {
    if (pulse != null) {
        val time = pulse.time.longValue
        val zone = lighting.zone(CartdeckLighting.SHELF_RAIL, rowIndex)
        val level = zone.intensity * .004f * style.amount
        val tint = zone.colour?.let { Color(it) } ?: if (style.ascension)Color(0xFFFF932B) else accent
        val reaction = (1f - (time - pulse.reaction) / 800f).coerceIn(0f, 1f)

        fun phase(mode: Int) =
            style.cycle(
                time,
                when (mode) {
                    3, 5, 6, 7 -> style.rowOffset(rowIndex)
                    4 -> (rowIndex % 2) * .5f
                    else -> 0f
                },
            )
        if (style.direction == 3 && style.rail == 5) {
            val amount = .5f - .5f * cos(TAU * phase(5))
            drawRect(lerp(tint, Color.White, amount * .6f), track.topLeft, track.size, level * amount)
        } else {
            illuminate(style.rail, track, phase(style.rail), level, tint, reaction)
        }
        val second = Rect(0f, 0f, size.width, track.height)
        if (style.direction == 3 && lower == 5) {
            val glow = .5f - .5f * cos(TAU * (phase(5) - .055f))
            drawRect(tint, second.topLeft, second.size, level * glow)
        } else {
            illuminate(lower, second, phase(lower), level, tint, reaction)
        }
    }
}
