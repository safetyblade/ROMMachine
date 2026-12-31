package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ResolvedCartdeckAppearance

internal fun DrawScope.drawClipPanel(
    look: ResolvedCartdeckAppearance,
    phase: Float,
) {
    val tokens = look.tokens
    val panel = look.source.clipPanel
    when (panel.mode) {
        ClipPanelMode.BLACK -> drawRect(Color.Black)
        ClipPanelMode.SOLID -> drawRect(Color(panel.colour.toInt()).copy(alpha = 1f))
        ClipPanelMode.DYNAMIC -> drawCircuitBoard(tokens.accent, phase)
        ClipPanelMode.SIGNATURE,
        ClipPanelMode.CARBON,
        ClipPanelMode.SYNTHWAVE,
        ClipPanelMode.PIXEL_MOSAIC,
        ClipPanelMode.TOPOGRAPHIC,
        ClipPanelMode.HEX_MESH,
        ClipPanelMode.STARFIELD,
        ClipPanelMode.RACE_STRIPE -> {
            if (look.source.highContrast) drawRect(Color.Black)
            else drawClipPanelDesign(panel.mode)
        }
        ClipPanelMode.NATIVE -> {
            val edge = 8.dp.toPx()
            if (size.minDimension <= edge * 4) return
            val frame = Rect(edge, 0f, size.width - edge, size.height - edge)
            drawRect(tokens.chassis, frame.topLeft, frame.size)
            if (!look.source.highContrast) {
                drawCartdeckSurfaceDesign(
                    patternId = look.patternId, stampId = CartdeckSurfaceDesign.STAMP_NONE, frame = frame,
                    exclusions = emptyList(), lineColour = tokens.accent, stampColour = tokens.onChassis,
                    cellSize = maxOf(23.dp.toPx(), size.width / 14f), clearance = 7.dp.toPx(),
                    patternTint = tokens.details["patternInk"], finishId = look.finishId,
                )
            }
        }
    }
}

private fun DrawScope.drawCircuitBoard(
    accent: Color,
    phase: Float,
) {
    val unit = size.minDimension / 40f
    if (unit <= 0f) return
    val board = lerp(Color.Black, accent, 0.12f)
    val gold = Color(0xFFE1AA63)
    val light = lerp(accent, Color.White, 0.52f)
    drawRect(board)
    // Fan traces out from each side of the chip to plated vias.
    for (side in listOf(-1, 1)) {
        for (pin in -5..5) {
            val start = center + Offset(side * 5 * unit, pin * unit)
            val bend = start + Offset(side * (8 - kotlin.math.abs(pin)) * unit, 0f)
            val end = bend + Offset(side * kotlin.math.abs(pin) * 1.9f * unit, pin * 1.9f * unit)
            val via = Offset(center.x + side * (center.x - (2 + (pin + 5) % 3) * unit), end.y)
            val ink = if (pin % 3 == 0) gold else accent
            val trace = lerp(board, ink, 0.55f)
            drawLine(trace, start, bend, unit * 0.17f)
            drawLine(trace, bend, end, unit * 0.17f)
            drawLine(trace, end, via, unit * 0.17f)
            drawLine(gold, start, start + Offset(side * unit, 0f), unit * 0.5f)
            drawCircle(ink, unit * 0.52f, via, style = Stroke(unit * 0.2f))
            if (pin % 2 == 0) {
                val t = (phase + (pin + 5) * 0.17f) % 1f
                val point = end + (via - end) * t
                drawCircle(light.copy(alpha = 0.18f), unit, point)
                drawCircle(light, unit * 0.33f, point)
            }
        }
    }
    val chip = Size(10 * unit, 12 * unit)
    val corner = center - Offset(chip.width / 2, chip.height / 2)
    drawRect(Color(0xFF10171D), corner, chip)
    drawRect(accent, corner, chip, style = Stroke(unit * 0.18f))
    drawCircle(gold, unit * 0.4f, corner + Offset(unit, unit))
    drawArc(
        light,
        45f,
        270f,
        false,
        center - Offset(2 * unit, 2 * unit),
        Size(4 * unit, 4 * unit),
        style = Stroke(unit * 0.52f),
    )
    drawLine(light, center, center + Offset(2 * unit, 0f), unit * 0.52f)
}

