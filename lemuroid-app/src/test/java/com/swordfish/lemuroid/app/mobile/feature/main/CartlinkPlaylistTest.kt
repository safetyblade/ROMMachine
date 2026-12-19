package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkPlaylistTest {
    private val combo =
        CartlinkCard.Combo("normal", listOf(CartlinkCard.Step("LP", "Standing")))
    private val card =
        CartlinkCard.Playlist(
            "training",
            "sf3-3s",
            listOf(CartlinkCard.PlaylistEntry(combo, 2), CartlinkCard.PlaylistEntry(combo, 3)),
        )

    @Test
    fun completesTargetsAndSeparatesMatchedManualAndSkipped() {
        val start = CartlinkPlaylistProgress()
        val one = start.complete(card, true)
        assertEquals(1, one.repetitions)
        assertEquals(0, one.index)
        val two = one.complete(card, false)
        assertEquals(1, two.index)
        assertEquals(0, two.repetitions)
        val three = two.complete(card, true)
        val finished = three.skip(card)
        assertEquals(CartlinkPlaylistProgress(2, 0, 2, 1, 2), finished)
        assertEquals(finished, finished.complete(card, true))
        assertEquals(finished, finished.skip(card))
        assertEquals(finished, CartlinkPlaylistProgress.decode(finished.encode(), card))
        assertEquals(three, CartlinkPlaylistProgress.decode(three.encode(), card))
    }

    @Test
    fun invalidPersistedResultsReturnToStart() {
        val invalid = CartlinkPlaylistProgress(2, 0, 5, 5, 5)
        assertEquals(CartlinkPlaylistProgress(), CartlinkPlaylistProgress.decode(invalid.encode(), card))
        assertEquals(CartlinkPlaylistProgress(), CartlinkPlaylistProgress.decode("not-json", card))
    }

    @Test
    fun boundedPlaylistContractRejectsInvalidTargetsAndNestedPlaylists() {
        val child = """{"id":"normal","kind":"combo","steps":[{"input":"LP","note":"Standing"}]}"""

        fun raw(
            target: String,
            nested: String = child,
        ): String =
            """{"id":"training","kind":"playlist","edition":"sf3-3s","entries":[{"combo":$nested,"target":$target}]}"""
        val parsed = CartlinkCardContract.parse(raw("3")) as CartlinkCard.Playlist
        assertEquals(3, parsed.entries.single().target)
        for (target in listOf("0", "31", "2.5")) assertNull(CartlinkCardContract.parse(raw(target)))
        assertNull(CartlinkCardContract.parse(raw("1", raw("1"))))
    }
}
