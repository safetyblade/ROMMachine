package com.swordfish.lemuroid.app.shared.input

import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MappingDestinationTest {
    @Test fun precedenceResetAndIsolation() {
        val owner = PlayerProfile.LEGACY_OWNER_ID
        val keys = mutableMapOf<String, ControllerProfileStore.Profile>()

        fun read(
            profile: String,
            system: String,
            game: String,
        ) = MappingDestination.resolve(MappingDestination.key(profile, system, game), keys::get)
        val console = MappingDestination.key(owner, "gc", null)
        val game = MappingDestination.key(owner, "gc", "one")
        keys[console] = ControllerProfileStore.Profile(buttons = mapOf(96 to 97))
        keys["one"] = ControllerProfileStore.Profile(buttons = mapOf(96 to 99))
        assertEquals(99, read(owner, "gc", "one")?.get(96))
        assertNull(read("other", "gc", "one"))
        assertNull(read(owner, "xbox", "two"))
        assertEquals(97, read(owner, "gc", "two")?.get(96))
        keys[game] = ControllerProfileStore.Profile(buttons = mapOf(96 to 100))
        assertEquals(100, read(owner, "gc", "one")?.get(96))
        keys[game] = ControllerProfileStore.Profile()
        assertEquals(97, read(owner, "gc", "one")?.get(96))
        assertEquals(99, keys["one"]?.buttons?.get(96))
    }
}
