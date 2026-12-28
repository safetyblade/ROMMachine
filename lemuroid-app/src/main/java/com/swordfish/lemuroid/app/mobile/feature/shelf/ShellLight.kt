package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

internal fun cartridgeOutline(
    u: Float,
    front: Boolean,
): Path =
    if (front) {
        Path().apply {
            moveTo(46f * u, 6f * u)
            lineTo(274f * u, 6f * u)
            lineTo(314f * u, 46f * u)
            lineTo(314f * u, 354f * u)
            quadraticTo(314f * u, 384f * u, 284f * u, 384f * u)
            lineTo(36f * u, 384f * u)
            quadraticTo(6f * u, 384f * u, 6f * u, 354f * u)
            lineTo(6f * u, 46f * u)
            close()
        }
    } else {
        Path().apply {
            moveTo(20f * u, 4f * u)
            lineTo(74f * u, 4f * u)
            lineTo(90f * u, 20f * u)
            lineTo(90f * u, 320f * u)
            lineTo(74f * u, 336f * u)
            lineTo(20f * u, 336f * u)
            lineTo(4f * u, 320f * u)
            lineTo(4f * u, 20f * u)
            close()
        }
    }

// The stroke is centred on the shell edge. Keep only its interior half, clear of the label and aperture.
internal class ShellLight(
    size: Size,
    front: Boolean,
    private val mode: Int,
    private val ink: Color,
    private val style: MotionStyle,
) {
    private val u = size.width / (if (front)320f else 94f)
    private val shell = cartridgeOutline(u, front)
    private val height = size.height
    private val measure = PathMeasure().apply { setPath(shell, true) }
    private val segment = Path()
    private val band = Stroke(u * if (front)14f else 9f, join = StrokeJoin.Round)
    private val line = Stroke(u * if (front)5f else 2.8f, join = StrokeJoin.Round)
    private val steel = if (style.ascension)Color(0xFFFF9B43) else ink
    private val polish =
        Brush.linearGradient(
            when (mode) {
                4, 10, 11 -> listOf(Color.Cyan, Color.Magenta, Color.Yellow, Color.Cyan)
                5, 18 -> listOf(Color(0xFFBF782F), Color.White, Color(0xFFFFD77B), ink)
                8 -> listOf(steel, Color.White, Color.DarkGray, steel, Color.White, steel)
                9 -> listOf(Color.White, Color(0xFFFFBADA), Color(0xFF99FFEF), Color.White)
                16 -> listOf(Color.White, Color.Transparent, Color.White)
                19 -> listOf(ink, Color(0xFF84EFEF), Color(0xFFFFACD3), ink)
                else -> listOf(ink, Color.White, ink)
            },
            Offset.Zero,
            Offset(size.width, size.height),
        )

    private fun DrawScope.runLight(
        start: Float,
        span: Float,
        tint: Color,
        strength: Float,
        stroke: Stroke,
    ) {
        val n = measure.length
        val s = (start % 1f + 1f) % 1f
        segment.reset()
        measure.getSegment(s * n, ((s + span).coerceAtMost(1f)) * n, segment, true)
        if (s + span > 1f)measure.getSegment(0f, (s + span - 1f) * n, segment, true)
        drawPath(segment, tint, strength.coerceIn(0f, 1f), style = stroke)
    }

    fun DrawScope.paint(
        t: Float,
        power: Float,
        active: Boolean,
    ) {
        if (u <= 0f)return
        val pulse = .5f - .5f * cos(t * 6.283185f)
        val strength = (power * if (active)1.25f else 1f).coerceAtMost(1f)
        val moving = if (style.direction == 3)1f - t else t
        clipPath(shell) {
            val finish =
                when (mode) {
                    6, 13 -> .24f
                    7, 17 -> .8f
                    15 -> .36f
                    else -> .55f
                }
            if (mode != 1)drawPath(shell, polish, finish * strength, style = band)
            if (mode == 7 || active)drawPath(shell, ink, strength * (.45f + .4f * pulse), style = line)
            if (mode == 12 || mode == 14 || mode == 11) {
                repeat(19) { i ->
                    val x = i / 19f
                    val light = .5f + .45f * cos((t - x) * 6.283185f)
                    runLight(
                        x,
                        if (mode == 12).005f else .032f,
                        if (i % 2 == 0)ink else Color.White,
                        strength * light,
                        if (mode == 11)band else line,
                    )
                }
            }
            // Move opposite halves toward the crown together. A reversed loop still descends on one side.
            if (style.direction == 3 && (mode != 1 || style.trace > 0)) {
                val y = (1f - t) * height
                val reach = height * .16f
                val fade = sin(t * 3.14159f).coerceAtLeast(0f)
                clipRect(0f, y - reach, size.width, y + reach) {
                    if (mode != 1) drawPath(shell, Color.White, strength * fade * .78f, style = band)
                    drawPath(shell, steel, strength * style.trace * fade, style = line)
                }
                clipRect(0f, y - reach * .25f, size.width, y + reach * .25f) {
                    val gain = if (mode == 1) style.trace else 1f
                    drawPath(shell, Color.White, strength * fade * gain, style = line)
                }
                return@clipPath
            }
            if (mode != 1 && mode != 7) {
                val glint =
                    when (mode) {
                        10, 11 -> lerp(Color.Cyan, Color(0xFFFF96D7), pulse)
                        13 -> ink
                        else -> Color.White
                    }
                runLight(moving, if (mode == 2 || mode == 15).18f else .095f, glint, strength * .7f, line)
                if (mode == 8 || mode == 3 || mode == 16 || mode == 19) {
                    runLight(moving + .5f, .16f, steel, strength * .7f, band)
                    runLight(moving + .5f, .055f, Color.White, strength, line)
                }
            }
            if (style.trace > 0)runLight(moving + .23f, .14f, steel, strength * style.trace, line)
        }
    }
}
