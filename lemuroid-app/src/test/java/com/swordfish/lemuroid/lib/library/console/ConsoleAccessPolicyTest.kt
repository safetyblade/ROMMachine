package com.swordfish.lemuroid.lib.library.console

import com.swordfish.lemuroid.lib.library.console.ConsoleAccessPolicy.Evidence
import com.swordfish.lemuroid.lib.library.console.ConsoleAccessPolicy.Readiness
import com.swordfish.lemuroid.lib.library.console.ConsoleAccessPolicy.Role
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class ConsoleAccessPolicyTest {
    private val player = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val ready =
        ConsoleAccessPolicy.Inspection(
            requested = ConsoleAccessPolicy.Binding(player, UUID.randomUUID(), "test"),
            nativeAccountPlayer = player,
            nativeAccountRequired = true,
            saveOwner = player,
            role = Role.STANDARD,
            sessionAuthenticated = true,
            juniorAllowed = false,
            isolationVerified = true,
            requirements = listOf(Evidence.VERIFIED),
            fullEditionEvidence = Evidence.NOT_REQUIRED,
        )

    @Test
    fun blocksUntrustedSessionAndJuniorWithoutAllowlist() {
        assertEquals(Readiness.PROFILE_DENIED, ConsoleAccessPolicy.assess(ready.copy(sessionAuthenticated = false)))
        assertEquals(Readiness.PROFILE_DENIED, ConsoleAccessPolicy.assess(ready.copy(role = Role.JUNIOR)))
        assertEquals(Readiness.READY, ConsoleAccessPolicy.assess(ready.copy(role = Role.JUNIOR, juniorAllowed = true)))
    }

    @Test
    fun blocksUnverifiedIsolationAndOtherPlayerStorage() {
        assertEquals(
            Readiness.ISOLATION_UNVERIFIED,
            ConsoleAccessPolicy.assess(ready.copy(isolationVerified = false)),
        )
        assertEquals(
            Readiness.IDENTITY_UNVERIFIED,
            ConsoleAccessPolicy.assess(ready.copy(nativeAccountPlayer = null)),
        )
        assertEquals(
            Readiness.READY,
            ConsoleAccessPolicy.assess(ready.copy(nativeAccountPlayer = null, nativeAccountRequired = false)),
        )
        assertEquals(Readiness.IDENTITY_CONFLICT, ConsoleAccessPolicy.assess(ready.copy(nativeAccountPlayer = other)))
        assertEquals(Readiness.STORAGE_UNVERIFIED, ConsoleAccessPolicy.assess(ready.copy(saveOwner = other)))
        assertEquals(Readiness.STORAGE_UNVERIFIED, ConsoleAccessPolicy.assess(ready.copy(saveOwner = null)))
    }

    @Test
    fun unknownEvidenceDoesNotBecomeFullAccess() {
        for (evidence in listOf(Evidence.MISSING, Evidence.UNKNOWN, Evidence.UNSUPPORTED)) {
            assertEquals(
                Readiness.ENTITLEMENT_UNVERIFIED,
                ConsoleAccessPolicy.assess(ready.copy(fullEditionEvidence = evidence)),
            )
            assertEquals(
                Readiness.REQUIREMENTS_UNMET,
                ConsoleAccessPolicy.assess(ready.copy(requirements = listOf(evidence))),
            )
        }
        assertEquals(Readiness.READY, ConsoleAccessPolicy.assess(ready.copy(fullEditionEvidence = Evidence.VERIFIED)))
    }
}
