package com.swordfish.lemuroid.app.shared.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileManagerScreenModelTest {
    private var verified = false

    private val config = JuniorPolicyConfig(approvedContentIds = emptySet(), sessionLimitMinutes = null)

    private fun coreWithProfiles(): ProfileManagerScreenCore {
        val core = ProfileManagerScreenCore(config, ManagerCredentialGate { verified })
        core.create(ManagedProfile("manager", "Manager", ProfileKind.MANAGER))
        core.create(ManagedProfile("kid", "Kid", ProfileKind.JUNIOR))
        core.create(ManagedProfile("guest", "Guest", ProfileKind.STANDARD))
        return core
    }

    @Test
    fun rowsCarryActiveMarkerAndKinds() {
        val model = coreWithProfiles().model()
        assertEquals(listOf("manager", "kid", "guest"), model.rows.map { it.profileId })
        assertTrue(model.rows.first { it.profileId == "manager" }.isActive)
        assertEquals("JUNIOR", model.rows.first { it.profileId == "kid" }.kindLabel)
    }

    @Test
    fun juniorClearIsRefusedVerbatimWithoutCredential() {
        val core = coreWithProfiles()
        assertTrue(
            core
                .model()
                .rows
                .first { it.profileId == "kid" }
                .juniorLocked,
        )
        core.setJunior("kid", junior = false)
        assertEquals(
            "Clearing the Junior flag requires a verified manager credential",
            core.model().lastResultText,
        )
        assertEquals(ProfileKind.JUNIOR, core.state.profile("kid")?.kind)
    }

    @Test
    fun juniorClearSucceedsThroughTheVerifiedCredentialPath() {
        verified = true
        val core = coreWithProfiles()
        assertFalse(
            core
                .model()
                .rows
                .first { it.profileId == "kid" }
                .juniorLocked,
        )
        core.setJunior("kid", junior = false)
        assertNull(core.model().lastResultText)
        assertEquals(ProfileKind.STANDARD, core.state.profile("kid")?.kind)
    }

    @Test
    fun settingJuniorNeedsNoCredential() {
        val core = coreWithProfiles()
        core.setJunior("guest", junior = true)
        assertNull(core.model().lastResultText)
        assertEquals(ProfileKind.JUNIOR, core.state.profile("guest")?.kind)
    }

    @Test
    fun refusedSwitchLeavesStateUntouchedAndSurfacesReason() {
        val core = coreWithProfiles()
        core.archive("guest")
        val before = core.state
        core.switch("guest")
        assertEquals("Archived profiles cannot be made active", core.model().lastResultText)
        assertEquals(before, core.state)
        assertEquals("manager", core.state.activeProfileId)
    }

    @Test
    fun archiveActiveProfileIsRefusedByTheManager() {
        val core = coreWithProfiles()
        core.archive("manager")
        assertEquals(
            "The active profile cannot be archived; switch first",
            core.model().lastResultText,
        )
        assertFalse(core.state.profile("manager")!!.archived)
    }
}
