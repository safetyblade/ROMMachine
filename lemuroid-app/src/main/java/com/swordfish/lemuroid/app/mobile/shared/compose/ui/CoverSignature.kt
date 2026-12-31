package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import kotlin.math.max
import kotlin.math.min

// One opaque layer in aperture coordinates, outside the artwork's pan and zoom.
internal class SignatureBanner(context: Context) {
    private val tokens = checkNotNull(CartdeckCuratedDesigns.byId(CartdeckCuratedDesigns.SIGNATURE_ID)).colours
    private val pink = tokens.getValue("accent").toInt()
    private val cyan = tokens.getValue("focus").toInt()
    private val paint = Paint()
    private val mark = checkNotNull(context.getDrawable(R.drawable.cartdeck_mark_foreground)).mutate()
    private val wordmark =
        checkNotNull(context.getDrawable(R.drawable.cartdeck_wordmark_native)).mutate().apply {
            setTint(pink)
        }

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
    ) {
        val h = height * 0.075f
        val line = max(1f, height * 0.003f)
        paint.color = tokens.getValue("glass").toInt()
        canvas.drawRect(0f, 0f, width, h, paint)
        paint.color = pink
        canvas.drawRect(0f, h - line, width * 0.52f, h, paint)
        paint.color = cyan
        canvas.drawRect(width * 0.52f, h - line, width, h, paint)
        // The native launcher vector includes its adaptive-icon inset.
        val scale = min(width / 1448f, height / 1086f)
        val saved = canvas.save()
        canvas.translate(width / 2, (h - line) / 2)
        canvas.scale(scale, scale)
        // Centre the visible paths, accounting for the different insets in the two vectors.
        mark.setBounds(-199, -42, -109, 48)
        mark.draw(canvas)
        wordmark.setBounds(-108, -23, 188, 25)
        wordmark.draw(canvas)
        canvas.restoreToCount(saved)
    }
}

@Composable
internal fun CoverSignature() {
    val context = LocalContext.current
    val banner = remember(context) { SignatureBanner(context) }
    Canvas(Modifier.fillMaxSize()) { banner.draw(drawContext.canvas.nativeCanvas, size.width, size.height) }
}

@Composable
internal fun ArtworkCandidate(
    bitmap: Bitmap,
    placement: CoverPlacement,
    system: String,
    title: String,
) {
    val context = LocalContext.current
    val banner = remember(context, placement.signature) { if (placement.signature) SignatureBanner(context) else null }
    val appearance = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance.current
    val palette = rememberCartridgePalette(appearance, appearance.edition)
    val backdrop = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer.toArgb()
    Box(Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(4f / 3f).clipToBounds()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = title }) {
            drawFinishedCover(
                drawContext.canvas.nativeCanvas, size.width, size.height, bitmap,
                placement, system, palette, banner, backdrop,
            )
        }
    }
}

// Match CoverPicture's Fit, Crop, bias and centre zoom when drawing a selected bitmap or PNG.
internal fun drawFinishedCover(
    canvas: Canvas,
    width: Float,
    height: Float,
    bitmap: Bitmap?,
    placement: CoverPlacement,
    system: String,
    palette: CartridgeVisualPalette,
    banner: SignatureBanner?,
    backdrop: Int,
) {
    canvas.drawColor(palette.apertureGlass.toArgb())
    if (bitmap == null) {
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            androidx.compose.ui.graphics.Canvas(canvas),
            androidx.compose.ui.geometry.Size(width, height),
        ) { drawFallbackArtwork(palette) }
    } else {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val fit = min(width / bitmap.width, height / bitmap.height)
        val crop = max(width / bitmap.width, height / bitmap.height)
        val custom = placement.mode == CoverMode.CUSTOM
        val fill = custom || placement.mode == CoverMode.FILL

        fun image(
            scale: Float,
            x: Float = 0f,
            y: Float = 0f,
        ) {
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            val left = (width - w) * (1 + x) / 2
            val top = (height - h) * (1 + y) / 2
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), paint)
        }
        if (!fill && placement.mode != CoverMode.ORIGINAL) {
            canvas.drawColor(backdrop)
            if (placement.mode == CoverMode.COLOUR ||
                (placement.mode == CoverMode.SMART && handheldCover(system) && bitmap.width <= bitmap.height * 1.25f)
            ) {
                val tones = coverTones(bitmap)
                paint.shader =
                    LinearGradient(
                        0f, 0f, 0f, height, tones.first().toArgb(), tones.last().toArgb(), Shader.TileMode.CLAMP,
                    )
                canvas.drawRect(0f, 0f, width, height, paint)
                paint.shader = null
            } else {
                paint.alpha = 120
                image(crop)
                paint.alpha = 255
            }
        }
        if (custom) image(crop * placement.zoom, placement.x, placement.y) else image(if (fill) crop else fit)
    }
    if (placement.signature) banner?.draw(canvas, width, height)
}
