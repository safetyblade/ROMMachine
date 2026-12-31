package com.swordfish.lemuroid.app.shared.input

import android.view.MotionEvent
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlin.math.hypot

/** Negative tokens only exist inside mapping profiles. Android and emulator keys stay unchanged. */
internal object PadActions {
    const val OFF = -1099
    val left = listOf(-1001, -1002, -1003, -1004)
    val right = listOf(-1005, -1006, -1007, -1008)
    val sticks = left + right
    val dpad = (19..22).toList()

    private val labels = listOf("Up", "Down", "Left", "Right")

    fun label(code: Int): String? =
        when (code) {
            OFF -> "Unassigned"
            in left -> "Left stick " + labels[left.indexOf(code)]
            in right -> "Right stick " + labels[right.indexOf(code)]
            else -> null
        }

    fun actions(id: TouchControllerID?): List<Int> =
        when (id) {
            null, TouchControllerID.PSX_DUALSHOCK, TouchControllerID.GAMECUBE,
            TouchControllerID.WII_CLASSIC, TouchControllerID.WII_NUNCHUK,
            TouchControllerID.XBOX, TouchControllerID.XBOX360, TouchControllerID.N64,
            -> sticks
            TouchControllerID.NINTENDO_3DS -> sticks
            TouchControllerID.DESMUME, TouchControllerID.MELONDS -> right
            TouchControllerID.PSP, TouchControllerID.DREAMCAST -> left
            else -> emptyList()
        }

    // Layouts without a combined touch inventory still have a bounded guest button set.
    fun supports(
        id: TouchControllerID?,
        code: Int,
        vita: Boolean,
    ): Boolean {
        if (code in 19..22 || code == 108) return true
        if (vita) return code in listOf(96, 97, 99, 100, 102, 103, 104, 105, 109)
        return when (id) {
            TouchControllerID.NES, TouchControllerID.SMS, TouchControllerID.ATARI7800,
            TouchControllerID.ARCADE_2,
            -> code in listOf(96, 97, 109)
            TouchControllerID.ATARI2600 -> code in listOf(97, 102, 104, 109)
            TouchControllerID.GENESIS_3, TouchControllerID.ARCADE_3 -> code in listOf(96, 97, 100, 109)
            TouchControllerID.PCE, TouchControllerID.PCE_SIX, TouchControllerID.GENESIS_6,
            TouchControllerID.ARCADE_6,
            -> code in listOf(96, 97, 99, 100, 102, 103, 109)
            TouchControllerID.ARCADE_4, TouchControllerID.WS_PORTRAIT -> code in listOf(96, 97, 99, 100, 109)
            TouchControllerID.N64 -> code in listOf(97, 100, 102, 103, 104)
            TouchControllerID.PSP, TouchControllerID.DREAMCAST, TouchControllerID.NINTENDO_3DS -> code !in 106..107
            else -> true
        }
    }

    fun specialLabel(
        id: TouchControllerID?,
        code: Int,
    ): String? =
        when (id) {
            TouchControllerID.N64 ->
                when (code) {
                    97 -> "A"
                    100 -> "B"
                    104 -> "Z"
                    else -> null
                }
            TouchControllerID.GAMECUBE ->
                when (code) {
                    103 -> "Z"
                    104 -> "L trigger"
                    105 -> "R trigger"
                    else -> null
                }
            else -> null
        }

    fun sources(
        axes: Set<Int>,
        normalized: Boolean,
    ): Set<Int> =
        buildSet {
            if (normalized || MotionEvent.AXIS_HAT_X in axes || MotionEvent.AXIS_HAT_Y in axes) addAll(dpad)
            if (!normalized && MotionEvent.AXIS_X in axes && MotionEvent.AXIS_Y in axes)addAll(left)
            if ((MotionEvent.AXIS_Z in axes && MotionEvent.AXIS_RZ in axes) ||
                (MotionEvent.AXIS_RX in axes && MotionEvent.AXIS_RY in axes)
            ) {
                addAll(right)
            }
            if (MotionEvent.AXIS_LTRIGGER in axes || MotionEvent.AXIS_BRAKE in axes)add(104)
            val rightTrigger = MotionEvent.AXIS_RTRIGGER in axes || MotionEvent.AXIS_GAS in axes
            if (rightTrigger || MotionEvent.AXIS_THROTTLE in axes) add(105)
        }

    fun output(
        source: Int,
        map: Map<Int, Int>,
    ): Int = map[source]?.takeUnless { it == 0 } ?: source

    // A trigger-only edit must preserve left-stick movement on digital-only systems.
    fun guestTarget(
        source: Int,
        bindings: Map<InputKey, RetroKey>,
        merged: Boolean,
    ): Int? {
        val explicit = bindings[InputKey(source)]?.keyCode?.takeUnless { it == 0 }
        if (explicit != null) return explicit
        return if (merged && source in left) dpad[left.indexOf(source)] else null
    }

