package com.swordfish.lemuroid.app.shared.profile

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.ProfileNativeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class ProfileNativeEnvironmentTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun allNativePlansAreDisjointAndRemainUnverified() {
        val first = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        val cartridge = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        for (engine in ProfileNativeEnvironment.Engine.entries) {
            for (system in engine.systems) {
                fun plan(
                    player: String,
                    game: String,
                ) = ProfileNativeEnvironment.plan(folder.root, player, game, system, engine.id)

                val a = plan(first, cartridge)
                val b = plan(second, cartridge)
                assertEquals(ProfileNativeEnvironment.Readiness.UNVERIFIED, a.readiness)
                assertNotEquals(a.root, b.root)
                assertFalse(checkNotNull(a.root).exists())
                if (engine.scope == ProfileNativeEnvironment.Scope.PLAYER_ENGINE) {
                    assertEquals(a.root, plan(first, other).root)
                } else {
                    assertNotEquals(a.root, plan(first, other).root)
                }
                val legacy = plan(PlayerProfile.LEGACY_OWNER_ID, cartridge)
                assertEquals(ProfileNativeEnvironment.Readiness.LEGACY_OWNER, legacy.readiness)
                assertNull(legacy.root)
            }
        }
        val unsupported = ProfileNativeEnvironment.plan(folder.root, first, cartridge, SystemID.GBA, "xenia-android")
        assertEquals(ProfileNativeEnvironment.Readiness.UNSUPPORTED, unsupported.readiness)
        assertNull(unsupported.root)
    }
}
