package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.shared.support.SupportReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SessionDiagnosticIdentityTest {
    @Test
    fun verifiedSelectionDoesNotClaimGuestExecution() {
        val digest = "0123456789abcdef".repeat(4)
        val fields = SessionDiagnostics.selectionFields("Xenia Android", "engine-version", digest, "host-build")
        assertEquals(digest, fields["selectedEngineSHA256"])
        assertEquals("engine-version", fields["selectedEngineVersion"])
        assertEquals("host-build", fields["hostBuild"])
        assertFalse(fields.containsKey("actualEngine"))
    }

    @Test
    fun missingOrMalformedIdentityRemainsUncaptured() {
        val fields = SessionDiagnostics.selectionFields("LibretroDroid", null, "not-a-digest", "")
        assertEquals(SupportReport.NOT_CAPTURED, fields["selectedEngineSHA256"])
        assertEquals(SupportReport.NOT_CAPTURED, fields["selectedEngineVersion"])
        assertEquals(SupportReport.NOT_CAPTURED, fields["hostBuild"])
    }
}
