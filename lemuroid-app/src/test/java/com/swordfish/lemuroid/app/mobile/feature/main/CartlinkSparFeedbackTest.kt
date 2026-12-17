package com.swordfish.lemuroid.app.mobile.feature.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartlinkSparFeedbackTest {
    @Test
    fun repeatedStepFeedbackIsBoundedAndMilestonesTakePriority() {
        val feedback = CartlinkSparFeedback()
        assertEquals(
            CartlinkSparExpression.IMPRESSED,
            feedback.react(CartlinkSparEvent.STEP_MATCHED, 0)?.expression,
        )
        assertNull(feedback.react(CartlinkSparEvent.STEP_MATCHED, 100))
        assertEquals(
            CartlinkSparExpression.TRIUMPH,
            feedback.react(CartlinkSparEvent.SEQUENCE_MATCHED, 150)?.expression,
        )
        assertNull(feedback.react(CartlinkSparEvent.STEP_MATCHED, 200))
        assertEquals(
            CartlinkSparExpression.IMPRESSED,
            feedback.react(CartlinkSparEvent.REPETITION_MATCHED, 1000)?.expression,
        )
    }

    @Test
    fun manualAndResetEventsDoNotClaimRecognisedInput() {
        val feedback = CartlinkSparFeedback()
        val manual = requireNotNull(feedback.react(CartlinkSparEvent.MANUAL_FINISHED, 0))
        assertEquals(CartlinkSparExpression.READY, manual.expression)
        assertTrue(manual.message.startsWith("Manual"))
        val reset = requireNotNull(feedback.react(CartlinkSparEvent.INPUT_RESET, 10))
        assertEquals(CartlinkSparExpression.FOCUSED, reset.expression)
        assertTrue(reset.message.startsWith("Input reset"))
        val finished = requireNotNull(feedback.react(CartlinkSparEvent.PLAYLIST_FINISHED, 20, 4))
        assertTrue(finished.message.contains("4 input-matched reps"))
        feedback.reset()
        assertEquals(
            CartlinkSparExpression.IMPRESSED,
            feedback.react(CartlinkSparEvent.STEP_MATCHED, 21)?.expression,
        )
    }
}
