package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.Toast
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// A separate touch target and a copy of the guest buffer only. Never fall back to the window.
internal class GameplayCapture(
    private val host: Activity,
    private val scope: CoroutineScope,
    private val game: () -> Game?,
    private val surface: () -> SurfaceView?,
    private val ready: () -> Boolean,
) {
    private var pending = false
    private var mounted = false

    fun mount() {
        if (mounted) return
        mounted = true
        val density = host.resources.displayMetrics.density
        val size = (48 * density).toInt()
        val button =
            ImageButton(host).apply {
                contentDescription = "Capture screenshot"
                setImageResource(R.drawable.ic_cartdeck_capture)
                background = null
                setPadding(0, 0, 0, 0)
                isFocusable = false
                setOnClickListener { capture() }
            }
        val root = host.findViewById<ViewGroup>(android.R.id.content) ?: return
        val content = root.getChildAt(0) ?: return
        val initial = (content.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT)
        val origin = IntArray(2)
        val location = IntArray(2)
        var top = 0
        var bottom = 0
        var left = 0
        var right = 0
        var reserved = 0
        var dimensions = 0L
        button.setOnApplyWindowInsetsListener { _, insets ->
            val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
            top = maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0)
            bottom = maxOf(insets.systemWindowInsetBottom, cutout?.safeInsetBottom ?: 0)
            left = maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0)
            right = maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0)
            insets
        }
        host.addContentView(button, params)
        button.alpha = 0f
        button.viewTreeObserver.addOnPreDrawListener {
            val view = surface()
            var visible = false
            if (ready() && view != null && view.isShown && view.height > 0) {
                root.getLocationInWindow(origin)
                view.getLocationInWindow(location)
                val y = location[1] - origin[1]
                val edge = location[0] - origin[0] + view.width
                val signature = root.width.toLong() * 100000L + root.height
                val target =
                    captureSeat(
                        root.width, root.height, y, y + view.height, edge, size,
                        left, top, right, bottom,
                    )
                // A full-height surface needs its own strip. Reserve it on the entire host so
                // the guest, its controls and the touch coordinate system resize together.
                val margin = content.layoutParams as? ViewGroup.MarginLayoutParams
                if (dimensions != signature && reserved != 0 && margin != null) {
                    reserved = 0
                    margin.topMargin = initial
                    content.layoutParams = margin
                } else if (target == null && margin != null && reserved == 0) {
                    reserved = size + top
                    margin.topMargin = initial + reserved
                    content.layoutParams = margin
                } else if (target != null) {
                    button.x = target.first.toFloat()
                    button.y = target.second.toFloat()
                    visible = true
                }
                dimensions = signature
            }
            button.alpha = if (visible) 0.82f else 0f
            button.isClickable = visible
            button.importantForAccessibility =
                if (visible) {
                    android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
                } else {
                    android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            true
        }
    }

    private fun feedback(text: String) {
        if (!host.isDestroyed && !host.isFinishing) Toast.makeText(host, text, Toast.LENGTH_SHORT).show()
    }

    fun capture() {
        if (pending) return
        val source = surface()
        val title = game()?.displayName()
        val unavailable = "Capture unavailable on this game surface. No screenshot saved."
        if (Build.VERSION.SDK_INT < 24 || !ready() || title == null || source == null ||
            !source.isAttachedToWindow || !source.holder.surface.isValid || source.width <= 0 || source.height <= 0
        ) {
            return feedback(unavailable)
        }
        val width = source.width
        val height = source.height
        val scale = minOf(1f, 2560f / maxOf(width, height))
        val takenAt = System.currentTimeMillis()
        val bitmap =
            try {
                Bitmap.createBitmap(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
            } catch (_: OutOfMemoryError) {
                return feedback("Not enough memory for a screenshot.")
            }
        pending = true
        try {
            PixelCopy.request(source, bitmap, { result ->
                if (result != PixelCopy.SUCCESS || host.isDestroyed || !source.isAttachedToWindow ||
                    width != source.width || height != source.height || source !== surface()
                ) {
                    bitmap.recycle()
                    pending = false
                    feedback(unavailable)
                } else {
                    scope.launch {
                        try {
                            val message =
                                withContext(Dispatchers.IO) {
                                    if (!hasPicture(bitmap)) return@withContext unavailable
                                    runCatching {
                                        ScreenshotLibrary.active(host).save(title, takenAt) {
                                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                                        }
                                    }.fold({ "Saved to CARTVAULT › Screenshots" }, { "Couldn't save. Check storage." })
                                }
                            feedback(message)
                        } finally {
                            bitmap.recycle()
                            pending = false
                        }
                    }
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            bitmap.recycle()
            pending = false
            feedback(unavailable)
        }
    }
}

internal fun hasPicture(bitmap: Bitmap): Boolean {
    val row = IntArray(bitmap.width)
    val first = bitmap.getPixel(0, 0)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        if (row.any { it != first }) return true
    }
    return false
}

// Window-local pixels. The surface includes both screens for dual-screen hosts.
internal fun captureSeat(
    width: Int,
    height: Int,
    start: Int,
    end: Int,
    edge: Int,
    size: Int,
    left: Int = 0,
    top: Int = 0,
    right: Int = 0,
    bottom: Int = 0,
): Pair<Int, Int>? {
    val last = width - right - size
    if (last < left) return null
    val x = (edge - size).coerceIn(left, last)
    val side = if (x < width / 2 + size) last else x
    // The footer C-slot is centred. The upper wordmark occupies up to 212dp.
    if (end + size <= height - bottom && side >= width / 2 + size / 2) return side to end
    if (start - size < top) return null
    val upper = if (side >= width / 2 + size * 9 / 4) side else last
    if (start >= size * 3 / 2 && upper < width / 2 + size * 9 / 4 &&
        start - size < size * 3 / 2
    ) {
        return null
    }
    return upper to (start - size)
}
