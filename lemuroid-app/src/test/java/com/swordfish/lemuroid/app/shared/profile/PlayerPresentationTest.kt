package com.swordfish.lemuroid.app.shared.profile

import android.app.Application
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PlayerPresentationTest {
    @get:Rule val folder = TemporaryFolder()

    private fun player(role: PlayerProfile.Role) =
        PlayerProfile(UUID.randomUUID().toString(), role.name, role.name, null, null, 0, false)

    private fun game(name: String) =
        Game(
            fileName = "$name.gb",
            fileUri = "content://fixture/$name",
            title = name,
            systemId = "gb",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1,
            lastPlayedAt = 9,
            isFavorite = true,
        )

    @Test
    fun managerSnapshotPreservesPresentationAndOtherPlayersStartEmpty() {
        val game = game("Test")
        val shelf = ShelfLayout().let { it.copy(appearance = it.appearance.choosePreset("pink")) }
        val owner = PlayerPresentation.legacyOwner(shelf, listOf(game), emptyList(), setOf(game.cartridgeId))
        val store = PlayerPresentationStore(folder.root)
        store.create(owner.playerId, owner)
        val adult = player(PlayerProfile.Role.STANDARD)
        val initial = PlayerPresentationStore.newPlayer(adult)
        assertNull(store.read(adult.profileId))
        store.create(adult.profileId, initial)
        val shown = initial.project(listOf(game), adult).single()
        assertFalse(shown.isFavorite)
        assertNull(shown.lastPlayedAt)
        store.update(adult.profileId, 0) { it.copy(favourites = setOf(game.cartridgeId)) }
        assertEquals(owner, PlayerPresentationStore(folder.root).read(owner.playerId))
        assertTrue(store.read(adult.profileId)!!.favourites.contains(game.cartridgeId))
        assertTrue(game.isFavorite)
        assertEquals(9L, game.lastPlayedAt)
    }

    @Test
    fun juniorDefaultDenyAndHideArePresentationOnly() {
        val a = game("A")
        val b = game("B")
        val junior = player(PlayerProfile.Role.JUNIOR)
        val state = PlayerPresentationStore.newPlayer(junior)
        assertTrue(state.project(listOf(a, b), junior).isEmpty())
        val visible = state.project(listOf(a, b), junior, setOf(b.cartridgeId))
        assertEquals(listOf(b.cartridgeId), visible.map { it.cartridgeId })
        val hidden = state.copy(hidden = setOf(b.cartridgeId))
        assertTrue(hidden.project(listOf(a, b), junior, setOf(b.cartridgeId)).isEmpty())
    }

    @Test
    fun staleRevisionAndIdentityChangeAreRejected() {
        val adult = player(PlayerProfile.Role.STANDARD)
        val store = PlayerPresentationStore(folder.root)
        val initial = PlayerPresentationStore.newPlayer(adult)
        store.create(adult.profileId, initial)
        val next = store.update(adult.profileId, 0) { it }
        assertEquals(1L, next.revision)
        assertTrue(runCatching { store.update(adult.profileId, 0) { it } }.isFailure)
        assertTrue(
            runCatching {
                store.update(adult.profileId, 1) { it.copy(playerId = UUID.randomUUID().toString()) }
            }.isFailure,
        )
        assertEquals(next, store.read(adult.profileId))
    }
}
