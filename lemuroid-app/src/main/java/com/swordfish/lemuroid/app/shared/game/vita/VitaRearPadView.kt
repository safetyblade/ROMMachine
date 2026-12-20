package com.swordfish.lemuroid.app.shared.game.vita

import android.view.MotionEvent

internal class VitaRearPadView(
    context: android.content.Context,
    private var palette: IntArray?,
    private val send: (Int, Int, Float, Float) -> Boolean,
) : android.view.View(context) {
    private val contacts = mutableMapOf<Int, Pair<Float, Float>>()
    private var freshGestureRequired = true
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    init {
        contentDescription = "Vita rear touchpad"
        isClickable = true
    }

    fun setPalette(value: IntArray) {
        palette = value
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val bounds = android.graphics.RectF(2f, 2f, width - 2f, height - 2f)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = palette?.get(1)?.let { (it and 0x00ffffff) or 0xcc000000.toInt() } ?: 0xcc111923.toInt()
        canvas.drawRoundRect(bounds, 12f, 12f, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = palette?.get(3) ?: 0xff4ed8c4.toInt()
        canvas.drawRoundRect(bounds, 12f, 12f, paint)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = palette?.get(4) ?: 0xffedf6f2.toInt()
        paint.textSize = minOf(height * .24f, 13f * resources.displayMetrics.scaledDensity)
        paint.textAlign = android.graphics.Paint.Align.CENTER
        canvas.drawText("REAR TOUCH", width / 2f, height / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
        contacts.values.forEach { (x, y) ->
            paint.color = palette?.get(3) ?: 0xff4ed8c4.toInt()
            canvas.drawCircle(x * width, y * height, 7f, paint)
        }
    }

    private fun update(
        event: MotionEvent,
        index: Int,
        action: Int,
    ) {
        val id = event.getPointerId(index)
        val contact =
            VitaViewportGeometry.contact(
                event.getX(index),
                event.getY(index),
                width,
                height,
                requireInside = action == 0,
            ) ?: return
        val (x, y) = contact
        if (action == 0) {
            if (contacts.size < 8 && id !in contacts && send(action, id, x, y)) contacts[id] = x to y
        } else if (id in contacts) {
            if (send(action, id, x, y)) {
                if (action == 1) contacts[id] = x to y else contacts.remove(id)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            release()
            // Do not reuse an ID whose native cancellation has not yet succeeded.
            if (contacts.isNotEmpty()) return true
            freshGestureRequired = false
        }
        if (freshGestureRequired) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> update(event, event.actionIndex, 0)
            MotionEvent.ACTION_MOVE -> repeat(event.pointerCount) { update(event, it, 1) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> update(event, event.actionIndex, 2)
            MotionEvent.ACTION_CANCEL -> release()
        }
        invalidate()
        return true
    }

    fun release() {
        freshGestureRequired = true
        contacts.toMap().forEach { (id, position) ->
            if (send(3, id, position.first, position.second)) contacts.remove(id)
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }
}
