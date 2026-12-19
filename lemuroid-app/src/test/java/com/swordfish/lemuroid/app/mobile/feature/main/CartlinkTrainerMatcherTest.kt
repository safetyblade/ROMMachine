package com.swordfish.lemuroid.app.mobile.feature.main

import android.view.KeyEvent
import com.swordfish.libretrodroid.GLRetroView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CartlinkTrainerMatcherTest {
    private val plan =
        CartlinkTrainerPlan(
            "sf3-3s",
            listOf(
                CartlinkTrainerPlan.Step(listOf(1, 2, 3), emptyList(), "MK", 400, 650),
                CartlinkTrainerPlan.Step(listOf(6), listOf(2, 3, 6), "P", 400, 650),
            ),
        )
    private val bindings = mapOf("MK" to KeyEvent.KEYCODE_BUTTON_B, "P" to KeyEvent.KEYCODE_BUTTON_X)

    private fun axis(
        seq: Long,
        x: Float,
        y: Float,
        port: Int = 0,
    ) = CartlinkRuntimeInput.Event(
        seq,
        1,
        seq * 20,
        port,
        "axis",
        GLRetroView.MOTION_SOURCE_DPAD,
        x = x,
        y = y,
    )

    private fun button(
        seq: Long,
        key: Int,
        down: Boolean = true,
        port: Int = 0,
    ) = CartlinkRuntimeInput.Event(seq, 1, seq * 20, port, "button", key, down = down)

    @Test
    fun requiresCorrectActionAndFreshOrderedMotion() {
        val matcher = CartlinkTrainerMatcher(plan, bindings, false)
        assertNull(matcher.accept(axis(1, 0f, 1f), 0))
        assertEquals(1, matcher.accept(button(2, KeyEvent.KEYCODE_BUTTON_B), 0))
        assertNull(matcher.accept(button(3, KeyEvent.KEYCODE_BUTTON_B), 1))
        assertNull(matcher.accept(button(4, KeyEvent.KEYCODE_BUTTON_B, false), 1))
        assertNull(matcher.accept(axis(5, 0f, 0f), 1))
        assertNull(matcher.accept(axis(6, 0f, 1f), 1))
        assertNull(matcher.accept(axis(7, 1f, 1f), 1))
        assertNull(matcher.accept(axis(8, 1f, 0f), 1))
        assertEquals(2, matcher.accept(button(9, KeyEvent.KEYCODE_BUTTON_X), 1))
    }

    @Test
    fun crouchingStarterCanCarryDownIntoQuarterCircle() {
        val matcher = CartlinkTrainerMatcher(plan, bindings, false)
        assertNull(matcher.accept(axis(1, 0f, 1f), 0))
        assertEquals(1, matcher.accept(button(2, KeyEvent.KEYCODE_BUTTON_B), 0))
        assertNull(matcher.accept(axis(3, 1f, 1f), 1))
        assertNull(matcher.accept(axis(4, 1f, 0f), 1))
        assertEquals(2, matcher.accept(button(5, KeyEvent.KEYCODE_BUTTON_X), 1))
    }

    @Test
    fun rejectsMissingMotionOtherPortAndDroppedEvents() {
        val matcher = CartlinkTrainerMatcher(plan, bindings, false)
        assertNull(matcher.accept(axis(1, 0f, 1f), 0))
        assertNull(matcher.accept(button(2, KeyEvent.KEYCODE_BUTTON_B, port = 1), 0))
        assertEquals(1, matcher.accept(button(3, KeyEvent.KEYCODE_BUTTON_B), 0))
        assertNull(matcher.accept(axis(4, 1f, 0f), 1))
        assertNull(matcher.accept(button(5, KeyEvent.KEYCODE_BUTTON_X), 1))
        assertEquals(0, matcher.accept(axis(7, 0f, 0f), 1))
        assertNull(matcher.accept(button(8, KeyEvent.KEYCODE_BUTTON_B), 0))
    }

    @Test
    fun standingInputRequiresObservedNeutralAndFacingIsExplicit() {
        val normal =
            CartlinkTrainerPlan(
                "sf3-3s",
                listOf(CartlinkTrainerPlan.Step(listOf(5), emptyList(), "P", 400, 650)),
            )
        val matcher = CartlinkTrainerMatcher(normal, bindings, true)
        assertNull(matcher.accept(axis(1, 0f, -1f), 0))
        assertNull(matcher.accept(button(2, KeyEvent.KEYCODE_BUTTON_X), 0))
        assertNull(matcher.accept(button(3, KeyEvent.KEYCODE_BUTTON_X, false), 0))
        assertNull(matcher.accept(axis(4, 0f, 0f), 0))
        assertEquals(1, matcher.accept(button(5, KeyEvent.KEYCODE_BUTTON_X), 0))
    }
}
