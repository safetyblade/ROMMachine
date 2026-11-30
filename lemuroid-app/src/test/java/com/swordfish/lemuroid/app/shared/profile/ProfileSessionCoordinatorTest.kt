package com.swordfish.lemuroid.app.shared.profile

import com.swordfish.lemuroid.app.shared.profile.ProfileSessionCoordinator.Result
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ProfileSessionCoordinatorTest {
    private val owner = player(Role.MANAGER)
    private val adult = player(Role.STANDARD)
    private val child = player(Role.JUNIOR)
    private val otherChild = player(Role.JUNIOR)
    private val profiles = listOf(owner, adult, child, otherChild).associateBy { it.profileId }.toMutableMap()
    private var verified = true
    private var attempts = 0
    private var idle = true
    private var ready = true
    private var afterAuth: () -> Unit = {}

    private fun player(role: Role) =
        PlayerProfile(UUID.randomUUID().toString(), role.name, role.name, null, null, 0, false)

    private fun coordinator(enabled: Boolean = true) =
        ProfileSessionCoordinator(
            directory = ProfileDirectory { profiles[it] },
            credentials =
                ParentCredentialVerifier {
                    attempts++
                    afterAuth()
                    verified
                },
            fence =
                ProfileSwitchFence { action ->
                    if (idle) action()
                    idle
                },
            activation = ProfileActivationPolicy { ready },
            enabled = enabled,
        )

    @Test
    fun disabledAndLockedStartsNeverGrantManager() =
        runBlocking {
            val disabled = coordinator(false)
            assertEquals(Result.DISABLED, disabled.switch(null, owner.profileId))
            assertNull(disabled.session.value)
            val service = coordinator()
            verified = false
            assertEquals(Result.AUTHENTICATION_REQUIRED, service.switch(null, owner.profileId))
            assertNull(service.session.value)
            assertFalse(service.mayManage(UUID.randomUUID()))
            verified = true
            assertEquals(Result.SWITCHED, service.switch(null, owner.profileId))
            assertTrue(service.mayManage(service.session.value!!.epoch))
            assertNull(coordinator().session.value)
        }

    @Test
    fun juniorCannotEscapeAndStaleEpochCannotSwitchOrManage() =
        runBlocking {
            val service = coordinator()
            assertEquals(Result.SWITCHED, service.switch(null, owner.profileId))
            val managerEpoch = service.session.value!!.epoch
            assertEquals(Result.SWITCHED, service.switch(managerEpoch, child.profileId))
            val junior = service.session.value!!
            assertFalse(service.mayManage(managerEpoch))
            assertEquals(Result.STALE_SESSION, service.switch(managerEpoch, adult.profileId))
            verified = false
            for (target in listOf(owner, adult, otherChild)) {
                assertEquals(Result.AUTHENTICATION_REQUIRED, service.switch(junior.epoch, target.profileId))
                assertEquals(junior, service.session.value)
            }
            verified = true
            assertEquals(Result.SWITCHED, service.switch(junior.epoch, adult.profileId))
            assertFalse(service.mayManage(service.session.value!!.epoch))
            assertEquals(5, attempts)
        }

    @Test
    fun busyUnreadyAndChangedProfilesDoNotReplaceSession() =
        runBlocking {
            val service = coordinator()
            assertEquals(Result.SWITCHED, service.switch(null, owner.profileId))
            val original = service.session.value!!
            idle = false
            assertEquals(Result.BUSY, service.switch(original.epoch, adult.profileId))
            idle = true
            ready = false
            assertEquals(Result.STORAGE_NOT_READY, service.switch(original.epoch, adult.profileId))
            ready = true
            assertEquals(Result.INVALID_PROFILE, service.switch(original.epoch, "invalid"))
            assertEquals(original, service.session.value)
            assertEquals(Result.SWITCHED, service.switch(original.epoch, child.profileId))
            val junior = service.session.value!!
            afterAuth = { profiles[owner.profileId] = owner.copy(archived = true) }
            assertEquals(Result.INVALID_PROFILE, service.switch(junior.epoch, owner.profileId))
            assertEquals(junior, service.session.value)
        }

    @Test
    fun managerElevationRequiresFreshAuthenticationAndCancellationRetainsOriginal() =
        runBlocking {
            val service = coordinator()
            assertEquals(Result.SWITCHED, service.switch(null, adult.profileId))
            val original = service.session.value!!
            verified = false
            assertEquals(Result.AUTHENTICATION_REQUIRED, service.switch(original.epoch, owner.profileId))
            assertEquals(original, service.session.value)
            verified = true
            afterAuth = { throw CancellationException("Cancelled credential request") }
            try {
                service.switch(original.epoch, owner.profileId)
                throw AssertionError("Expected credential cancellation")
            } catch (_: CancellationException) {
                assertEquals(original, service.session.value)
            }
            afterAuth = {}
            assertEquals(Result.SWITCHED, service.switch(original.epoch, owner.profileId))
            val manager = service.session.value!!
            profiles[owner.profileId] = owner.copy(role = Role.STANDARD.name)
            assertFalse(service.mayManage(manager.epoch))
            assertEquals(Result.STALE_SESSION, service.switch(manager.epoch, adult.profileId))
        }
}
