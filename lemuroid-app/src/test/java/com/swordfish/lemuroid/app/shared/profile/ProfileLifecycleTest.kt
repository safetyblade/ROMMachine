package com.swordfish.lemuroid.app.shared.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileLifecycleTest {
    private var managerAuthed = false

    private val manager =
        ProfileLifecycleManager(
            JuniorPolicyConfig(approvedContentIds = emptySet(), sessionLimitMinutes = null),
            managerAuthenticated = { managerAuthed },
        )

    private fun applied(op: ProfileOperation): ProfileRegistryState =
        when (op) {
            is ProfileOperation.Applied -> op.state
            is ProfileOperation.Refused -> error("expected Applied, refused: ${op.reason}")
        }

    @Test
    fun deleteOnlyReviewedIdentityAndRefuseStaleWrites() {
        val owner =
            ManagedProfile(
                com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID,
                "Owner",
                ProfileKind.MANAGER,
            )
        val other = ManagedProfile(java.util.UUID.randomUUID().toString(), "Other", ProfileKind.STANDARD)
        val file = java.io.File.createTempFile("registry", ".txt")
        val store = ProfileRegistryStore(file)
        for (role in listOf(ProfileKind.STANDARD, ProfileKind.JUNIOR)) for (archived in listOf(false, true)) {
            val player =
                ManagedProfile(java.util.UUID.randomUUID().toString(), "Taylor", role, archived, setOf("legacy/shared"))
            val state = ProfileRegistryState(listOf(owner, other, player), owner.profileId)
            managerAuthed = false
            assertTrue(manager.deleteIdentity(state, player) is ProfileOperation.Refused)
            managerAuthed = true
            assertTrue(
                manager.deleteIdentity(
                    state.copy(activeProfileId = player.profileId),
                    player,
                ) is ProfileOperation.Refused,
            )
            assertTrue(
                manager.deleteIdentity(
                    state.copy(activeProfileId = other.profileId),
                    owner,
                ) is ProfileOperation.Refused,
            )
            assertTrue(manager.deleteIdentity(state, player.copy(displayName = "Stale")) is ProfileOperation.Refused)
            val legacy = player.copy(profileId = "legacy")
            assertTrue(
                manager.deleteIdentity(
                    state.copy(profiles = listOf(owner, legacy)),
                    legacy,
                ) is ProfileOperation.Refused,
            )
            val sole = player.copy(kind = ProfileKind.MANAGER, archived = false)
            assertTrue(
                manager.deleteIdentity(
                    ProfileRegistryState(listOf(sole, other), other.profileId),
                    sole,
                ) is ProfileOperation.Refused,
            )
            val next = applied(manager.deleteIdentity(state, player))
            assertEquals(listOf(owner, other), next.profiles)
            store.write(state)
            assertTrue(store.replaceReviewed(state, next))
            assertEquals(next, store.read())
            assertTrue(!store.replaceReviewed(state, next))
            file.writeText("invalid")
            assertTrue(!store.replaceReviewed(state, next))
            assertEquals(state, store.read())
        }
    }

    private fun twoProfiles(): ProfileRegistryState {
        val first =
            applied(
                manager.create(
                    ProfileRegistryState(),
                    ManagedProfile("p-1", "One", ProfileKind.MANAGER),
                ),
            )
        return applied(manager.create(first, ManagedProfile("p-2", "Two", ProfileKind.JUNIOR)))
    }

    @Test
    fun juniorPresetCannotChangeRoleOrSwitchPlayers() {
        val state = twoProfiles().copy(activeProfileId = "p-2")
        val child = requireNotNull(state.active())
        val preset = JuniorCartPreset.ROCKET
        assertTrue(manager.setJuniorPreset(state, child, preset) is ProfileOperation.Refused)
        val cosmetic = applied(manager.chooseOwnCarty(state, child, preset))
        assertEquals(state.profiles.first(), cosmetic.profiles.first())
        assertEquals(child.copy(identityRecipe = CartProfileIdentity(preset.identity).encode()), cosmetic.active())
        assertTrue(manager.chooseOwnCarty(twoProfiles(), child, preset) is ProfileOperation.Refused)
        managerAuthed = true
        val next = applied(manager.setJuniorPreset(state, child, preset))
        assertEquals(child.copy(identityRecipe = CartProfileIdentity(preset.identity).encode()), next.active())
        assertEquals(state.profile("p-1"), next.profile("p-1"))
        assertTrue(manager.setJuniorPreset(next, child, preset) is ProfileOperation.Refused)
    }

    @Test
    fun firstProfileBecomesActiveAndDuplicateIdsAreRefused() {
        val state = twoProfiles()
        assertEquals("p-1", state.activeProfileId)
        assertTrue(
            manager.create(state, ManagedProfile("p-1", "Dupe", ProfileKind.STANDARD)) is ProfileOperation.Refused,
        )
    }

    @Test
    fun activeProfileCannotBeArchivedAndArchiveRetainsDataRefs() {
        val state = twoProfiles()
        assertTrue(manager.archive(state, "p-1") is ProfileOperation.Refused)
        val withRefs =
            applied(
                manager.create(
                    state,
                    ManagedProfile("p-3", "Three", ProfileKind.STANDARD, dataRefs = setOf("saves/p-3")),
                ),
            )
        val archived = applied(manager.archive(withRefs, "p-3"))
        assertEquals(setOf("saves/p-3"), archived.profile("p-3")?.dataRefs)
        assertTrue(archived.profile("p-3")?.archived == true)
    }

    @Test
    fun failedSwitchOutOfJuniorLeavesActiveProfileInPlace() {
        val state = applied(manager.switch(twoProfiles(), "p-2"))
        val refused = manager.switch(state, "p-1")
        assertTrue(refused is ProfileOperation.Refused)
        assertEquals("p-2", (refused as ProfileOperation.Refused).state.activeProfileId)
        managerAuthed = true
        assertEquals("p-1", applied(manager.switch(state, "p-1")).activeProfileId)
    }

    @Test
    fun juniorFlagClearsOnlyWithManagerCredential() {
        val state = twoProfiles()
        assertTrue(manager.setJunior(state, "p-2", false) is ProfileOperation.Refused)
        managerAuthed = true
        assertEquals(ProfileKind.STANDARD, applied(manager.setJunior(state, "p-2", false)).profile("p-2")?.kind)
    }

    @Test
    fun codecRoundTripsAndRejectsCorruption() {
        val state = twoProfiles()
        assertEquals(state, ProfileRegistryCodec.decode(ProfileRegistryCodec.encode(state)))
        assertEquals(null, ProfileRegistryCodec.decode("not a registry"))
    }

    @Test
    fun identityChangesAreAuthorisedAndPreserveProfileBindings() {
        val state = twoProfiles()
        val recipe = CartProfileIdentity(JuniorCartPreset.ROCKET.identity, CartIllustratedIcon.ROCKET)
        val self = requireNotNull(state.active())
        val changed = applied(manager.setIdentity(state, self.profileId, recipe))
        assertEquals(self.copy(identityRecipe = recipe.encode()), changed.active())
        assertEquals(state.profile("p-2"), changed.profile("p-2"))
        assertTrue(manager.setIdentity(state, "p-2", recipe) is ProfileOperation.Refused)
        managerAuthed = true
        val next = applied(manager.setIdentity(state, "p-2", recipe))
        assertEquals(state.activeProfileId, next.activeProfileId)
        assertEquals(state.profile("p-2")?.copy(identityRecipe = recipe.encode()), next.profile("p-2"))
        assertEquals(next, ProfileRegistryCodec.decode(ProfileRegistryCodec.encode(next)))
        assertEquals(recipe, CartProfileIdentity.decode(recipe.encode()))
        val junior = applied(manager.switch(next, "p-2"))
        assertTrue(manager.setIdentity(junior, "p-2", recipe) is ProfileOperation.Refused)
        val legacy = ProfileRegistryCodec.encode(state)
        assertTrue(legacy.startsWith("cartdeck-profiles\t1\n"))
        assertEquals(state, ProfileRegistryCodec.decode(legacy))
    }

    @Test
    fun canonicalOwnerCannotBeArchivedOrConvertedWithAnotherManagerPresent() {
        val owner = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
        val registry =
            ProfileRegistryState(
                listOf(
                    ManagedProfile(owner, "Owner", ProfileKind.MANAGER),
                    ManagedProfile("manager-2", "Other", ProfileKind.MANAGER),
                ),
                "manager-2",
            )
        managerAuthed = true
        assertTrue(manager.archive(registry, owner) is ProfileOperation.Refused)
        assertTrue(manager.setJunior(registry, owner, true) is ProfileOperation.Refused)
    }
}
