package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.PixelCopy
import android.view.SurfaceView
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
        val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        button.translationX = 58 * density
        button.setOnApplyWindowInsetsListener { view, insets ->
            val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetTop ?: 0 else 0
            view.translationY = maxOf(insets.systemWindowInsetTop, cutout).toFloat()
            insets
        }
        host.addContentView(button, params)
        button.viewTreeObserver.addOnPreDrawListener {
            val visible = ready()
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
