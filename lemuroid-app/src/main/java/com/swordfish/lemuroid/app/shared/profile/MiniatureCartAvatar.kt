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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent
import com.swordfish.lemuroid.app.mobile.feature.shelf.CharacterCues
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.MotionStyle
import com.swordfish.lemuroid.app.mobile.feature.shelf.studioClock
import com.swordfish.lemuroid.app.shared.profile.CartyExpansionVectors.drawPrimitives
import kotlin.math.sin

/**
 * Renders approved Commission 004 layers for purely legacy recipes, and composes
 * mixed legacy + CUSTOM-04B vector planes seamlessly on a shared 100x100 canvas.
 */
@Composable
internal fun MiniatureCartAvatar(
    identity: MiniatureCartIdentity,
    description: String,
    modifier: Modifier = Modifier,
    personal: CartyMotion = CartyMotion(),
) {
    val resources = LocalContext.current.resources
    val legacyLayers = remember(identity) { approvedCartLayers(identity) }
    val appearance = LocalShelfAppearance.current
    val motion = remember(appearance) { MotionStyle(appearance) }
    val character =
        when (personal.personality) {
            -1 -> motion.character
            0 -> motion.collectionCharacter
            else -> personal.personality
        }
    val clock = if (character == 7 || personal.intensity == 0) null else studioClock(appearance)

    val layers =
        remember(identity) {
            val accent = Color(identity.colours.accent)
            listOf(
                approvedBackgroundLayer(identity.background),
                approvedAccessoryLayers(identity.accessory, accent),
                approvedLegacyBodyLayers(identity.body, Color(identity.colours.shell), accent),
                approvedExpressionLayers(identity.expression),
                approvedDecalLayer(identity.decal),
            )
        }
    // The approved legacy stack starts with four shared arm planes, then feet and shell.
    val arms = remember(layers) { layers[2].take(4) }
    val feet = remember(layers) { layers[2].drop(4).take(1) }
    val shellLayers = remember(layers) { layers[2].drop(5) }
    // The expansion masters share paired arm and leg paths behind the shell.
    val body = remember(identity.body) { CartyExpansionVectors.bodies[identity.body.name] }
    val shoulders = remember(body) { body?.take(1) }
    val legs = remember(body) { body?.drop(1)?.take(1) }
    val casing = remember(body) { body?.drop(2) }
    Canvas(modifier.semantics { contentDescription = description }) {
        if (clock == null && legacyLayers.isNotEmpty() &&
            drawApprovedCartArtwork(resources, legacyLayers)
        ) {
            return@Canvas
        }
        val side = minOf(size.width, size.height)
        if (side <= 0f) return@Canvas
        val unit = side / 100f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val shell = Color(identity.colours.shell)
        val accent = Color(identity.colours.accent)
        val ink = Color(0xFF252138)
        val light = Color(0xFFE7FFE9)

        fun inUnitSpace(block: DrawScope.() -> Unit) {
            withTransform({
                translate(left, top)
                scale(unit, unit, Offset.Zero)
            }, block)
        }

        val now = clock?.time?.longValue ?: 0L
        val elapsed = (now - (clock?.cueTime ?: 0L)).coerceAtLeast(0L)
        val cue = clock?.cue ?: CartEvent.HELLO
        val demoPhase = elapsed * personal.speed * .01f / CharacterCues.phrase(character)
        val demo = cue == CartEvent.DEMO && demoPhase < 1f
        val reacting = elapsed < 1600L && personal.permits(cue)
        val weight = if (demo || reacting) 1f else motion.amount
        val strength = if (clock == null) 0f else (weight * personal.intensity * .01f).coerceAtMost(1f)
        val time = now * motion.speed * personal.speed * .01f
        val track =
            when {
                reacting -> CharacterCues.events[cue]
                demo || personal.active(0) -> CharacterCues.personalities[character]
                else -> null
            }
        val phase =
            when {
                reacting -> elapsed / 1600f
                demo -> demoPhase
                else -> CharacterCues.idlePhase(character, time)
            }
        val greeting = if (reacting) sin(phase * 3.14159f) else 0f
        val beat = (if (demo || reacting) phase else time / CharacterCues.phrase(character)) * 6.283185f
        val wave = if (character != 5 && (demo || personal.active(0))) sin(beat) else 0f
        val stance = if (track != null) CharacterCues.posture(character, phase) * strength else 0f
        val accentPhase = if (track == null) 0f else phase
        val look = CharacterCues.accent(character, accentPhase, 3)
        val nod = CharacterCues.accent(character, accentPhase, 2)
        val step = CharacterCues.accent(character, accentPhase, 1) * strength
        val lean = (track?.sample(phase, 0) ?: 0f) + if (reacting) look * .6f else 0f
        val bounce = (track?.sample(phase, 1) ?: 0f) + if (reacting || demo)0f else wave * .6f
        val tilt = ((track?.sample(phase, 2) ?: 0f) + nod * .55f) * strength
        val blink =
            if (!personal.active(
                    1,
                )
            ) {
                0f
            } else {
                (1f - kotlin.math.abs(time % 4910f - 4700f) / 105f).coerceAtLeast(0f) * strength
            }
        val swing =
            if (!personal.active(3)) {
                0f
            } else {
                (sin(beat + 1.2f) + greeting * 2f + bounce * .42f) * strength *
                    when (identity.accessory) {
                        CartAccessory.ANTENNA -> 6f
                        CartAccessory.CAPE -> 4f
                        CartAccessory.WHEELS -> 1f
                        CartAccessory.HEADPHONES -> 1.6f
                        else -> 3f
                    }
            }
        val background = if (personal.active(4)) strength else 0f
        withTransform({
            val zoom = 1f + .025f * background
            scale(zoom, zoom, center)
            translate(sin(beat) * unit * background, 0f)
        }) {
            // 1. Background plane
            val bgBitmap = layers[0]
            if (bgBitmap.isNotEmpty() && drawApprovedCartArtwork(resources, bgBitmap)) {
                // Approved legacy background rendered
            } else {
                inUnitSpace {
                    val vectorBg = CartyExpansionVectors.backgrounds[identity.background.name]
                    if (vectorBg != null) {
                        drawPrimitives(vectorBg, shell, accent, ink, light)
                    } else {
                        drawLegacyCanvasBackground(identity.background, accent, ink)
                    }
                }
            }
        }
        withTransform({
            translate(lean * unit * strength, -bounce * unit * strength)
            rotate(tilt, center)
            scale(
                1f + stance,
                1f - stance * .65f + wave * .017f * strength,
                center,
            )
        }) {
            withTransform({ rotate(swing + if (personal.active(3)) nod * strength else 0f, center) }) {
                // 2. Rear accessory plane
                if (identity.accessory.rearPlane) {
                    val rearBitmap = layers[1]
                    if (rearBitmap.isNotEmpty() && drawApprovedCartArtwork(resources, rearBitmap)) {
                        // Approved legacy rear accessory rendered
                    } else {
                        inUnitSpace {
                            val vectorAcc = CartyExpansionVectors.accessories[identity.accessory.name]
                            if (vectorAcc != null) {
                                drawPrimitives(vectorAcc, shell, accent, ink, light)
                            } else {
                                drawLegacyCanvasRearAccessory(identity.accessory, accent)
                            }
                        }
                    }
                }
            }
            // 3. Body plane
            val bodyBitmap =
                if (identity.body.legacyApproved &&
                    (identity.accessory != CartAccessory.WHEELS || legacyLayers.isNotEmpty())
                ) {
                    layers[2]
                } else {
                    emptyList()
                }
            val armPose = (track?.sample(phase, 3) ?: 0f) * strength
            val leftArm =
                when {
                    reacting && (cue == CartEvent.ACHIEVEMENT || cue == CartEvent.INSTALL) -> armPose
                    else -> CharacterCues.accent(character, accentPhase, 0) * strength
                }
            val usedLegacyBodyBitmap = bodyBitmap.isNotEmpty()
            val articulated = kotlin.math.abs(step) + kotlin.math.abs(leftArm) + kotlin.math.abs(armPose) > .1f

            fun limb(
                sideSign: Int,
                leg: Boolean,
            ) {
                val lift = if (leg) (step * sideSign).coerceAtLeast(0f) else 0f
                val angle =
                    if (leg) {
                        step * 4f
                    } else if (sideSign < 0) {
                        leftArm
                    } else {
                        -armPose
                    }
                val anchor =
                    Offset(
                        center.x + sideSign * (if (leg) 14f else 25f) * unit,
                        top + unit * (if (leg) 78f else 48f),
                    )
                withTransform({
                    translate(0f, -lift * unit)
                    rotate(angle, anchor)
                    if (sideSign < 0) {
                        clipRect(0f, 0f, center.x, size.height)
                    } else {
                        clipRect(center.x, 0f, size.width, size.height)
                    }
                }) {
                    if (usedLegacyBodyBitmap) {
                        drawApprovedCartArtwork(resources, if (leg) feet else arms)
                    } else {
                        val pair = if (leg) legs else shoulders
                        if (pair != null) inUnitSpace { drawPrimitives(pair, shell, accent, ink, light) }
                    }
                }
            }
            when {
                articulated && (usedLegacyBodyBitmap || casing != null) -> {
                    limb(-1, true)
                    limb(1, true)
                    limb(-1, false)
                    limb(1, false)
                    if (usedLegacyBodyBitmap) {
                        drawApprovedCartArtwork(resources, shellLayers)
                    } else if (casing != null) {
                        inUnitSpace { drawPrimitives(casing, shell, accent, ink, light) }
                    }
                }
                usedLegacyBodyBitmap -> drawApprovedCartArtwork(resources, bodyBitmap)
                body != null -> inUnitSpace { drawPrimitives(body, shell, accent, ink, light) }
                else -> inUnitSpace { drawLegacyCanvasBody(identity.body, shell, accent, ink, light) }
            }

            if (personal.active(5) && strength > 0f) {
                drawCircle(
                    light,
                    unit * 2f,
                    Offset(left + unit * (25f + sin(beat) * 4f), top + unit * 26f),
                    strength * (.28f + .2f * sin(beat)),
                )
            }

            fun expression() {
                // 4. Expression plane
                val exprBitmap =
                    if (usedLegacyBodyBitmap && identity.expression.legacyApproved) {
                        layers[3]
                    } else {
                        emptyList()
                    }
                if (exprBitmap.isNotEmpty() && drawApprovedCartArtwork(resources, exprBitmap)) {
                    // Approved legacy expression rendered
                } else {
                    inUnitSpace {
                        val vectorExpr = CartyExpansionVectors.expressions[identity.expression.name]
                        if (vectorExpr != null) {
                            drawPrimitives(vectorExpr, shell, accent, ink, light)
                        } else {
                            drawLegacyCanvasExpression(identity.expression, light)
                        }
                    }
                }
            }
            if (personal.active(1) && strength > 0f && (track != null || blink > 0f)) {
                // Keep the original mouth visible during a blink, including single-path faces.
                val split = top + unit * 49f
                withTransform({
                    rotate(nod * strength, Offset(center.x, top + unit * 43f))
                    translate((look + greeting) * strength * unit, -greeting * strength * unit)
                    scale(1f, 1f - blink * .92f, Offset(center.x, top + unit * 43f))
                    clipRect(0f, 0f, size.width, split)
                }) { expression() }
                withTransform({
                    scale(1f + greeting * strength * .2f + stance, 1f, Offset(center.x, split))
                    clipRect(0f, split, size.width, size.height)
                }) { expression() }
            } else {
                expression()
            }
            // 5. Decal plane (anchor 65, 69)
            if (identity.decal != CartDecal.NONE) {
                val decalBitmap =
                    if (usedLegacyBodyBitmap && identity.decal.legacyApproved) {
                        layers[4]
                    } else {
                        emptyList()
                    }
                if (decalBitmap.isNotEmpty() && drawApprovedCartArtwork(resources, decalBitmap)) {
                    // Approved legacy decal rendered
                } else {
                    inUnitSpace {
                        val vectorDecal = CartyExpansionVectors.decals[identity.decal.name]
                        if (vectorDecal != null) {
                            withTransform({
                                translate(57f, 61f)
                                scale(16f / 24f, 16f / 24f, Offset.Zero)
                            }) {
                                drawPrimitives(vectorDecal, shell, accent, ink, light)
                            }
                        } else {
                            drawCartSymbol(identity.decal.name, Offset(65f, 69f), 8f, light, ink)
                        }
                    }
                }
            }

            withTransform({ rotate(-swing, center) }) {
                // 6. Front accessory plane
                if (!identity.accessory.rearPlane && identity.accessory != CartAccessory.NONE) {
                    val frontBitmap =
                        if (usedLegacyBodyBitmap && identity.accessory.legacyApproved) {
                            layers[1]
                        } else {
                            emptyList()
                        }
                    if (frontBitmap.isNotEmpty() && drawApprovedCartArtwork(resources, frontBitmap)) {
                        // Approved legacy front accessory rendered
                    } else {
                        inUnitSpace {
                            val vectorAcc = CartyExpansionVectors.accessories[identity.accessory.name]
                            if (vectorAcc != null) {
                                drawPrimitives(vectorAcc, shell, accent, ink, light)
                            } else {
                                drawLegacyCanvasFrontAccessory(identity.accessory, accent, ink, light)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawLegacyCanvasBackground(
    background: CartBackground,
    accent: Color,
    ink: Color,
) {
    val bgColor =
        when (background) {
            CartBackground.MIDNIGHT -> Color(0xFF17131F)
            CartBackground.AMETHYST -> Color(0xFF392B52)
            CartBackground.OCEAN -> Color(0xFF23434B)
            CartBackground.SUNSET -> Color(0xFF493342)
            else -> Color(0xFF17131F)
        }
    drawCircle(
        Brush.radialGradient(
            listOf(lerp(bgColor, Color.White, 0.15f), bgColor, ink),
            center = Offset(44f, 35f),
            radius = 58f,
        ),
        48f,
        Offset(50f, 50f),
    )
    drawCircle(accent.copy(alpha = 0.35f), 47f, Offset(50f, 50f), style = Stroke(1f))
}

private fun DrawScope.drawLegacyCanvasRearAccessory(
    accessory: CartAccessory,
    accent: Color,
) {
    if (accessory == CartAccessory.CAPE) {
        drawPath(
            Path().apply {
                moveTo(28f, 38f)
                lineTo(12f, 83f)
                lineTo(88f, 83f)
                lineTo(72f, 38f)
                close()
            },
            Color(0xFF9D526D),
        )
    }
    if (accessory == CartAccessory.EXPLORER_PACK) {
        drawRoundRect(accent, Offset(13f, 38f), Size(74f, 36f), CornerRadius(9f))
    }
}

private fun DrawScope.drawLegacyCanvasBody(
    bodyKind: CartBody,
    shell: Color,
    accent: Color,
    ink: Color,
    light: Color,
) {
    drawLine(accent, Offset(25f, 48f), Offset(14f, 64f), 7f, cap = StrokeCap.Round)
    drawLine(accent, Offset(75f, 48f), Offset(86f, 64f), 7f, cap = StrokeCap.Round)
    drawLine(ink, Offset(36f, 76f), Offset(36f, 87f), 8f, cap = StrokeCap.Round)
    drawLine(ink, Offset(64f, 76f), Offset(64f, 87f), 8f, cap = StrokeCap.Round)
    val vertices =
        when (bodyKind) {
            CartBody.POCKET -> listOf(26f, 18f, 74f, 18f, 74f, 80f, 26f, 80f)
            CartBody.ARCADE -> listOf(22f, 20f, 78f, 20f, 84f, 32f, 79f, 81f, 21f, 81f, 16f, 32f)
            CartBody.SHIELD -> listOf(22f, 20f, 78f, 20f, 85f, 45f, 73f, 77f, 50f, 88f, 27f, 77f, 15f, 45f)
            CartBody.SPEED -> listOf(30f, 18f, 76f, 18f, 86f, 35f, 71f, 80f, 20f, 80f, 14f, 58f)
            else -> emptyList()
        }
    val shellFinish =
        Brush.verticalGradient(
            listOf(lerp(shell, Color.White, 0.20f), shell, accent),
            startY = 17f,
            endY = 102f,
        )
    if (vertices.isEmpty()) {
        drawRoundRect(shellFinish, Offset(19f, 17f), Size(62f, 65f), CornerRadius(23f))
    } else {
        drawPath(polygon(vertices, Offset.Zero), shellFinish)
    }
    drawRoundRect(ink.copy(alpha = 0.42f), Offset(28f, 28f), Size(44f, 33f), CornerRadius(10f))
    drawRoundRect(ink, Offset(30f, 30f), Size(40f, 29f), CornerRadius(8f))
    drawLine(light.copy(alpha = 0.24f), Offset(37f, 33f), Offset(63f, 33f), 1.5f, cap = StrokeCap.Round)
    drawLine(ink, Offset(32f, 65f), Offset(42f, 65f), 3f)
    drawLine(ink, Offset(37f, 60f), Offset(37f, 70f), 3f)
    drawCircle(light, 2.5f, Offset(51f, 69f))
}

private fun DrawScope.drawLegacyCanvasExpression(
    expression: CartExpression,
    light: Color,
) {
    for (eye in listOf(41f, 59f)) {
        when (expression) {
            CartExpression.CALM -> drawLine(light, Offset(eye - 4f, 42f), Offset(eye + 4f, 42f), 2f)
            CartExpression.SLEEPY ->
                drawArc(
                    light,
                    0f,
                    180f,
                    false,
                    Offset(eye - 4f, 40f),
                    Size(8f, 5f),
                    style = Stroke(2f),
                )
            CartExpression.EXCITED ->
                drawArc(
                    light,
                    180f,
                    180f,
                    false,
                    Offset(eye - 4f, 39f),
                    Size(8f, 6f),
                    style = Stroke(2f),
                )
            CartExpression.CURIOUS -> drawCircle(light, if (eye == 41f) 4f else 2f, Offset(eye, 42f))
            CartExpression.CHEEKY -> {
                if (eye == 41f) {
                    drawLine(light, Offset(37f, 42f), Offset(45f, 42f), 2f)
                } else {
                    drawCircle(light, 3f, Offset(eye, 42f))
                }
            }
            CartExpression.BRAVE -> {
                drawCircle(light, 3f, Offset(eye, 45f))
                drawLine(light, Offset(eye - 4f, 37f), Offset(eye + 4f, 40f), 2f)
            }
            else -> drawCircle(light, 3f, Offset(eye, 42f))
        }
    }
    when (expression) {
        CartExpression.SLEEPY, CartExpression.CURIOUS -> drawCircle(light, 3f, Offset(50f, 52f))
        CartExpression.CALM, CartExpression.BRAVE -> drawLine(light, Offset(46f, 52f), Offset(54f, 52f), 2f)
        else ->
            drawArc(
                light,
                0f,
                180f,
                false,
                Offset(45f, 47f),
                Size(10f, 7f),
                style = Stroke(2f),
            )
    }
}

private fun DrawScope.drawLegacyCanvasFrontAccessory(
    accessory: CartAccessory,
    accent: Color,
    ink: Color,
    light: Color,
) {
    when (accessory) {
        CartAccessory.HEADPHONES -> {
            drawArc(
                light,
                180f,
                180f,
                false,
                Offset(19f, 8f),
                Size(62f, 52f),
                style = Stroke(4f),
            )
            drawRoundRect(accent, Offset(14f, 33f), Size(12f, 20f), CornerRadius(5f))
            drawRoundRect(accent, Offset(74f, 33f), Size(12f, 20f), CornerRadius(5f))
        }
        CartAccessory.ANTENNA -> {
            drawLine(light, Offset(64f, 20f), Offset(70f, 8f), 3f)
            drawCircle(Color(0xFFF4CC78), 4f, Offset(71f, 7f))
        }
        CartAccessory.RIBBON -> {
            drawPath(
                polygon(listOf(0f, 0f, 10f, 5f, 20f, 0f, 20f, 13f, 10f, 8f, 0f, 13f), Offset(55f, 10f)),
                Color(0xFFED9AB7),
            )
        }
        CartAccessory.WHEELS -> {
            for (wheel in listOf(33f, 67f)) {
                drawCircle(ink, 9f, Offset(wheel, 82f))
                drawCircle(light, 3f, Offset(wheel, 82f))
            }
        }
        else -> Unit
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
    val vector = CartyExpansionVectors.decals[name] ?: CartyExpansionVectors.icons[name]
    if (vector != null) {
        val side = radius * 2f
        withTransform({
            translate(centre.x - radius, centre.y - radius)
            scale(side / 24f, side / 24f, Offset.Zero)
        }) {
            drawPrimitives(vector, colour, colour, ink, colour)
        }
        return
    }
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
                    style = Stroke(r * 0.22f),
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
    Canvas(modifier.semantics { contentDescription = icon.label + " illustrated icon" }) {
        if (layers.isNotEmpty() && drawApprovedCartArtwork(resources, layers)) return@Canvas
        val ink = Color(0xFF252138)
        val shell = Color(colourway.shell)
        val accent = Color(colourway.accent)
        if (!drawApprovedCartArtwork(resources, listOf(CartArtLayer(R.drawable.cart_icon_badge_shared)))) {
            drawCircle(ink, size.minDimension * 0.48f, center)
            drawCircle(accent.copy(alpha = 0.45f), size.minDimension * 0.47f, center, style = Stroke(2f))
        }
        val vector = CartyExpansionVectors.icons[icon.name]
        if (vector != null) {
            val side = size.minDimension * 0.58f
            withTransform({
                translate(center.x - side / 2f, center.y - side / 2f)
                scale(side / 24f, side / 24f, Offset.Zero)
            }) {
                drawPrimitives(vector, shell, accent, ink, shell)
            }
        } else {
            drawCartSymbol(icon.name, center, size.minDimension * 0.36f, shell, ink)
        }
    }
}
