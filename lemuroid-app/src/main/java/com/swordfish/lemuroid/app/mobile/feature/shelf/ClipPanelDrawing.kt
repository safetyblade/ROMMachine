package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ResolvedCartdeckAppearance

internal fun clipPhase(millis: Long): Float = (millis % 2400L) / 2400f

@Composable
internal fun ClipPanelPreview(look: ResolvedCartdeckAppearance) {
    val animate =
        look.source.clipPanel.mode.animated &&
            !look.source.reducedMotion && !look.source.highContrast
    val phase =
        produceState(0.5f, animate) {
            value = 0.5f
            while (animate) {
                value = clipPhase(android.os.SystemClock.uptimeMillis())
                kotlinx.coroutines.delay(50L)
            }
        }
    Canvas(Modifier.fillMaxWidth().height(156.dp)) {
        drawClipPanel(look, phase.value)
    }
}

internal fun DrawScope.drawClipPanel(
    look: ResolvedCartdeckAppearance,
    phase: Float,
) {
    val tokens = look.tokens
    val panel = look.source.clipPanel

    fun colour(role: String): Color? =
        if (look.source.highContrast) {
            null
        } else {
            panel.colours[panel.mode.name + "." + role]?.let {
                Color(it.toInt()).copy(alpha = 1f)
            }
        }
    val accent = colour("Primary") ?: tokens.accent
    when (panel.mode) {
        ClipPanelMode.BLACK -> drawRect(Color.Black)
        ClipPanelMode.SOLID -> drawRect(Color(panel.colour.toInt()).copy(alpha = 1f))
        ClipPanelMode.DYNAMIC -> clipRect { drawCircuitBoard(accent, phase, colour("Highlight"), colour("Background")) }
        ClipPanelMode.PULSE, ClipPanelMode.ORBIT, ClipPanelMode.METER, ClipPanelMode.MATRIX,
        ClipPanelMode.WAVES, ClipPanelMode.RADAR, ClipPanelMode.GRID, ClipPanelMode.SPARK,
        ->
            clipRect { drawPanelPattern(panel.mode, accent, phase, colour("Highlight"), colour("Background")) }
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
    highlight: Color?,
    background: Color?,
) {
    val unit = size.minDimension / 40f
    if (unit <= 0f) return
    val board = background ?: lerp(Color.Black, accent, 0.12f)
    val gold = highlight ?: Color(0xFFE1AA63)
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
            // Stagger both banks. Each pulse follows the copper from chip to via or back.
            val t = (phase + (pin + 5) * 0.13f + if (side < 0) 0.5f else 0f) % 1f
            val first = (bend - start).getDistance()
            val middle = (end - bend).getDistance()
            val last = (via - end).getDistance()
            val length = first + middle + last
            if (length <= 0f) continue
            for (step in 6 downTo 0) {
                val age = t - step * 0.022f
                if (age < 0f) continue
                val d = length * if (pin % 2 == 0) age else 1f - age
                val point =
                    when {
                        d < first -> start + (bend - start) * (d / first)
                        d < first + middle -> bend + (end - bend) * ((d - first) / middle)
                        last > 0f -> end + (via - end) * ((d - first - middle) / last)
                        else -> via
                    }
                val power = 1f - step / 7f
                drawCircle(ink.copy(alpha = power * 0.23f), unit * power, point)
                drawCircle(light.copy(alpha = power), unit * (0.13f + power * 0.26f), point)
            }
        }
    }
    val chip = Size(10 * unit, 12 * unit)
    val corner = center - Offset(chip.width / 2, chip.height / 2)
    drawRect(Color(0xFF10171D), corner, chip)
    drawRect(accent, corner, chip, style = Stroke(unit * 0.18f))
    drawCircle(gold, unit * 0.4f, corner + Offset(unit, unit))
    drawArc(
        accent,
        phase * 360f,
        100f,
        false,
        center - Offset(3 * unit, 3 * unit),
        Size(6 * unit, 6 * unit),
        style = Stroke(unit * 0.22f),
    )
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

