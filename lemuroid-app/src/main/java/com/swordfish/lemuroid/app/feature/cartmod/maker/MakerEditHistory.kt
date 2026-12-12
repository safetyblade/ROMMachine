package com.swordfish.lemuroid.app.feature.cartmod.maker

/** B2-15 bounded undo / redo history shared by the Maker editors. Oldest states are dropped past [maxDepth]. */
class MakerEditHistory<T>(
    private val maxDepth: Int = MAX_DEPTH,
) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val depth: Int get() = past.size

    /** Record [previous] as the state to return to on undo; any redo branch is discarded. */
    fun record(previous: T) {
        past.addLast(previous)
        while (past.size > maxDepth) past.removeFirst()
        future.clear()
    }

    fun undo(current: T): T? {
        if (past.isEmpty()) return null
        future.addLast(current)
        return past.removeLast()
    }

    fun redo(current: T): T? {
        if (future.isEmpty()) return null
        past.addLast(current)
        return future.removeLast()
    }

    companion object {
        const val MAX_DEPTH = 64
    }
}

data class MakerEditResult(
    val accepted: Boolean,
    val reason: String? = null,
) {
    companion object {
        val ACCEPTED = MakerEditResult(true)

        fun rejected(reason: String) = MakerEditResult(false, reason)
    }
}
