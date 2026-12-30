package com.swordfish.lemuroid.app.shared.input

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window

internal class ContactGuard {
    enum class Decision { PASS, CANCEL, DROP }

    private var accepted = false

    fun route(
        start: Boolean,
        end: Boolean,
        covered: Boolean,
    ): Decision {
        if (start) accepted = !covered
        if (!accepted) return Decision.DROP
        if (end || covered) accepted = false
        return if (covered) Decision.CANCEL else Decision.PASS
    }
}

/** Host handles Shelf shortcuts before generic page and Back translation. */
interface ShelfNavigationWindow

/** Input is intercepted before the host (including SDL) gets the event. */
internal class AdaptiveInput(
    val original: Window.Callback,
    private val guest: AdaptiveGuest?,
    private val decor: View,
    private val capture: Boolean = original is ControllerCaptureWindow,
) : Window.Callback by original {
    private var guard = ContactGuard()
    private var last: MotionEvent? = null
    private val directions = mutableMapOf<Int, PhysicalDirections>()
    private val repeats = mutableMapOf<Pair<Int, Int>, Runnable>()
    private val location = IntArray(2)
    private val excluded = mutableSetOf<Int>()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val pad = AdaptiveControllers.owner
        if (pad == null || !AdaptiveControllers.clipped || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            return original.dispatchTouchEvent(event)
        }
        decor.getLocationOnScreen(location)
        val metrics = decor.resources.displayMetrics
        val boundary = pad.accessibleHeight(metrics)
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) excluded.clear()
        val changed = event.actionIndex
        val id = event.getPointerId(changed)

        fun covered(index: Int) =
            event.getY(index) + location[1] >= boundary ||
                (0 until event.historySize).any { event.getHistoricalY(index, it) + location[1] >= boundary }
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && covered(changed)) {
            excluded += id
        }
        if (excluded.isEmpty()) return deliver(event, (0 until event.pointerCount).any(::covered))
        // A resting clamp contact must not swallow a later stylus or upper finger.
        val keep = (0 until event.pointerCount).filter { event.getPointerId(it) !in excluded }
        if (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP) excluded.remove(id)
        if (keep.isEmpty()) return true
        val index = keep.indexOf(changed)
        val filteredAction =
            when {
                action != MotionEvent.ACTION_POINTER_DOWN && action != MotionEvent.ACTION_POINTER_UP -> action
                index < 0 -> MotionEvent.ACTION_MOVE
                keep.size > 1 -> action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                action == MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
                else -> MotionEvent.ACTION_UP
            }
        val filtered =
            MotionEvent.obtain(
                event.downTime, event.eventTime, filteredAction, keep.size,
                Array(
                    keep.size,
                ) { MotionEvent.PointerProperties().apply { event.getPointerProperties(keep[it], this) } },
                Array(keep.size) { MotionEvent.PointerCoords().apply { event.getPointerCoords(keep[it], this) } },
                event.metaState, event.buttonState, event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags,
                event.source, event.flags,
            )
        try {
            return deliver(filtered, keep.any(::covered))
        } finally {
            filtered.recycle()
        }
    }

    private fun deliver(
        event: MotionEvent,
        covered: Boolean,
    ): Boolean {
        val action = event.actionMasked
        val end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
        return when (guard.route(action == MotionEvent.ACTION_DOWN, end, covered)) {
            ContactGuard.Decision.DROP -> true
            ContactGuard.Decision.CANCEL -> {
                cancelTouch()
                true
            }
            ContactGuard.Decision.PASS -> {
                last?.recycle()
                last = if (end) null else MotionEvent.obtainNoHistory(event)
                original.dispatchTouchEvent(event)
            }
        }
    }

    fun cancelTouch() {
        guard = ContactGuard()
        val cancel = last ?: return
        last = null
        cancel.action = MotionEvent.ACTION_CANCEL
        original.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    private fun direction(
        id: Int,
        code: Int,
        down: Boolean,
    ) {
        val time = SystemClock.uptimeMillis()

        fun send(repeat: Int) {
            original.dispatchKeyEvent(
                KeyEvent(
                    time, SystemClock.uptimeMillis(), if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                    code, repeat, 0, id, 0, 0,
                    if (guest == null && !capture) InputDevice.SOURCE_DPAD else InputDevice.SOURCE_GAMEPAD,
                ),
            )
        }
        val token = id to code
        repeats.remove(token)?.let { decor.removeCallbacks(it) }
        if (down && guest == null && !capture) {
            val task =
                object : Runnable {
                    var count = 0

                    override fun run() {
                        if (!decor.hasWindowFocus() || repeats[token] !== this) return
                        send(++count)
                        if (count < 60) decor.postDelayed(this, 110)
                    }
                }
            repeats[token] = task
            decor.postDelayed(task, 400)
        }
        send(0)
    }

    private fun digital(id: Int): PhysicalDirections? {
        val pad = AdaptiveControllers.pad(id) ?: return null
        // Only opt-in mapping windows consume normalised directions. Preserve other capture paths.
        if (guest?.guestOwnsDirections == false) return null
        if (capture && (
                !pad.definition.normalizePad ||
                    (original as? ControllerCaptureWindow)?.captureDigitalDirections != true
            )
        ) {
            return null
        }
        if (guest != null && !pad.definition.normalizePad && !pad.assignment.cardinal) return null
        if (!pad.adapted) return null
        return directions.getOrPut(id) { PhysicalDirections(pad.assignment.cardinal) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val id = event.deviceId
        if (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) {
            digital(id)?.let { state ->
                if (event.isCanceled) {
                    release(listOf(id))
                } else {
                    state.key(
                        event.keyCode,
                        event.action == KeyEvent.ACTION_DOWN,
                    ) { code, down -> direction(id, code, down) }
                }
                return true
            }
        }
        if (!capture && guest == null && original !is ShelfNavigationWindow &&
            AdaptiveControllers.pad(id)?.adapted == true
        ) {
            val mapped =
                when (event.keyCode) {
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START -> KeyEvent.KEYCODE_DPAD_CENTER
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> KeyEvent.KEYCODE_BACK
                    KeyEvent.KEYCODE_BUTTON_L1 -> KeyEvent.KEYCODE_PAGE_UP
                    KeyEvent.KEYCODE_BUTTON_R1 -> KeyEvent.KEYCODE_PAGE_DOWN
                    else -> return original.dispatchKeyEvent(event)
                }
            if (event.repeatCount > 0) return true
            return original.dispatchKeyEvent(
                KeyEvent(
                    event.downTime, event.eventTime, event.action, mapped, 0, 0, id, 0,
                    event.flags, InputDevice.SOURCE_DPAD,
                ),
            )
        }
        return original.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val id = event.deviceId
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE ||
            event.pointerCount != 1
        ) {
            return original.dispatchGenericMotionEvent(event)
        }
        val pad = digital(id) ?: return original.dispatchGenericMotionEvent(event)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val profile = AdaptiveControllers.pad(id) ?: return original.dispatchGenericMotionEvent(event)
        val stick =
            guest != null && !profile.definition.normalizePad && !profile.assignment.cardinal &&
                profile.assignment.stickMode &&
                !pad.digitalHeld && hatX == 0f && hatY == 0f
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        pad.motion(hatX, hatY, if (stick) 0f else x, if (stick) 0f else y) { code, down -> direction(id, code, down) }
        if (guest != null || capture) {
            if (profile.definition.normalizePad &&
                profile.device.axes.all {
                    it == MotionEvent.AXIS_X ||
                        it == MotionEvent.AXIS_Y || it == MotionEvent.AXIS_HAT_X || it == MotionEvent.AXIS_HAT_Y
                }
            ) {
                return true
            }
            // Forward independent triggers and right stick without replaying the same physical pad.
            val coordinates = MotionEvent.PointerCoords()
            val properties = MotionEvent.PointerProperties()
            event.getPointerCoords(0, coordinates)
            event.getPointerProperties(0, properties)
            if (!stick) coordinates.x = 0f
            if (!stick) coordinates.y = 0f
            coordinates.setAxisValue(MotionEvent.AXIS_HAT_X, 0f)
            coordinates.setAxisValue(MotionEvent.AXIS_HAT_Y, 0f)
            val rest =
                MotionEvent.obtain(
                    event.downTime, event.eventTime, event.action, 1, arrayOf(properties), arrayOf(coordinates),
                    event.metaState, event.buttonState, event.xPrecision, event.yPrecision, id, event.edgeFlags,
                    event.source, event.flags,
                )
            try {
                original.dispatchGenericMotionEvent(rest)
            } finally {
                rest.recycle()
            }
        }
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) release()
        original.onWindowFocusChanged(hasFocus)
    }

    fun release(ids: List<Int>? = null) {
        cancelTouch()
        (ids ?: directions.keys.toList()).forEach { id ->
            directions.remove(id)?.clear { code, down -> direction(id, code, down) }
        }
    }
}
