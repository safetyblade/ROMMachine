package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

/**
 * Security authority for JUNIOR restricted sessions and Manager elevation.
 *
 * Key invariants (Commission 003 / A1):
 * - A process starts unverified; entering JUNIOR immediately revokes any earlier setup
 *   verification so prior Manager setup credentials can NEVER be reused to leave JUNIOR.
 * - Leaving JUNIOR (or reaching any privileged route while a JUNIOR profile is active)
 *   requires a fresh Manager credential challenge every time.
 * - A successful exit challenge mints a short-lived, single-use [ExitGrant] (default 60s TTL).
 *   Cancellation, rejected credentials, expiry, or process recreation keeps JUNIOR locked.
 */
class JuniorSessionGate(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val setupTtlMs: Long = DEFAULT_SETUP_TTL_MS,
    private val exitGrantTtlMs: Long = DEFAULT_EXIT_GRANT_TTL_MS,
) {
    data class ExitGrant(
        val token: UUID,
        val issuedAtMs: Long,
        val expiresAtMs: Long,
    )

    enum class ExitOutcome {
        GRANTED,
        REJECTED_OR_CANCELLED,
    }

    private var setupVerifiedUntilMs: Long = 0L
    private var activeExitGrant: ExitGrant? = null

    /** Observable state for Compose hosts; refreshed via [refresh] and mutations. */
    var managerSetupAuthorized by mutableStateOf(false)
        private set

    var lastAuthFailureMessage by mutableStateOf<String?>(null)
        private set

    /** True only when Manager setup verification is valid AND not expired AND no JUNIOR lockout wiped it. */
    fun isManagerSetupValid(): Boolean {
        val valid = setupVerifiedUntilMs > 0L && clockMs() <= setupVerifiedUntilMs
        if (!valid && managerSetupAuthorized) {
            setupVerifiedUntilMs = 0L
            managerSetupAuthorized = false
        }
        return valid
    }

    /** Records a fresh Manager setup verification while already in a non-JUNIOR session. */
    suspend fun authenticateForSetup(
        inJuniorSession: Boolean,
        verifier: suspend () -> Boolean,
    ): Boolean {
        if (inJuniorSession) {
            // Setup authentication is never permitted to bypass the JUNIOR exit gate.
            lastAuthFailureMessage = "Verify Manager credentials to exit JUNIOR Playroom first."
            return false
        }
        val ok = runCatching { verifier() }.getOrDefault(false)
        if (ok) {
            setupVerifiedUntilMs = clockMs() + setupTtlMs
            managerSetupAuthorized = true
            lastAuthFailureMessage = null
        } else {
            lastAuthFailureMessage = "Manager verification was cancelled or declined."
        }
        return ok
    }

    /**
     * MUST be called whenever entering a JUNIOR session or restoring a persisted JUNIOR session
     * on cold start / process recreation. Immediately wipes any earlier setup authorization
     * and any previous exit grant so leaving JUNIOR always demands fresh authentication.
     */
    fun lockForJuniorSession() {
        setupVerifiedUntilMs = 0L
        managerSetupAuthorized = false
        activeExitGrant = null
        lastAuthFailureMessage = null
    }

    /**
     * Runs a fresh Manager credential challenge to exit JUNIOR. Never reuses setup authorization
     * or an earlier exit grant.
     */
    suspend fun requestFreshExitFromJunior(verifier: suspend () -> Boolean): Pair<ExitOutcome, ExitGrant?> {
        // Always invalidate any stale grant before prompting.
        activeExitGrant = null
        setupVerifiedUntilMs = 0L
        managerSetupAuthorized = false
        val verified = runCatching { verifier() }.getOrDefault(false)
        if (!verified) {
            lastAuthFailureMessage = "Manager verification required to leave JUNIOR Playroom."
            return ExitOutcome.REJECTED_OR_CANCELLED to null
        }
        val now = clockMs()
        val grant =
            ExitGrant(
                token = UUID.randomUUID(),
                issuedAtMs = now,
                expiresAtMs = now + exitGrantTtlMs,
            )
        activeExitGrant = grant
        lastAuthFailureMessage = null
        return ExitOutcome.GRANTED to grant
    }

    /** True only if [grant] matches the live, unexpired, unconsumed exit grant. */
    fun isExitGrantValid(grant: ExitGrant?): Boolean {
        val current = activeExitGrant ?: return false
        if (grant == null || current.token != grant.token) return false
        if (clockMs() > current.expiresAtMs) {
            activeExitGrant = null
            return false
        }
        return true
    }

    /**
     * Consumes the single-use exit grant upon leaving JUNIOR. Returns false (failing closed) if
     * missing, already consumed, mismatched, or expired.
     */
    fun consumeExitGrant(grant: ExitGrant?): Boolean {
        if (!isExitGrantValid(grant)) {
            activeExitGrant = null
            lastAuthFailureMessage = "Manager authorization expired. Please verify again."
            return false
        }
        activeExitGrant = null
        // Leaving JUNIOR grants fresh Manager setup authorization for the Profiles management screen
        // only after exiting the JUNIOR session.
        setupVerifiedUntilMs = clockMs() + setupTtlMs
        managerSetupAuthorized = true
        lastAuthFailureMessage = null
        return true
    }

    /** Clears all authorizations (e.g., on explicit lock or activity teardown). */
    fun revokeAll() {
        setupVerifiedUntilMs = 0L
        managerSetupAuthorized = false
        activeExitGrant = null
    }

    fun clearFailureMessage() {
        lastAuthFailureMessage = null
    }

    companion object {
        const val DEFAULT_SETUP_TTL_MS: Long = 5L * 60L * 1000L
        const val DEFAULT_EXIT_GRANT_TTL_MS: Long = 60L * 1000L
    }
}
