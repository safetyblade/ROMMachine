package dev.prestwich.cartdeck.windows

import androidx.compose.ui.window.WindowPlacement
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import javax.swing.JPanel
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val GBA_WIDTH = 240
internal const val GBA_HEIGHT = 160
internal enum class ViewportScale { Fit, Integer }
internal data class ViewportBounds(val x: Int, val y: Int, val width: Int, val height: Int)

// Bounds are in device pixels, not dp. Integer mode falls back to fit when the
// available surface is smaller than one native GBA frame.
internal fun viewportBounds(width: Int, height: Int, mode: ViewportScale): ViewportBounds {
    if (width <= 0 || height <= 0) return ViewportBounds(0, 0, 0, 0)
    val fit = minOf(width.toDouble() / GBA_WIDTH, height.toDouble() / GBA_HEIGHT)
    val scale = if (mode == ViewportScale.Integer && fit >= 1) floor(fit) else fit
    val w = (GBA_WIDTH * scale).roundToInt().coerceIn(1, width)
    val h = (GBA_HEIGHT * scale).roundToInt().coerceIn(1, height)
    return ViewportBounds((width - w) / 2, (height - h) / 2, w, h)
}

internal class FullscreenPlacement {
    private var previous = WindowPlacement.Floating
    fun toggle(current: WindowPlacement): WindowPlacement {
        if (current == WindowPlacement.Fullscreen) return previous
        previous = current
        return WindowPlacement.Fullscreen
    }
}

// Decode the exact little-endian BGRA native-host frame in one bounded read.
// Each returned image is owned by the presenter and never mutated thereafter.
internal class GbaFrameReader(private val input: DataInputStream) {
    private val bytes = ByteArray(GBA_WIDTH * GBA_HEIGHT * 4)
    private val pixels = IntArray(GBA_WIDTH * GBA_HEIGHT)
    private val packed = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    fun next(): BufferedImage {
        input.readFully(bytes)
        packed.rewind()
        packed.get(pixels)
        return BufferedImage(GBA_WIDTH, GBA_HEIGHT, BufferedImage.TYPE_INT_ARGB).apply {
            setRGB(0, 0, GBA_WIDTH, GBA_HEIGHT, pixels, 0, GBA_WIDTH)
        }
    }
}

// The process reader replaces one immutable frame slot. Swing repaint() is
// thread-safe and coalesces requests; no per-frame invokeLater queue is needed.
internal class FramePanel : JPanel() {
    private val latest = AtomicReference<BufferedImage?>()
    @Volatile var scaling = ViewportScale.Fit
        set(value) { field = value; repaint() }

    init { background = Color.BLACK; isOpaque = true }

    fun present(image: BufferedImage?) {
        require(image == null || (image.width == GBA_WIDTH && image.height == GBA_HEIGHT))
        latest.set(image)
        repaint()
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val image = latest.get() ?: return
        val graphics = g.create() as Graphics2D
        try {
            val transform = graphics.transform
            val sx = transform.scaleX.takeIf { it.isFinite() && it > 0 } ?: 1.0
            val sy = transform.scaleY.takeIf { it.isFinite() && it > 0 } ?: 1.0
            val bounds = viewportBounds(floor(width * sx).toInt(), floor(height * sy).toInt(), scaling)
            if (bounds.width == 0 || bounds.height == 0) return
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
            val placement = AffineTransform.getTranslateInstance(bounds.x / sx, bounds.y / sy)
            placement.scale(bounds.width / sx / GBA_WIDTH, bounds.height / sy / GBA_HEIGHT)
            graphics.drawImage(image, placement, null)
        } finally { graphics.dispose() }
    }
}
