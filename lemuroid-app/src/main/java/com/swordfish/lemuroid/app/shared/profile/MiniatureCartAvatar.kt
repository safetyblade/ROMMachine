package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Product Lab vector placeholder. All layers share a 100 x 100 coordinate space. */
@Composable
internal fun MiniatureCartAvatar(
    identity: MiniatureCartIdentity,
    description: String,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val unit = minOf(size.width, size.height) / 100f
        val origin = center
        scale(unit, unit, origin) {
            val x = origin.x - 50f
            val y = origin.y - 50f
            val shell = Color(identity.colours.shell)
            val accent = Color(identity.colours.accent)
            val ink = Color(0xFF211C35)

            fun point(
                px: Float,
                py: Float,
            ) = Offset(x + px, y + py)

            val background =
                when (identity.background) {
                    CartBackground.NONE -> Color.Transparent
                    CartBackground.SPACE -> Color(0xFF35305E)
                    CartBackground.GARDEN -> Color(0xFF28594B)
                    CartBackground.SEA -> Color(0xFF245D83)
                    CartBackground.SUNRISE -> Color(0xFF80536F)
                }
            drawCircle(background, 47f, point(50f, 50f))
            val bodyWidth =
                when (identity.body) {
                    CartBody.CLASSIC -> 66f
                    CartBody.POCKET -> 49f
                    CartBody.ARCADE -> 72f
                    CartBody.ORBIT -> 62f
                }
            val rounding = if (identity.body == CartBody.ORBIT) 28f else 12f
            drawRoundRect(ink, point(25f, 74f), Size(18f, 13f), CornerRadius(6f))
            drawRoundRect(ink, point(57f, 74f), Size(18f, 13f), CornerRadius(6f))
            drawRoundRect(shell, point(50f - bodyWidth / 2f, 24f), Size(bodyWidth, 57f), CornerRadius(rounding))
            drawRoundRect(ink, point(31f, 34f), Size(38f, 25f), CornerRadius(7f))
            for (eye in listOf(41f, 59f)) {
                when (identity.expression) {
                    CartExpression.SLEEPY -> drawLine(accent, point(eye - 4f, 46f), point(eye + 4f, 46f), 2f)
                    CartExpression.COOL -> drawRoundRect(accent, point(eye - 5f, 42f), Size(10f, 6f), CornerRadius(2f))
                    CartExpression.CURIOUS -> drawCircle(accent, if (eye == 41f) 4f else 2f, point(eye, 45f))
                    CartExpression.HAPPY -> drawCircle(accent, 3f, point(eye, 45f))
                }
            }
            drawArc(accent, 0f, 180f, false, point(46f, 47f), Size(8f, 7f), style = Stroke(1.5f))
            drawLine(ink, point(28f, 69f), point(38f, 69f), 3f)
            drawLine(ink, point(33f, 64f), point(33f, 74f), 3f)
            drawCircle(accent, 3f, point(67f, 69f))
            when (identity.decal) {
                CartDecal.NONE -> Unit
                CartDecal.STAR -> {
                    val star = Path()
                    repeat(10) { i ->
                        val angle = i * kotlin.math.PI / 5 - kotlin.math.PI / 2
                        val radius = if (i % 2 == 0) 6f else 2.5f
                        val p =
                            point(
                                50f + radius * kotlin.math.cos(angle).toFloat(),
                                69f + radius * kotlin.math.sin(angle).toFloat(),
                            )
                        if (i == 0) star.moveTo(p.x, p.y) else star.lineTo(p.x, p.y)
                    }
                    star.close()
                    drawPath(star, accent)
                }
                CartDecal.WAVE -> drawArc(
                    accent,
                    180f,
                    180f,
                    false,
                    point(43f, 66f),
                    Size(14f, 7f),
                    style = Stroke(2f),
                )
                CartDecal.TREASURE -> drawRoundRect(accent, point(44f, 65f), Size(12f, 8f), CornerRadius(2f))
                CartDecal.RAINBOW -> {
                    listOf(Color(0xFFFF927A), accent, Color(0xFF75DEC4)).forEachIndexed { index, colour ->
                        val inset = index * 2f
                        drawArc(
                            colour,
                            180f,
                            180f,
                            false,
                            point(42f + inset, 65f + inset),
                            Size(16f - inset * 2f, 13f - inset * 2f),
                            style = Stroke(2f),
                        )
                    }
                }
            }
            when (identity.accessory) {
                CartAccessory.NONE -> Unit
                CartAccessory.DINO -> {
                    for (i in 0..3) {
                        val px = 28f + i * 11f
                        val spike =
                            Path().apply {
                                moveTo(x + px, y + 25f)
                                lineTo(x + px + 4f, y + 12f + i * 2f)
                                lineTo(x + px + 12f, y + 25f)
                                close()
                            }
                        drawPath(spike, accent)
                    }
                }
                CartAccessory.CROWN -> {
                    val spikes =
                        Path().apply {
                            moveTo(x + 32f, y + 25f)
                            lineTo(x + 35f, y + 10f)
                            lineTo(x + 44f, y + 18f)
                            lineTo(x + 50f, y + 7f)
                            lineTo(x + 57f, y + 18f)
                            lineTo(x + 66f, y + 10f)
                            lineTo(x + 69f, y + 25f)
                            close()
                        }
                    drawPath(spikes, accent)
                }
                CartAccessory.ROCKET -> {
                    drawOval(accent, point(74f, 16f), Size(13f, 29f))
                    drawCircle(ink, 3f, point(80.5f, 26f))
                    drawLine(shell, point(80.5f, 43f), point(80.5f, 51f), 4f)
                }
                CartAccessory.LEAF -> {
                    drawOval(accent, point(42f, 8f), Size(20f, 13f))
                    drawLine(ink, point(43f, 22f), point(56f, 12f), 1.5f)
                }
                CartAccessory.MOON -> {
                    drawCircle(accent, 9f, point(50f, 16f))
                    drawCircle(ink, 7f, point(54f, 13f))
                }
            }
        }
    }
}
