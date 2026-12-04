package com.swordfish.lemuroid.app.shared.game

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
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
        assertEquals(interrupted, disposition(ApplicationExitInfo.REASON_SIGNALED, background = true))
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
    fun missingExitDoesNotEstablishFailure() {
        assertEquals(SessionExitEvidence.Disposition.UNRESOLVED, disposition(null))
    }
}
