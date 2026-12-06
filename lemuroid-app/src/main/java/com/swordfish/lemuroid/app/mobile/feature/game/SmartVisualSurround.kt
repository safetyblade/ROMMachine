package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.game.SurroundArtworkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Draw only narrow trim outside the measured video aperture; never cover game pixels or own input. */
@Composable
internal fun SmartVisualSurround(
    selection: String?,
    video: Rect?,
    root: Rect?,
) {
    if (selection == null || selection == "hardware" || video == null || root == null) return
    val context = LocalContext.current.applicationContext
    val art by produceState<ImageBitmap?>(null, selection) {
        value = null
        value =
            withContext(Dispatchers.IO) {
                SurroundArtworkStore(context).load(selection)?.asImageBitmap()
            }
    }
    val image = art
    if (selection != "arcade" && image == null) return
    Canvas(Modifier.fillMaxSize()) {
        val l = (video.left - root.left).coerceIn(0f, size.width)
        val t = (video.top - root.top).coerceIn(0f, size.height)
        val r = (video.right - root.left).coerceIn(l, size.width)
        val b = (video.bottom - root.top).coerceIn(t, size.height)
        if (r <= l || b <= t) return@Canvas
        val trim = 16.dp.toPx()
        val strips =
            listOf(
                Rect(l - trim, t - trim, r + trim, t),
                Rect(l - trim, b, r + trim, b + trim),
                Rect(l - trim, t, l, b),
                Rect(r, t, r + trim, b),
            )
        for ((index, strip) in strips.withIndex()) {
            clipRect(strip.left, strip.top, strip.right, strip.bottom) {
                if (image != null) {
                    drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                } else {
                    val colour = if (index % 2 == 0) Color(0xFFBF3838) else Color(0xFF243C76)
                    drawRect(colour, Offset(strip.left, strip.top), Size(strip.width, strip.height))
                }
            }
        }
    }
}