private fun DrawScope.drawPanelPattern(
    mode: ClipPanelMode,
    accent: Color,
    phase: Float,
    highlight: Color?,
    background: Color?,
) {
    val w = size.width
    val h = size.height
    val u = size.minDimension / 100f
    if (u <= 0f) return
    val ink = highlight ?: lerp(accent, Color.White, 0.32f)
    val trace = accent.copy(alpha = 0.55f)
    drawRect(background ?: lerp(Color.Black, accent, 0.09f))
    val tau = (2 * Math.PI).toFloat()

    fun point(
        r: Float,
        t: Float,
    ) = center + Offset(kotlin.math.cos(t * tau) * r, kotlin.math.sin(t * tau) * r)
    val diagonal = center.getDistance()

    fun ring(i: Int) {
        val radius = i * 0.12f
        drawOval(
            trace,
            Offset(w * (0.5f - radius), h * (0.5f - radius)),
            Size(w * radius * 2, h * radius * 2),
            style = Stroke(u * 0.65f),
        )
    }

    fun ellipse(
        i: Int,
        t: Float,
    ) = center + Offset(kotlin.math.cos(t * tau) * w * i * 0.12f, kotlin.math.sin(t * tau) * h * i * 0.12f)
    when (mode) {
        ClipPanelMode.PULSE -> for (i in 1..7) {
            val y = h * (i - 0.5f) / 7
            drawLine(trace, Offset(0f, y), Offset(w, y), u * 0.5f)
            drawCircle(ink, 1.6f * u, Offset(w * ((phase + i * 0.27f) % 1f), y))
        }
        ClipPanelMode.ORBIT -> for (i in 1..4) {
            ring(i)
            drawCircle(ink, u * 2, ellipse(i, phase * i + i * 0.23f))
        }
        ClipPanelMode.METER -> for (i in 0..15) {
            val x = (i + 0.5f) * w / 16
            val top = h * (0.4f + 0.37f * kotlin.math.sin(tau * (phase + i * 0.12f)))
            drawLine(if (i % 4 == 0) ink else accent, Offset(x, top), Offset(x, h), w / 24)
        }
        ClipPanelMode.MATRIX -> for (i in 1..13)for (j in 1..7) {
            val active = (i + j + (phase * 7).toInt()) % 7 == 0
            drawCircle(
                if (active) ink else trace,
                if (active) u * 2 else u,
                Offset(w * (i - 0.5f) / 13, h * (j - 0.5f) / 7),
            )
        }
        ClipPanelMode.WAVES -> for (i in 0..2) {
            var previous = Offset.Zero
            for (j in 0..48) {
                val x = j / 48f
                val next =
                    Offset(x * w, h * (0.2f + i * 0.30f + 0.19f * kotlin.math.sin(tau * (x * 2 + phase + i * 0.08f))))
                if (j > 0) drawLine(if (i == 0) ink else trace, previous, next, u)
                previous = next
            }
        }
        ClipPanelMode.RADAR -> {
            for (i in 1..4) ring(i)
            drawLine(ink, center, ellipse(4, phase), u)
            for (i in 1..7)drawCircle(accent, 1.2f * u, ellipse(1 + i % 4, i * 0.38f))
        }
        ClipPanelMode.GRID -> {
            for (i in -6..6)drawLine(trace, Offset(w / 2, 0f), Offset(w * (0.5f + i / 6f), h), u)
            for (i in 0..7) {
                val f = (i + phase) / 8
                val y = h * f * f
                drawLine(if (i % 3 == 0) ink else accent, Offset(0f, y), Offset(w, y), u * 0.6f)
            }
        }
        ClipPanelMode.SPARK -> for (i in 1..48) {
            val r = (i * 0.37f + phase) % 1f
            drawLine(
                if (i % 2 == 0) ink else accent,
                point(r * r * diagonal * 0.91f, i * 0.618f),
                point(r * r * diagonal, i * 0.618f),
                u * (r + 0.3f),
            )
        }
        else -> Unit
    }
}
