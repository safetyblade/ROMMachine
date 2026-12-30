package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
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
    mountedShell: (@Composable (Rect?, Rect?) -> Unit)? = null,
) {
    val trim = if (showBorder || mountedShell != null) 6.dp else 0.dp
    var root by remember { mutableStateOf<Rect?>(null) }
    var video by remember { mutableStateOf<Rect?>(null) }
    BoxWithConstraints(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            .onGloballyPositioned { root = it.boundsInRoot() },
    ) {
        val density = LocalDensity.current
        val safeMargin = if (isTv) 32.dp else trim
        val availableWidth = (maxWidth - safeMargin * 2).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - safeMargin * 2).coerceAtLeast(0.dp)
        // Work in Dp after converting the one-pixel raster guard. The final
        // AndroidRect is rounded inward, never spilling into the glass.
        val guardDp = with(density) { 1f.toDp() }
        val fit =
            NativeViewportPolicy.fit(
                availableWidth.value,
                availableHeight.value,
                presentationAspect,
                guardDp.value,
            )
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
        mountedShell?.invoke(video, root)
        if (showBorder || mountedShell != null) SmartVisualSurround(surroundArt, video, root)
        if (fit.width > 0f && fit.height > 0f) {
            Box(
                Modifier
                    .align(if (mountedShell != null) Alignment.TopCenter else Alignment.Center)
                    .then(if (mountedShell != null) Modifier.offset(y = trim) else Modifier)
                    .size(fit.width.dp, fit.height.dp)
                    .onGloballyPositioned { coordinates ->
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
        }
    }
}
