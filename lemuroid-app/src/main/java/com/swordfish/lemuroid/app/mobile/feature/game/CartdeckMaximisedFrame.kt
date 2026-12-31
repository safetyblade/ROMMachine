package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.main.ReportCartlinkFrame
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckLighting
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionTokens
import android.graphics.Rect as AndroidRect

/**
 * Game-first native host display. Its actual SurfaceView is positioned inside
 * this measured rectangle; no second renderer, viewport crop or touch owner.
 * TV keeps overscan clearance in addition to Android safeDrawing insets.
 */
@Composable
internal fun CartdeckMaximisedFrame(
    tokens: CartdeckEditionTokens,
    onViewport: (AndroidRect) -> Unit,
    presentationAspect: Float = 4f / 3f,
    isTv: Boolean = false,
    showBorder: Boolean = true,
    lighting: CartdeckLighting = CartdeckLighting(),
    highContrast: Boolean = false,
    surroundArt: String? = null,
    mountedPortrait: Boolean = false,
    combined: Boolean = false,
    onMountedStick: ((Offset?) -> Unit)? = null,
    mountedShell: (@Composable (Rect?, Rect?) -> Unit)? = null,
) {
    val trim = if (showBorder || mountedShell != null) 6.dp else 0.dp
    var root by remember { mutableStateOf<Rect?>(null) }
    var video by remember { mutableStateOf<Rect?>(null) }
    val safe =
        if (mountedPortrait) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        } else {
            WindowInsets.safeDrawing
        }
    BoxWithConstraints(
        Modifier.fillMaxSize().windowInsetsPadding(safe)
            .onGloballyPositioned { root = it.boundsInRoot() },
    ) {
        val placement =
            if (mountedPortrait) {
                Modifier.fillMaxSize().mountedAperture(presentationAspect, showBorder || mountedShell != null, combined)
            } else {
                val density = LocalDensity.current
                val safeMargin = if (isTv) 32.dp else trim
                val fit =
                    NativeViewportPolicy.fit(
                        (maxWidth - safeMargin * 2).value,
                        (maxHeight - safeMargin * 2).value,
                        presentationAspect,
                        with(density) { 1f.toDp().value },
                    )
                if (fit.width <= 0f || fit.height <= 0f) return@BoxWithConstraints
                Modifier.align(Alignment.Center).size(fit.width.dp, fit.height.dp)
            }
        if (showBorder) {
            Canvas(Modifier.fillMaxSize()) {
                val edge = trim.toPx()
                drawRoundRect(
                    color = tokens.chassis,
                    topLeft = Offset(edge / 2f, edge / 2f),
                    size = Size((size.width - edge).coerceAtLeast(0f), (size.height - edge).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(edge),
                )
                drawRoundRect(
                    color = manufacturedFrameAccent(tokens, lighting, highContrast),
                    topLeft = Offset(edge, edge),
                    size =
                        Size(
                            (size.width - edge * 2f).coerceAtLeast(0f),
                            (size.height - edge * 2f).coerceAtLeast(0f),
                        ),
                    cornerRadius = CornerRadius(5.dp.toPx()),
                    style = Stroke(1.dp.toPx()),
                )
            }
        }
        val panel = root
        val stick =
            if (mountedPortrait && onMountedStick != null) {
                mountedStickArea(panel, video, LocalDensity.current.density)
            } else {
                null
            }
        if (mountedPortrait) ReportCartlinkFrame(video, listOfNotNull(stick))
        mountedShell?.invoke(video, root)
        if (showBorder || mountedShell != null) SmartVisualSurround(surroundArt, video, root)
        Box(
            placement.onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                video = bounds
                NativeViewportPolicy.inwardPixels(
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                )?.let { pixels ->
                    onViewport(
                        AndroidRect(pixels.left, pixels.top, pixels.right, pixels.bottom),
                    )
                }
            },
        )
        if (stick != null && panel != null && onMountedStick != null) {
            MountedStick(stick, panel, tokens.accent, onMountedStick)
        }
    }
}

/** Both hosts measure the actual video child, keeping the outer allocation for the shell. */
internal fun Modifier.mountedAperture(
    aspect: Float?,
    framed: Boolean,
    combined: Boolean = false,
): Modifier =
    layout { child, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val pixels = CartdeckViewportPolicy.portraitPixels(width, height, density, aspect, framed, combined)
        val measured = child.measure(Constraints.fixed(pixels.width, pixels.height))
        layout(width, height) { measured.place(pixels.left, pixels.top) }
    }
