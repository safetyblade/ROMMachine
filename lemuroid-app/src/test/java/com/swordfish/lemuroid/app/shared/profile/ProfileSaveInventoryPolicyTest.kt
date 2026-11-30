package com.swordfish.lemuroid.app.shared.profile

import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ProfileSaveInventoryPolicyTest {
    @Test
    fun onlyManagerCanInspectAnotherPlayerAndJuniorRequiresTrustedAllowlist() {
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        fun session(role: PlayerProfile.Role) =
            ProfileSessionCoordinator.Session(owner, role, UUID.randomUUID())

        assertTrue(ProfileSaveInventory.permits(session(PlayerProfile.Role.MANAGER), other))
        assertTrue(ProfileSaveInventory.permits(session(PlayerProfile.Role.STANDARD), owner))
        assertFalse(ProfileSaveInventory.permits(session(PlayerProfile.Role.STANDARD), other))
        assertFalse(ProfileSaveInventory.permits(session(PlayerProfile.Role.JUNIOR), owner))
        assertFalse(ProfileSaveInventory.permits(session(PlayerProfile.Role.JUNIOR), other))
    }
}
