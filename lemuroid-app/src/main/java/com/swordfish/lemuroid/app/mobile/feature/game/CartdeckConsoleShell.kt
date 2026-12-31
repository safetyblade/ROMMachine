package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckDecalLayer
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckLighting
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckPersonalDecal
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.ClipPanelMode
import com.swordfish.lemuroid.app.mobile.feature.shelf.clipPhase
import com.swordfish.lemuroid.app.mobile.feature.shelf.colorContrast
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckLighting
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckMaterialFinish
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawClipPanel
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionTokens
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ResolvedCartdeckAppearance

/**
 * The only image aperture is measured from the existing LibretroDroid renderer.
 * This purely visual layer does not own touch gestures or game render lifecycle.
 */
@Composable
internal fun CartdeckConsoleShell(
    tokens: CartdeckEditionTokens,
    videoBounds: Rect?,
    rootBounds: Rect?,
    isLandscape: Boolean,
    controlBounds: List<Rect> = emptyList(),
    patternId: String = CartdeckSurfaceDesign.PATTERN_NONE,
    stampId: String = CartdeckSurfaceDesign.STAMP_NONE,
    decal: CartdeckPersonalDecal? = null,
    lighting: CartdeckLighting = CartdeckLighting(),
    highContrast: Boolean = false,
    feedbackStrength: Float = 0f,
    isDualScreen: Boolean = false,
    minimal: Boolean = false,
    mountedPivotDeck: Boolean = false,
    finishId: String = CartdeckSurfaceDesign.FINISH_NONE,
) {
    val hole = CartdeckHardwareGeometry.inRoot(videoBounds, rootBounds)
    val controls = controlBounds.mapNotNull { CartdeckHardwareGeometry.inRoot(it, rootBounds) }

    // The wide portrait opening can cross the chassis chamfers. Even-odd fill alone
    // paints the parts of the opening outside the chassis back in. Protect the whole
    // video rectangle from the shell, including its separate badges and finish layers.
    val surround =
        if (isLandscape || hole == null || minimal) {
            Modifier
        } else {
            Modifier.drawWithContent {
                clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) {
                    this@drawWithContent.drawContent()
                }
            }
        }
    BoxWithConstraints(Modifier.fillMaxSize().then(surround)) {
        val density = LocalDensity.current
        if (minimal) {
            Canvas(Modifier.fillMaxSize()) {
                if (hole != null) {
                    // Only draw complete trim outside the video, never an isolated rail.
                    val trim = exteriorTrim(hole, size.width, size.height, 3.dp.toPx())
                    if (trim <= 0f) return@Canvas
                    val outer =
                        Rect(
                            (hole.left - trim).coerceAtLeast(0f),
                            (hole.top - trim).coerceAtLeast(0f),
                            (hole.right + trim).coerceAtMost(size.width),
                            (hole.bottom + trim).coerceAtMost(size.height),
                        )
                    val frame =
                        Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(outer)
                            addRect(hole)
                        }
                    drawPath(frame, manufacturedFrameAccent(tokens, lighting, highContrast))
                }
            }
            return@BoxWithConstraints
        }
        val badgeTop = 25.dp
        val badgeHeight = 39.dp
        val badgeClearance = 9.dp
        val availableAboveVideo = hole?.top ?: 0f
        val seatFits =
            availableAboveVideo >= with(density) { (badgeTop + badgeHeight + badgeClearance).toPx() }
        val compactSeat = !isLandscape && !seatFits
        val landscapeSeat =
            isLandscape && hole != null && controls.isNotEmpty() &&
                CartdeckManufacturedGeometry.footerFits(
                    with(density) { maxWidth.toPx() },
                    with(density) { maxHeight.toPx() },
                    hole,
                    controls,
                    density.density,
                )
        val footerSeat = compactSeat || landscapeSeat
        Canvas(Modifier.fillMaxSize()) {
            val edge = 8.dp.toPx()
            val chamfer = 30.dp.toPx()
            val shellPath =
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    moveTo(edge + chamfer, edge)
                    lineTo(size.width - edge - chamfer, edge)
                    lineTo(size.width - edge, edge + chamfer)
                    lineTo(size.width - edge, size.height - edge - chamfer)
                    lineTo(size.width - edge - chamfer, size.height - edge)
                    lineTo(edge + chamfer, size.height - edge)
                    lineTo(edge, size.height - edge - chamfer)
                    lineTo(edge, edge + chamfer)
                    close()
                    hole?.let { addRoundRect(RoundRect(it, CornerRadius(2.dp.toPx()))) }
                }
            drawPath(shellPath, tokens.chassis)
            if (finishId != CartdeckSurfaceDesign.FINISH_NONE && !highContrast) {
                clipPath(shellPath) {
                    drawCartdeckMaterialFinish(
                        finishId = finishId,
                        frame = Rect(edge, edge, size.width - edge, size.height - edge),
                        exclusions = listOfNotNull(hole) + controls,
                        textureTint = tokens.accent,
                    )
                }
            }

            // Responsive, noninteractive decoration; a valid measured aperture
            // is required before painting. Never paint into video, PadKit
            // bounds, or the protected CARTDECK brand seat.
            if (hole != null && !isLandscape) {
                val reservedBrand =
                    when {
                        !isLandscape && seatFits ->
                            Rect(
                                size.width / 2f - 120.dp.toPx(),
                                8.dp.toPx(),
                                size.width / 2f + 120.dp.toPx(),
                                80.dp.toPx(),
                            )
                        footerSeat ->
                            Rect(
                                size.width / 2f - 50.dp.toPx(),
                                size.height - 63.dp.toPx(),
                                size.width / 2f + 50.dp.toPx(),
                                size.height,
                            )
                        else -> null
                    }
                val exclusions = listOf(hole) + controls + listOfNotNull(reservedBrand)
                drawCartdeckSurfaceDesign(
                    patternTint = tokens.details["patternInk"], sealTint = tokens.details["engravingInk"],
                    patternId = patternId,
                    stampId = stampId,
                    frame =
                        Rect(
                            edge + 7.dp.toPx(),
                            edge + 7.dp.toPx(),
                            size.width - edge - 7.dp.toPx(),
                            size.height - edge - 7.dp.toPx(),
                        ),
                    exclusions = exclusions,
                    lineColour = tokens.accent,
                    stampColour = tokens.onChassis,
                    cellSize = maxOf(23.dp.toPx(), minOf(size.width, size.height) / 14f),
                    clearance = 7.dp.toPx(),
                )
            }
            // Draw the P1-C2A solid control-deck.svg geometry directly on
            // the noninteractive shell. That places decorative hardware seats
            // ABOVE the manufactured deck but BELOW the functional PadKit.
            if (!isLandscape && controls.isNotEmpty()) {
                val earliestControl = controls.minOf { it.top }
                val rimBottom = (hole?.bottom ?: 0f) + 12.dp.toPx()
                val deckTop = maxOf(rimBottom, earliestControl - 23.dp.toPx())
                val deckBottom = size.height - 5.dp.toPx()
                val inset = 9.dp.toPx()
                if (deckBottom - deckTop > 25.dp.toPx()) {
                    val cut = minOf(21.dp.toPx(), (deckBottom - deckTop) * 0.12f)
                    val panel =
                        Path().apply {
                            moveTo(inset + cut, deckTop)
                            lineTo(size.width - inset - cut, deckTop)
                            lineTo(size.width - inset, deckTop + cut)
                            lineTo(size.width - inset, deckBottom - cut)
                            lineTo(size.width - inset - cut, deckBottom)
                            lineTo(inset + cut, deckBottom)
                            lineTo(inset, deckBottom - cut)
                            lineTo(inset, deckTop + cut)
                            close()
                        }
                    // The module has its own face and bezel. These planes belong to the chassis beneath it.
                    if (mountedPivotDeck && deckBottom - deckTop >= 44.dp.toPx()) {
                        val frame = Rect(inset, deckTop, size.width - inset, deckBottom)
                        val bevel = 9.dp.toPx()
                        val insetFace = frame.deflate(bevel)
                        val face = chamferedIsland(insetFace, cut - bevel / 2f)
                        clipPath(panel) {
                            drawPath(
                                panel,
                                Brush.verticalGradient(
                                    listOf(
                                        lerp(tokens.secondary, tokens.onChassis, 0.19f),
                                        tokens.secondary,
                                        lerp(tokens.secondary, tokens.bezel, 0.30f),
                                    ),
                                    startY = deckTop,
                                    endY = deckBottom,
                                ),
                            )
                            drawPath(
                                face,
                                Brush.verticalGradient(
                                    listOf(
                                        lerp(tokens.secondary, tokens.chassis, 0.14f),
                                        tokens.secondary,
                                        lerp(tokens.secondary, tokens.bezel, 0.18f),
                                    ),
                                    startY = insetFace.top,
                                    endY = insetFace.bottom,
                                ),
                            )
                            drawPath(face, tokens.onChassis.copy(alpha = 0.16f), style = Stroke(1.dp.toPx()))
                        }
                    } else {
                        drawPath(panel, tokens.secondary)
                    }
                    drawPath(
                        panel,
                        tokens.bezel,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }
            if (isLandscape && hole != null && controls.isNotEmpty()) {
                val frame = Rect(0f, 0f, size.width, size.height)
                CartdeckManufacturedGeometry.sideHousings(frame, hole, controls, this.density).forEach { panel ->
                    drawRoundRect(
                        color = tokens.secondary,
                        topLeft = panel.topLeft,
                        size = panel.size,
                        cornerRadius = CornerRadius(12.dp.toPx()),
                    )
                    drawRoundRect(
                        color = tokens.bezel,
                        topLeft = panel.topLeft,
                        size = panel.size,
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(2.dp.toPx()),
                    )
                    drawRoundRect(
                        color = tokens.details["screenTrim"] ?: hardwareInlay(tokens),
                        topLeft = Offset(panel.left + 2.dp.toPx(), panel.top + 2.dp.toPx()),
                        size =
                            androidx.compose.ui.geometry.Size(
                                panel.width - 4.dp.toPx(),
                                panel.height - 4.dp.toPx(),
                            ),
                        cornerRadius = CornerRadius(10.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                }
            }
            // A landscape appearance is composed in intentional paired engraving bands,
            // not scattered across leftover pixels or the clean controller surfaces.
            if (isLandscape && hole != null) {
                val decoration =
                    CartdeckManufacturedGeometry.landscapeDecoration(
                        Rect(0f, 0f, size.width, size.height),
                        hole,
                        controls,
                        this.density,
                        decal?.anchor,
                        if (footerSeat) {
                            listOf(
                                Rect(
                                    size.width / 2f - 54.dp.toPx(),
                                    size.height - 66.dp.toPx(),
                                    size.width / 2f + 54.dp.toPx(),
                                    size.height,
                                ),
                            )
                        } else {
                            emptyList()
                        },
                    )
                clipPath(shellPath) {
                    decoration.bands.forEach { band ->
                        drawCartdeckSurfaceDesign(
                            patternTint = tokens.details["patternInk"], sealTint = tokens.details["engravingInk"],
                            patternId = patternId,
                            stampId = CartdeckSurfaceDesign.STAMP_NONE,
                            frame = band,
                            exclusions = emptyList(),
                            lineColour = tokens.accent,
                            stampColour = tokens.onChassis,
                            cellSize = 16.dp.toPx(),
                            clearance = 0f,
                        )
                    }
                    decoration.stampSeat?.let { seat ->
                        drawCartdeckSurfaceDesign(
                            patternTint = tokens.details["patternInk"], sealTint = tokens.details["engravingInk"],
                            patternId = CartdeckSurfaceDesign.PATTERN_NONE,
                            stampId = stampId,
                            frame = seat,
                            exclusions = emptyList(),
                            lineColour = tokens.accent,
                            stampColour = tokens.onChassis,
                            cellSize = 16.dp.toPx(),
                            clearance = 0f,
                            stampSeatOverride = seat,
                        )
                    }
                }
            }
            hole?.let { display ->
                val dsPortrait = isDualScreen && !isLandscape
                val requested = if (dsPortrait) 3.dp.toPx() else 7.dp.toPx()
                val border = exteriorTrim(display, size.width, size.height, requested)
                if (border < requested) return@let
                val rim =
                    Rect(
                        display.left - border,
                        display.top - border,
                        display.right + border,
                        display.bottom + border,
                    )
                val bezel =
                    Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRoundRect(RoundRect(rim, CornerRadius(10.dp.toPx())))
                        addRoundRect(RoundRect(display, CornerRadius(2.dp.toPx())))
                    }
                drawPath(bezel, tokens.bezel)
                // A black-glass lip outside (not on top of) actual video pixels.
                val glassLip =
                    Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRoundRect(
                            RoundRect(
                                Rect(
                                    display.left - 2.dp.toPx(),
                                    display.top - 2.dp.toPx(),
                                    display.right + 2.dp.toPx(),
                                    display.bottom + 2.dp.toPx(),
                                ),
                                CornerRadius(3.dp.toPx()),
                            ),
                        )
                        addRoundRect(RoundRect(display, CornerRadius(2.dp.toPx())))
                    }
                drawPath(glassLip, tokens.glass)
                drawRoundRect(
                    color = hardwareInlay(tokens).copy(alpha = if (dsPortrait) 0.55f else 0.9f),
                    topLeft = rim.topLeft,
                    size = rim.size,
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            val left = 25.dp.toPx()
            if (hole != null) {
                val frame = Rect(0f, 0f, size.width, size.height)
                val brand =
                    if (footerSeat) {
                        listOf(
                            Rect(
                                size.width / 2f - 54.dp.toPx(),
                                size.height - 66.dp.toPx(),
                                size.width / 2f + 54.dp.toPx(),
                                size.height,
                            ),
                        )
                    } else {
                        emptyList()
                    }
                drawManufacturedChannels(
                    channels =
                        CartdeckManufacturedGeometry.channels(
                            frame,
                            hole,
                            controls + brand,
                            this.density,
                            isDualScreen && !isLandscape,
                            includeCrown = !minimal,
                        ),
                    tokens = tokens,
                    lighting = lighting,
                    highContrast = highContrast,
                    feedbackStrength = feedbackStrength,
                )
            }

            // Decorative lower seam uses live PadKit group bounds and the
            // protected compact badge. Neither Start nor Select is repositioned.
            val deckLineY = size.height - 30.dp.toPx()
            val compactBadge =
                if (footerSeat) {
                    listOf(
                        Rect(
                            size.width / 2f - 40.dp.toPx(),
                            size.height - 52.dp.toPx(),
                            size.width / 2f + 40.dp.toPx(),
                            size.height - 5.dp.toPx(),
                        ),
                    )
                } else {
                    emptyList()
                }
            // Landscape engraving bands already supply the bottom inlay.
            // Do not double-paint the old horizontal deck seam across their edges.
            if (!minimal && !isLandscape) {
                CartdeckHardwareGeometry.seamSegments(
                    left = left,
                    right = size.width - left,
                    y = deckLineY,
                    exclusions = controls + compactBadge + listOfNotNull(hole),
                    clearance = 4.dp.toPx(),
                ).forEach { (start, finish) ->
                    drawLine(
                        color = tokens.secondary,
                        start = Offset(start, deckLineY),
                        end = Offset(finish, deckLineY),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }

        if (lighting.mode != CartdeckLighting.MODE_OFF && hole != null) {
            Canvas(Modifier.fillMaxSize()) {
                val brandSeat =
                    when {
                        !isLandscape && seatFits ->
                            Rect(
                                size.width / 2f - 120.dp.toPx(),
                                0f,
                                size.width / 2f + 120.dp.toPx(),
                                84.dp.toPx(),
                            )
                        footerSeat ->
                            Rect(
                                size.width / 2f - 54.dp.toPx(),
                                size.height - 66.dp.toPx(),
                                size.width / 2f + 54.dp.toPx(),
                                size.height,
                            )
                        else -> null
                    }
                drawCartdeckLighting(
                    lighting = lighting.copy(zones = lighting.zones.intersect(setOf(CartdeckLighting.CONTROL_WELLS))),
                    accent = tokens.accent,
                    video = hole,
                    controls = controls,
                    brand = listOfNotNull(brandSeat),
                    highContrast = highContrast,
                    thickness = 2.5.dp.toPx(),
                    clearance = 8.dp.toPx(),
                    feedbackStrength = feedbackStrength,
                )
            }
        }

        if (decal != null && hole != null && !minimal) {
            val w = with(density) { maxWidth.toPx() }
            val h = with(density) { maxHeight.toPx() }
            val protectedBrand =
                if (!isLandscape && seatFits) {
                    val half = with(density) { 120.dp.toPx() }
                    val bottom = with(density) { 84.dp.toPx() }
                    Rect(w / 2f - half, 0f, w / 2f + half, bottom)
                } else if (footerSeat) {
                    val half = with(density) { 54.dp.toPx() }
                    val top = h - with(density) { 66.dp.toPx() }
                    Rect(w / 2f - half, top, w / 2f + half, h)
                } else {
                    null
                }
            val dedicatedSeat =
                if (isLandscape) {
                    CartdeckManufacturedGeometry.landscapeDecoration(
                        Rect(0f, 0f, w, h),
                        hole,
                        controls,
                        density.density,
                        decal.anchor,
                        listOfNotNull(protectedBrand),
                    ).decalSeat
                } else {
                    null
                }
            if (!isLandscape || dedicatedSeat != null) {
                CartdeckDecalLayer(
                    decal = decal,
                    exclusions = listOf(hole) + controls + listOfNotNull(protectedBrand),
                    dedicatedSeat = dedicatedSeat,
                )
            }
        }

        // Full brand returns above the standard manufactured screen; the
        // expanded DS layout keeps the full height and uses a footer C-slot.
        if (!isLandscape && seatFits) {
            val fullWordmarkFits = maxWidth >= 360.dp
            val inks = listOf(tokens.onChassis, tokens.onButton, Color.White, Color.Black)
            val brandInk =
                tokens.details["brandLettering"]?.takeIf { colorContrast(it, tokens.secondary) >= 4.5f }
                    ?: inks.maxBy { colorContrast(it, tokens.secondary) }
            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = badgeTop)
                        .background(tokens.secondary, RoundedCornerShape(10.dp))
                        .then(
                            tokens.details["brandSurround"]?.let {
                                Modifier.border(1.dp, it, RoundedCornerShape(10.dp))
                            } ?: Modifier,
                        )
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.cartdeck_original_cslot_master),
                    contentDescription = "CARTDECK",
                    tint = brandInk,
                    modifier = Modifier.size(25.dp),
                )
                if (fullWordmarkFits) {
                    Icon(
                        painter = painterResource(R.drawable.cartdeck_wordmark_native),
                        contentDescription = null,
                        tint = brandInk,
                        modifier = Modifier.width(155.dp).height(25.dp),
                    )
                }
            }
        }
        if (footerSeat) {
            val inks = listOf(tokens.onChassis, tokens.onButton, Color.White, Color.Black)
            val brandInk =
                tokens.details["brandLettering"]?.takeIf { colorContrast(it, tokens.secondary) >= 4.5f }
                    ?: inks.maxBy { colorContrast(it, tokens.secondary) }
            Row(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 17.dp)
                        .background(tokens.secondary, RoundedCornerShape(7.dp))
                        .then(
                            tokens.details["brandSurround"]?.let {
                                Modifier.border(1.dp, it, RoundedCornerShape(7.dp))
                            } ?: Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.cartdeck_original_cslot_master),
                    contentDescription = "CARTDECK",
                    tint = brandInk,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

internal fun exteriorTrim(
    video: Rect,
    width: Float,
    height: Float,
    requested: Float,
): Float =
    minOf(requested, video.left, video.top, width - video.right, height - video.bottom)
        .takeIf { it >= 1f } ?: 0f

// Draw only into the excluded part of the window. No extra game surface or input target.
@Composable
internal fun GripFinish(
    resolved: ResolvedCartdeckAppearance,
    nativeShell: Boolean,
) {
    val panel = resolved.source.clipPanel
    if (panel.mode == ClipPanelMode.NATIVE && !nativeShell) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val animate = panel.mode == ClipPanelMode.DYNAMIC && !resolved.source.reducedMotion && !resolved.source.highContrast
    val content = LocalView.current.rootView.findViewById<android.view.View>(android.R.id.content) ?: return
    val density = LocalDensity.current
    DisposableEffect(content, density, resolved, lifecycle) {
        val scope = CanvasDrawScope()
        val decoration =
            object : android.graphics.drawable.Drawable() {
                override fun setAlpha(alpha: Int) = Unit

                override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit

                override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT

                override fun draw(canvas: android.graphics.Canvas) {
                    val h = content.paddingBottom
                    val w = content.width
                    if (h < content.height / 10 || h <= 0 || w <= 0 || content.height <= w)return
                    val saved = canvas.save()
                    try {
                        canvas.clipRect(0, content.height - h, w, content.height)
                        canvas.translate(0f, (content.height - h).toFloat())
                        scope.draw(
                            density,
                            androidx.compose.ui.unit.LayoutDirection.Ltr,
                            androidx.compose.ui.graphics.Canvas(canvas),
                            androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
                        ) {
                            val phase = if (animate) clipPhase(android.os.SystemClock.uptimeMillis()) else 0.5f
                            drawClipPanel(resolved, phase)
                        }
                    } finally {
                        canvas.restoreToCount(saved)
                    }
                }
            }

        fun resize() {
            decoration.setBounds(0, content.height - content.paddingBottom, content.width, content.height)
            decoration.invalidateSelf()
        }
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> resize() }
        content.addOnLayoutChangeListener(listener)
        val pulse =
            object : Runnable {
                override fun run() {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        decoration.invalidateSelf()
                        content.postDelayed(this, 50L)
                    }
                }
            }
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) content.post(pulse)
                if (event == Lifecycle.Event.ON_PAUSE) content.removeCallbacks(pulse)
            }
        if (animate) lifecycle.addObserver(observer)
        content.overlay.add(decoration)
        resize()
        onDispose {
            content.removeOnLayoutChangeListener(listener)
            if (animate) {
                lifecycle.removeObserver(observer)
                content.removeCallbacks(pulse)
            }
            content.overlay.remove(decoration)
        }
    }
}