/** Static decorative finishes shared by the Studio swatch and mounted panel.
 * All coordinates are relative to the actual drawable area; no input or layout changes.
 */
private fun DrawScope.drawClipPanelDesign(mode: ClipPanelMode) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val u = size.minDimension / 32f
    val pink = Color(0xFFFF2C9D)
    val cyan = Color(0xFF17DCE0)
    val navy = Color(0xFF0C1220)
    val gold = Color(0xFFF0B459)

    fun p(x: Float, y: Float) = Offset(w * x, h * y)

    clipRect {
        when (mode) {
            ClipPanelMode.SIGNATURE -> {
                drawRect(Brush.horizontalGradient(listOf(Color(0xFF141322), navy, Color(0xFF10282D))))
                for (i in 0..5) {
                    val x = 0.04f + i * 0.035f
                    drawLine(pink.copy(alpha = 0.18f + i * 0.10f), p(x, 0.05f), p(x + 0.22f, 0.94f), u * 0.34f)
                    drawLine(cyan.copy(alpha = 0.18f + i * 0.10f), p(1f - x, 0.05f), p(0.78f - x, 0.94f), u * 0.34f)
                }
                drawLine(pink, p(0f, 0.08f), p(0.5f, 0.08f), u * 0.4f)
                drawLine(cyan, p(0.5f, 0.08f), p(1f, 0.08f), u * 0.4f)
            }
            ClipPanelMode.CARBON -> {
                drawRect(Color(0xFF12161B))
                val tile = maxOf(1f, u * 3.2f, w / 64f)
                val cols = (w / tile).toInt() + 1
                val rows = (h / tile).toInt() + 1
                for (row in 0 until rows) for (col in 0 until cols) {
                    val origin = Offset(col * tile, row * tile)
                    val horizontal = (row + col) % 2 == 0
                    drawRect(if (horizontal) Color(0xFF252D35) else Color(0xFF171E25), origin, Size(tile, tile))
                    for (stripe in 1..3) {
                        val k = stripe * tile / 4f
                        val a = origin + if (horizontal) Offset(0f, k) else Offset(k, 0f)
                        val b = a + if (horizontal) Offset(tile, 0f) else Offset(0f, tile)
                        drawLine(Color(0xFF35414B), a, b, tile * 0.07f)
                    }
                }
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.3f))))
            }
            ClipPanelMode.SYNTHWAVE -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF151131), Color(0xFF54204E), navy)))
                val sunRadius = h * 0.25f
                drawCircle(Brush.verticalGradient(listOf(gold, pink), startY = h * 0.03f, endY = h * 0.53f), sunRadius, p(0.5f, 0.28f))
                for (i in 0..3) {
                    val y = h * (0.30f + i * 0.052f)
                    drawLine(Color(0xFF362047), Offset(w * 0.5f - sunRadius, y), Offset(w * 0.5f + sunRadius, y), u * 0.45f)
                }
                for (i in -8..8) {
                    drawLine(cyan.copy(alpha = 0.42f), p(0.5f, 0.55f), p(0.5f + i * 0.14f, 1f), u * 0.20f)
                }
                for (i in 0..5) {
                    val y = 0.55f + 0.45f * (i / 5f) * (i / 5f)
                    drawLine(pink.copy(alpha = 0.65f), p(0f, y), p(1f, y), u * 0.2f)
                }
            }
            ClipPanelMode.PIXEL_MOSAIC -> {
                drawRect(Color(0xFF101F2D))
                val tile = maxOf(1f, u * 3.4f, w / 54f)
                val palette = listOf(Color(0xFF152B3C), Color(0xFF24455B), Color(0xFF35677A), cyan, pink, Color(0xFF7C5F99))
                for (row in 0..(h / tile).toInt()) for (col in 0..(w / tile).toInt()) {
                    val seed = (row * 37 + col * 19 + row * col * 7) % 19
                    val ink = palette[if (seed < 11) seed % 3 else if (seed < 16) 2 else seed - 13]
                    drawRect(ink.copy(alpha = if (seed >= 16) 0.7f else 1f), Offset(col * tile, row * tile), Size(tile * 0.87f, tile * 0.87f))
                }
            }
            ClipPanelMode.TOPOGRAPHIC -> {
                drawRect(Color(0xFF0B2529))
                for (i in 0..10) {
                    val line = Path()
                    for (j in 0..48) {
                        val x = j / 48f
                        val wave = (kotlin.math.sin((x * 10f + i * 0.32f).toDouble()) * 0.12 +
                            kotlin.math.cos((x * 18f - i * 0.21f).toDouble()) * 0.05).toFloat()
                        val y = h * (i * 0.11f - 0.1f + wave)
                        if (j == 0) line.moveTo(0f, y) else line.lineTo(x * w, y)
                    }
                    drawPath(line, if (i % 3 == 0) cyan.copy(alpha = 0.66f) else Color(0xFF398380), style = Stroke(u * 0.22f))
                }
            }
            ClipPanelMode.HEX_MESH -> {
                drawRect(Brush.horizontalGradient(listOf(navy, Color(0xFF223D42), navy)))
                val r = maxOf(1f, u * 3.2f, w / 44f)
                val dx = r * 1.5f
                val dy = r * 1.732f
                for (col in 0..(w / dx).toInt() + 1) for (row in 0..(h / dy).toInt() + 1) {
                    val cx = col * dx
                    val cy = row * dy + if (col % 2 == 0) 0f else dy / 2f
                    val hex = Path()
                    for (k in 0..5) {
                        val a = k * kotlin.math.PI / 3.0
                        val x = cx + (r * kotlin.math.cos(a)).toFloat()
                        val y = cy + (r * kotlin.math.sin(a)).toFloat()
                        if (k == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
                    }
                    hex.close()
                    drawPath(hex, if ((row + col * 3) % 9 == 0) cyan.copy(alpha = 0.7f) else Color(0xFF42626C), style = Stroke(u * 0.23f))
                }
            }
            ClipPanelMode.STARFIELD -> {
                drawRect(Brush.horizontalGradient(listOf(Color(0xFF0C1935), Color(0xFF29183A), Color(0xFF101D36))))
                for (i in 0..79) {
                    val x = ((i * 193 + 17) % 997) / 997f
                    val y = ((i * 311 + 73) % 991) / 991f
                    val radius = u * (if (i % 11 == 0) 0.48f else 0.17f)
                    drawCircle(if (i % 5 == 0) cyan else Color.White.copy(alpha = 0.68f), radius, p(x, y))
                }
                drawLine(pink.copy(alpha = 0.55f), p(0.20f, 0.22f), p(0.43f, 0.69f), u * 0.24f)
                drawLine(cyan.copy(alpha = 0.55f), p(0.43f, 0.69f), p(0.72f, 0.33f), u * 0.24f)
                listOf(p(0.20f, 0.22f), p(0.43f, 0.69f), p(0.72f, 0.33f)).forEach { drawCircle(Color.White, u * 0.48f, it) }
            }
            ClipPanelMode.RACE_STRIPE -> {
                drawRect(Brush.horizontalGradient(listOf(Color(0xFF161B22), Color(0xFF313C44), Color(0xFF161B22))))
                val start = 0.28f
                val width = 0.16f
                val stripes = listOf(Color(0xFFEAE9DE), Color(0xFFE2A73D), Color(0xFFEAE9DE))
                for (i in stripes.indices) {
                    val x = start + i * 0.045f
                    val stripe = Path().apply {
                        moveTo(w * x, 0f)
                        lineTo(w * (x + 0.032f), 0f)
                        lineTo(w * (x + 0.032f + width), h)
                        lineTo(w * (x + width), h)
                        close()
                    }
                    drawPath(stripe, stripes[i])
                }
                val cell = maxOf(1f, h / 9f, w / 64f)
                for (row in 0..2) for (col in 0..(w / cell).toInt()) {
                    if ((row + col) % 2 == 0) drawRect(Color.White.copy(alpha = 0.16f), Offset(col * cell, h - (row + 1) * cell), Size(cell, cell))
                }
            }
            else -> Unit
        }
    }
}
