package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Renders the approved layers with the original Canvas art available as fallback. */
@Composable
internal fun MiniatureCartAvatar(
    identity: MiniatureCartIdentity,
    description: String,
    modifier: Modifier = Modifier,
) {
    val resources = LocalContext.current.resources
    val layers = remember(identity) { approvedCartLayers(identity) }
    Canvas(modifier.semantics { contentDescription = description }) {
        if (drawApprovedCartArtwork(resources, layers)) return@Canvas
        val unit = minOf(size.width, size.height) / 100f
        val origin = center
        scale(unit, unit, origin) {
            val x = origin.x - 50f
            val y = origin.y - 50f
            val shell = Color(identity.colours.shell)
            val accent = Color(identity.colours.accent)
            val ink = Color(0xFF252138)
            val light = Color(0xFFE7FFE9)
            val background =
                when (identity.background) {
                    CartBackground.MIDNIGHT -> Color(0xFF17131F)
                    CartBackground.AMETHYST -> Color(0xFF392B52)
                    CartBackground.OCEAN -> Color(0xFF23434B)
                    CartBackground.SUNSET -> Color(0xFF493342)
                }

            fun point(
                px: Float,
                py: Float,
            ) = Offset(x + px, y + py)

            drawCircle(
                Brush.radialGradient(
                    listOf(lerp(background, Color.White, 0.15f), background, ink),
                    center = point(44f, 35f),
                    radius = 58f,
                ),
                48f,
                point(50f, 50f),
            )
            drawCircle(accent.copy(alpha = 0.35f), 47f, point(50f, 50f), style = Stroke(1f))
            if (identity.accessory == CartAccessory.CAPE) {
                drawPath(
                    Path().apply {
                        moveTo(x + 28f, y + 38f)
                        lineTo(x + 12f, y + 83f)
                        lineTo(x + 88f, y + 83f)
                        lineTo(x + 72f, y + 38f)
                        close()
                    },
                    Color(0xFF9D526D),
                )
            }
            if (identity.accessory == CartAccessory.EXPLORER_PACK) {
                drawRoundRect(accent, point(13f, 38f), Size(74f, 36f), CornerRadius(9f))
            }
            drawLine(accent, point(25f, 48f), point(14f, 64f), 7f, cap = StrokeCap.Round)
            drawLine(accent, point(75f, 48f), point(86f, 64f), 7f, cap = StrokeCap.Round)
            drawLine(ink, point(36f, 76f), point(36f, 87f), 8f, cap = StrokeCap.Round)
            drawLine(ink, point(64f, 76f), point(64f, 87f), 8f, cap = StrokeCap.Round)
            val body =
                when (identity.body) {
                    CartBody.POCKET -> listOf(26f, 18f, 74f, 18f, 74f, 80f, 26f, 80f)
                    CartBody.ARCADE -> listOf(22f, 20f, 78f, 20f, 84f, 32f, 79f, 81f, 21f, 81f, 16f, 32f)
                    CartBody.SHIELD -> listOf(22f, 20f, 78f, 20f, 85f, 45f, 73f, 77f, 50f, 88f, 27f, 77f, 15f, 45f)
                    CartBody.SPEED -> listOf(30f, 18f, 76f, 18f, 86f, 35f, 71f, 80f, 20f, 80f, 14f, 58f)
                    CartBody.BUDDY -> emptyList()
                }
            val shellFinish =
                Brush.verticalGradient(
                    listOf(lerp(shell, Color.White, 0.20f), shell, accent),
                    startY = y + 17f,
                    endY = y + 102f,
                )
            if (body.isEmpty()) {
                drawRoundRect(shellFinish, point(19f, 17f), Size(62f, 65f), CornerRadius(23f))
            } else {
                drawPath(polygon(body, point(0f, 0f)), shellFinish)
            }
            drawRoundRect(
                ink.copy(alpha = 0.42f),
                point(28f, 28f),
                Size(44f, 33f),
                CornerRadius(10f),
            )
            drawRoundRect(ink, point(30f, 30f), Size(40f, 29f), CornerRadius(8f))
            drawLine(light.copy(alpha = 0.24f), point(37f, 33f), point(63f, 33f), 1.5f, cap = StrokeCap.Round)
            for (eye in listOf(41f, 59f)) {
                when (identity.expression) {
                    CartExpression.CALM -> drawLine(light, point(eye - 4f, 42f), point(eye + 4f, 42f), 2f)
                    CartExpression.SLEEPY ->
                        drawArc(
                            light,
                            0f,
                            180f,
                            false,
                            point(eye - 4f, 40f),
                            Size(8f, 5f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
                        )
                    CartExpression.EXCITED ->
                        drawArc(
                            light,
                            180f,
                            180f,
                            false,
                            point(eye - 4f, 39f),
                            Size(8f, 6f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
                        )
                    CartExpression.CURIOUS -> drawCircle(light, if (eye == 41f) 4f else 2f, point(eye, 42f))
                    CartExpression.CHEEKY -> {
                        if (eye == 41f) {
                            drawLine(light, point(37f, 42f), point(45f, 42f), 2f)
                        } else {
                            drawCircle(light, 3f, point(eye, 42f))
                        }
                    }
                    CartExpression.BRAVE -> {
                        drawCircle(light, 3f, point(eye, 45f))
                        drawLine(light, point(eye - 4f, 37f), point(eye + 4f, 40f), 2f)
                    }
                    CartExpression.HAPPY -> drawCircle(light, 3f, point(eye, 42f))
                }
            }
            when (identity.expression) {
                CartExpression.SLEEPY, CartExpression.CURIOUS -> drawCircle(light, 3f, point(50f, 52f))
                CartExpression.CALM, CartExpression.BRAVE -> drawLine(light, point(46f, 52f), point(54f, 52f), 2f)
                else ->
                    drawArc(
                        light,
                        0f,
                        180f,
                        false,
                        point(45f, 47f),
                        Size(10f, 7f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
                    )
            }
            drawLine(ink, point(32f, 65f), point(42f, 65f), 3f)
            drawLine(ink, point(37f, 60f), point(37f, 70f), 3f)
            drawCircle(light, 2.5f, point(51f, 69f))
            if (identity.decal != CartDecal.NONE) {
                drawCartSymbol(identity.decal.name, point(65f, 69f), 8f, light, ink)
            }
            when (identity.accessory) {
                CartAccessory.NONE, CartAccessory.CAPE, CartAccessory.EXPLORER_PACK -> Unit
                CartAccessory.HEADPHONES -> {
                    drawArc(
                        light,
                        180f,
                        180f,
                        false,
                        point(19f, 8f),
                        Size(62f, 52f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(4f),
                    )
                    drawRoundRect(accent, point(14f, 33f), Size(12f, 20f), CornerRadius(5f))
                    drawRoundRect(accent, point(74f, 33f), Size(12f, 20f), CornerRadius(5f))
                }
                CartAccessory.ANTENNA -> {
                    drawLine(light, point(64f, 20f), point(70f, 8f), 3f)
                    drawCircle(Color(0xFFF4CC78), 4f, point(71f, 7f))
                }
                CartAccessory.RIBBON -> {
                    drawPath(
                        polygon(listOf(0f, 0f, 10f, 5f, 20f, 0f, 20f, 13f, 10f, 8f, 0f, 13f), point(55f, 10f)),
                        Color(0xFFED9AB7),
                    )
                }
                CartAccessory.WHEELS -> {
                    for (wheel in listOf(33f, 67f)) {
                        drawCircle(ink, 9f, point(wheel, 82f))
                        drawCircle(light, 3f, point(wheel, 82f))
                    }
                }
            }
        }
    }
}

private fun polygon(
    vertices: List<Float>,
    origin: Offset,
): Path =
    Path().apply {
        vertices.chunked(2).forEachIndexed { index, pair ->
            if (index == 0) {
                moveTo(origin.x + pair[0], origin.y + pair[1])
            } else {
                lineTo(origin.x + pair[0], origin.y + pair[1])
            }
        }
        close()
    }

/** Shared symbol drawing for decals and standalone icons. */
internal fun DrawScope.drawCartSymbol(
    name: String,
    centre: Offset,
    radius: Float,
    colour: Color,
    ink: Color,
) {
    val r = radius

    fun p(
        x: Float,
        y: Float,
    ) = centre + Offset(x * r, y * r)

    when (name) {
        "STAR" -> {
            val vertices =
                List(20) { i ->
                    val angle = (i / 2) * kotlin.math.PI / 5 - kotlin.math.PI / 2
                    val extent = if ((i / 2) % 2 == 0) r else r * 0.42f
                    if (i % 2 == 0) {
                        extent * kotlin.math.cos(angle).toFloat()
                    } else {
                        extent * kotlin.math.sin(angle).toFloat()
                    }
                }
            drawPath(polygon(vertices, centre), colour)
        }
        "ROCKET" -> {
            drawOval(colour, p(-0.42f, -1f), Size(r * 0.84f, r * 1.5f))
            drawCircle(ink, r * 0.2f, p(0f, -0.25f))
            drawPath(polygon(listOf(-r, r * 0.6f, 0f, -r * 0.1f, r, r * 0.6f), centre), colour)
        }
        "DINO" -> {
            drawOval(colour, p(-0.9f, -0.1f), Size(r * 1.6f, r))
            drawCircle(colour, r * 0.55f, p(0.35f, -0.45f))
            drawCircle(ink, r * 0.12f, p(0.55f, -0.55f))
            drawLine(colour, p(-0.6f, 0.6f), p(-0.6f, 1f), r * 0.2f)
        }
        "WAVE", "WHALE" -> {
            drawOval(colour, p(-0.9f, -0.4f), Size(r * 1.6f, r * 1.25f))
            drawPath(polygon(listOf(0f, 0f, r, -r * 0.65f, r, r * 0.3f), centre), colour)
            drawCircle(ink, r * 0.12f, p(-0.5f, 0f))
        }
        "MOON" -> {
            drawCircle(colour, r, centre)
            drawCircle(ink, r * 0.8f, p(0.48f, -0.35f))
        }
        "HEART" -> {
            drawCircle(colour, r * 0.55f, p(-0.45f, -0.35f))
            drawCircle(colour, r * 0.55f, p(0.45f, -0.35f))
            drawPath(polygon(listOf(-r, 0f, r, 0f, 0f, r), centre), colour)
        }
        "LIGHTNING" ->
            drawPath(
                polygon(listOf(0f, -r, -r, 0f, -r * 0.1f, 0f, -r * 0.3f, r, r, -r * 0.2f, 0f, -r * 0.2f), centre),
                colour,
            )
        "TREASURE" -> {
            drawRoundRect(colour, p(-1f, -0.7f), Size(2f * r, 1.5f * r), CornerRadius(r * 0.2f))
            drawLine(ink, p(-1f, -0.1f), p(1f, -0.1f), r * 0.16f)
            drawRoundRect(ink, p(-0.15f, -0.25f), Size(r * 0.3f, r * 0.4f), CornerRadius(r * 0.08f))
        }
        "PAW" -> {
            drawOval(colour, p(-0.6f, 0f), Size(r * 1.2f, r * 0.85f))
            for (toe in listOf(-0.75f, -0.25f, 0.25f, 0.75f)) {
                drawCircle(colour, r * 0.22f, p(toe, -0.48f))
            }
        }
        "RAINBOW" -> {
            listOf(Color(0xFFED9AB7), Color(0xFFF4CC78), Color(0xFF79D8D2)).forEachIndexed { i, band ->
                val extent = r * (1f - i * 0.24f)
                drawArc(
                    band,
                    180f,
                    180f,
                    false,
                    centre - Offset(extent, extent),
                    Size(2f * extent, 2f * extent),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.22f),
                )
            }
        }
        "TURTLE" -> {
            drawOval(colour, p(-0.9f, -0.65f), Size(r * 1.5f, r * 1.3f))
            drawCircle(colour, r * 0.35f, p(0.75f, -0.1f))
            drawLine(ink, p(-0.5f, -0.45f), p(0.3f, 0.45f), r * 0.1f)
        }
        "CAT" -> {
            drawCircle(colour, r * 0.8f, centre)
            drawPath(polygon(listOf(-r, -r, -r, 0f, 0f, -r * 0.45f), centre), colour)
            drawPath(polygon(listOf(r, -r, r, 0f, 0f, -r * 0.45f), centre), colour)
            drawCircle(ink, r * 0.12f, p(-0.3f, 0f))
            drawCircle(ink, r * 0.12f, p(0.3f, 0f))
        }
        "CLOUD" -> {
            for (cx in listOf(-0.5f, 0f, 0.5f)) {
                drawCircle(colour, r * 0.55f, p(cx, if (cx == 0f) -0.25f else 0.15f))
            }
        }
        "PUZZLE" -> {
            drawRect(colour, p(-0.7f, -0.7f), Size(r * 1.4f, r * 1.4f))
            drawCircle(colour, r * 0.3f, p(0f, -0.8f))
            drawCircle(colour, r * 0.3f, p(0.8f, 0f))
            drawCircle(ink, r * 0.25f, p(-0.7f, 0f))
        }
    }
}

@Composable
internal fun StandaloneCartIcon(
    icon: CartIllustratedIcon,
    modifier: Modifier = Modifier,
    colourway: CartColourway = CartColourway.GILDED,
) {
    val resources = LocalContext.current.resources
    val layers = remember(icon, colourway) { approvedIconLayers(icon, colourway) }
    Canvas(modifier.semantics { contentDescription = icon.name.lowercase() + " illustrated icon" }) {
        if (drawApprovedCartArtwork(resources, layers)) return@Canvas
        val ink = Color(0xFF252138)
        drawCircle(ink, size.minDimension * 0.48f, center)
        drawCartSymbol(icon.name, center, size.minDimension * 0.36f, Color(colourway.shell), ink)
    }
}