    fun mapped(bindings: Map<InputKey, RetroKey>): Boolean =
        bindings.any { (source, target) ->
            source.keyCode < 0 || target.keyCode < 0 ||
                (
                    target.keyCode != 0 && target.keyCode != source.keyCode &&
                        (
                            source.keyCode in 19..22 || target.keyCode in 19..22 ||
                                source.keyCode in 104..105 || target.keyCode in 104..105
                        )
                )
        }

    fun axes(axis: (Int) -> Float): Map<Int, Float> =
        buildMap {
            fun pair(
                keys: List<Int>,
                x: Float,
                y: Float,
            ) {
                if (y != 0f) put(keys[if (y < 0) 0 else 1], kotlin.math.abs(y))
                if (x != 0f) put(keys[if (x < 0) 2 else 3], kotlin.math.abs(x))
            }
            pair(left, axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y))
            pair(right, axis(MotionEvent.AXIS_Z), axis(MotionEvent.AXIS_RZ))
            pair(dpad, axis(MotionEvent.AXIS_HAT_X), axis(MotionEvent.AXIS_HAT_Y))
            put(104, maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)))
            put(
                105,
                maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS), axis(MotionEvent.AXIS_THROTTLE)),
            )
        }
}

/** One per live pad. Key and motion updates own separate contributions to the same guest frame. */
internal class VirtualPad {
    data class Frame(
        val buttons: Set<Int>,
        val lx: Float,
        val ly: Float,
        val rx: Float,
        val ry: Float,
        val lt: Float,
        val rt: Float,
    ) {
        fun axis(code: Int) =
            when (code) {
                MotionEvent.AXIS_X -> lx
                MotionEvent.AXIS_Y -> ly
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RX -> rx
                MotionEvent.AXIS_RZ, MotionEvent.AXIS_RY -> ry
                MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE -> lt
                MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, MotionEvent.AXIS_THROTTLE -> rt
                else -> 0f
            }

        private fun direction(
            positive: Int,
            negative: Int,
        ): Float =
            if (positive in buttons) {
                1f
            } else if (negative in buttons) {
                -1f
            } else {
                0f
            }

        fun motionChanges(
            previous: Frame,
            send: (Int, Float, Float) -> Unit,
        ) {
            val x = direction(22, 21)
            val y = direction(20, 19)
            if (x != previous.direction(22, 21) || y != previous.direction(20, 19))send(0, x, y)
            if (previous.lx != lx || previous.ly != ly)send(1, lx, ly)
            if (previous.rx != rx || previous.ry != ry)send(2, rx, ry)
            if (previous.lt != lt || previous.rt != rt)send(4, lt, rt)
        }

        fun edges(
            previous: Frame,
            send: (Int, Boolean) -> Unit,
        ) {
            previous.buttons.forEach { if (it !in buttons) send(it, false) }
            buttons.forEach { if (it !in previous.buttons) send(it, true) }
        }
    }

    private val held = mutableSetOf<Int>()
    private var motion = emptyMap<Int, Float>()
    var current = Frame(emptySet(), 0f, 0f, 0f, 0f, 0f, 0f)
        private set

    fun key(
        code: Int,
        down: Boolean,
    ) {
        if (down) held.add(code) else held.remove(code)
    }

    fun motion(axis: (Int) -> Float) {
        motion = PadActions.axes(axis)
    }

    fun samples(values: Map<Int, Float>) {
        motion = values
    }

    fun resolve(
        pressure: Boolean,
        target: (Int) -> Int,
    ): Frame {
        val values = mutableMapOf<Int, Float>()

        fun add(
            code: Int,
            amount: Float,
        ) {
            if (!amount.isFinite() || amount <= 0f) return
            val mapped = target(code)
            if (mapped != PadActions.OFF && mapped != 110) {
                values[mapped] = maxOf(values[mapped] ?: 0f, amount.coerceAtMost(1f))
            }
        }
        motion.forEach { (code, value) -> add(code, value) }
        held.forEach { code ->
            // A driver can emit both a threshold key and proportional travel.
            if (code !in 104..105 || (motion[code] ?: 0f) == 0f) add(code, 1f)
        }

        fun value(code: Int) = values[code] ?: 0f

        fun stick(codes: List<Int>): Pair<Float, Float> {
            val x = value(codes[3]) - value(codes[2])
            val y = value(codes[1]) - value(codes[0])
            val radius = if (kotlin.math.abs(x) == 1f && kotlin.math.abs(y) == 1f) hypot(x, y) else 1f
            return x / radius to y / radius
        }
        val (lx, ly) = stick(PadActions.left)
        val (rx, ry) = stick(PadActions.right)
        val buttons =
            values.keys.filterTo(mutableSetOf()) {
                (it in 19..22 || it in 96..109) && (!pressure || it !in 104..105) &&
                    value(it) >= if (it in current.buttons) .4f else .55f
            }
        for (first in listOf(19, 21)) {
            if (first in buttons && first + 1 in buttons) {
                buttons.remove(first)
                buttons.remove(first + 1)
            }
        }
        current = Frame(buttons, lx, ly, rx, ry, if (pressure)value(104) else 0f, if (pressure)value(105) else 0f)
        return current
    }
}
