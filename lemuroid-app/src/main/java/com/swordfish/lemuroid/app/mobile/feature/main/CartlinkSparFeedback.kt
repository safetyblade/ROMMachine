package com.swordfish.lemuroid.app.mobile.feature.main

/** Local, event-only feedback. Never describes an observed input as an in-game hit. */
internal enum class CartlinkSparEvent {
    STEP_MATCHED,
    SEQUENCE_MATCHED,
    REPETITION_MATCHED,
    ENTRY_ADVANCED,
    PLAYLIST_FINISHED,
    MANUAL_ADVANCED,
    MANUAL_FINISHED,
    SKIPPED,
    RESTARTED,
    INPUT_RESET,
}

internal enum class CartlinkSparExpression {
    READY,
    IMPRESSED,
    TRIUMPH,
    FOCUSED,
}

internal data class CartlinkSparReaction(
    val expression: CartlinkSparExpression,
    val message: String,
)

internal class CartlinkSparFeedback {
    private var lastAt: Long? = null
    private var priority = 0
    private var nextVariant = 0

    fun reset() {
        lastAt = null
        priority = 0
        nextVariant = 0
    }

    fun react(
        event: CartlinkSparEvent,
        now: Long,
        count: Int = 0,
    ): CartlinkSparReaction? {
        val level =
            when (event) {
                CartlinkSparEvent.STEP_MATCHED -> 1
                CartlinkSparEvent.REPETITION_MATCHED -> 2
                CartlinkSparEvent.SEQUENCE_MATCHED,
                CartlinkSparEvent.ENTRY_ADVANCED,
                -> 3
                else -> 4
            }
        val previous = lastAt
        if (previous != null && now >= previous && now - previous < 750L && level <= priority && level < 4) {
            return null
        }
        lastAt = now
        priority = level
        val alternate = nextVariant++ % 2 == 1
        return when (event) {
            CartlinkSparEvent.STEP_MATCHED ->
                CartlinkSparReaction(
                    CartlinkSparExpression.IMPRESSED,
                    if (alternate) "That input counts." else "Clean input. Keep going.",
                )
            CartlinkSparEvent.SEQUENCE_MATCHED ->
                CartlinkSparReaction(CartlinkSparExpression.TRIUMPH, "Sequence matched. Nice work.")
            CartlinkSparEvent.REPETITION_MATCHED ->
                CartlinkSparReaction(
                    CartlinkSparExpression.IMPRESSED,
                    if (alternate) "Another repetition matched." else "Repetition matched. Again.",
                )
            CartlinkSparEvent.ENTRY_ADVANCED ->
                CartlinkSparReaction(CartlinkSparExpression.TRIUMPH, "Target met. Next command.")
            CartlinkSparEvent.PLAYLIST_FINISHED ->
                CartlinkSparReaction(
                    CartlinkSparExpression.TRIUMPH,
                    "Playlist done. $count input-matched reps.",
                )
            CartlinkSparEvent.MANUAL_ADVANCED ->
                CartlinkSparReaction(CartlinkSparExpression.READY, "Manual progress recorded.")
            CartlinkSparEvent.MANUAL_FINISHED ->
                CartlinkSparReaction(CartlinkSparExpression.READY, "Manual sequence finished.")
            CartlinkSparEvent.SKIPPED ->
                CartlinkSparReaction(CartlinkSparExpression.READY, "Skipped. On to the next.")
            CartlinkSparEvent.RESTARTED ->
                CartlinkSparReaction(CartlinkSparExpression.READY, "Fresh attempt. Ready when you are.")
            CartlinkSparEvent.INPUT_RESET ->
                CartlinkSparReaction(CartlinkSparExpression.FOCUSED, "Input reset. Try the sequence again.")
        }
    }
}
