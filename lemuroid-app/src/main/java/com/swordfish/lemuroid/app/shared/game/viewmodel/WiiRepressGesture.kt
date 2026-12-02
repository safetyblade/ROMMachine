package com.swordfish.lemuroid.app.shared.game.viewmodel

/**
 * Explicit opt-in relative pointer gesture. A release may qualify only after a neutral dwell;
 * a fresh neutral re-press within the bounded gap owns one held action. No direction activates fire.
 * Neutral re-entry sends zero velocity; later drag samples remain live. Reset invalidates in-flight contact.
 */
internal class WiiRepressGesture {
    private var contact = false
    private var blocked = false
    private var firing = false
    private var neutralSince: Long? = null
    private var releasedAt: Long? = null

    fun update(
        neutral: Boolean?,
        now: Long,
        enabled: Boolean,
    ): Boolean {
        if (neutral == null) {
            if (!contact) return false
            val settled = neutralSince?.let { now - it >= SETTLE_MS } == true
            releasedAt = now.takeIf { enabled && !blocked && !firing && settled }
            contact = false
            blocked = false
            firing = false
            neutralSince = null
            return false
        }
        if (!contact) {
            contact = true
            val gap = releasedAt?.let { now - it }
            firing = enabled && neutral && gap != null && gap in MIN_GAP_MS..MAX_GAP_MS
            releasedAt = null
        }
        if (!enabled || blocked) {
            firing = false
            neutralSince = null
            return false
        }
        if (neutral) {
            if (neutralSince == null) neutralSince = now
        } else {
            neutralSince = null
        }
        return firing
    }

    fun reset() {
        blocked = contact
        firing = false
        neutralSince = null
        releasedAt = null
    }

    companion object {
        private const val SETTLE_MS = 120L
        private const val MIN_GAP_MS = 45L
        private const val MAX_GAP_MS = 240L
    }
}
