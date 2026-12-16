package com.swordfish.lemuroid.app.shared.game

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRecoveryPolicyTest {
    private fun disposition(
        reason: Int?,
        explicit: Boolean = false,
        intent: String? = null,
        background: Boolean = false,
    ) = SessionExitEvidence.disposition(reason, explicit, intent, background)

    @Test
    fun normalClosuresAndBackgroundReclamationAreNotCrashes() {
        val interrupted = SessionExitEvidence.Disposition.INTERRUPTION
        assertEquals(interrupted, disposition(ApplicationExitInfo.REASON_USER_REQUESTED))
        assertEquals(interrupted, disposition(ApplicationExitInfo.REASON_LOW_MEMORY, background = true))
        assertEquals(interrupted, disposition(ApplicationExitInfo.REASON_EXIT_SELF, intent = "USER_EXIT"))
        assertEquals(
            SessionExitEvidence.Disposition.UNRESOLVED,
            disposition(ApplicationExitInfo.REASON_SIGNALED, background = true),
        )
    }

    @Test
    fun actualFailuresStillWinOverLifecycleContext() {
        val failure = SessionExitEvidence.Disposition.FAILURE
        assertEquals(failure, disposition(ApplicationExitInfo.REASON_EXIT_SELF))
        assertEquals(failure, disposition(ApplicationExitInfo.REASON_CRASH_NATIVE, background = true))
        assertEquals(failure, disposition(ApplicationExitInfo.REASON_ANR, intent = "USER_EXIT"))
        assertEquals(failure, disposition(null, explicit = true))
    }

    @Test
    fun sessionTokenRejectsPidReuseAndPreservesLegacyFallback() {
        assertTrue(SessionExitEvidence.sessionMatches(SessionExitEvidence.summary("session-a"), "session-a"))
        assertFalse(SessionExitEvidence.sessionMatches(SessionExitEvidence.summary("session-b"), "session-a"))
        assertTrue(SessionExitEvidence.sessionMatches(null, "session-a"))
        assertEquals(SessionExitEvidence.Disposition.FAILURE, disposition(null, intent = "FAILURE_EXIT"))
    }

    @Test
    fun unresolvedPs3LaunchReturnIsDiagnosableWithoutConfirmingCrash() {
        val unresolved = SessionExitEvidence.Disposition.UNRESOLVED

        fun candidate(
            stage: String = "GUEST_INITIALIZATION",
            intent: String? = null,
            background: Boolean = false,
            live: Boolean = false,
            system: String = "ps3",
        ) = SessionExitEvidence.unresolvedPs3Return(unresolved, system, stage, 123, intent, background, live)

        assertTrue(candidate())
        assertFalse(candidate(stage = "INTERACTIVE_GAMEPLAY"))
        assertFalse(candidate(intent = "USER_EXIT"))
        assertFalse(candidate(background = true))
        assertFalse(candidate(live = true))
        assertFalse(candidate(system = "vita"))
    }

    @Test
    fun missingExitDoesNotEstablishFailure() {
        assertEquals(SessionExitEvidence.Disposition.UNRESOLVED, disposition(null))
    }
}
