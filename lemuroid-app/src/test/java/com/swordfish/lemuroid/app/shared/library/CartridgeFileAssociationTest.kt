package com.swordfish.lemuroid.app.shared.library

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartridgeFileAssociationTest {
    private val original = "content://fixture.documents/tree/library/document/library%2Fold.gba"
    private val alias = "content://fixture.documents/tree/root/document/library%2Fold.gba"
    private val destination = "content://fixture.documents/tree/library/document/library%2Fnew.gba"

    @Test
    fun documentAliasIsNotInferredFromNameOrTree() {
        assertTrue(CartridgeSourceMatch.sameDocument(original, alias))
        assertFalse(CartridgeSourceMatch.sameDocument(original, destination))
        assertFalse(CartridgeSourceMatch.sameDocument(original, alias.replace("fixture.documents", "other.documents")))
    }

    @Test
    fun verifiedRebindPreservesRoomAndShelfIdentityAcrossJournalReplay() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val db =
                Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                    .allowMainThreadQueries().build()
            try {
                val game =
                    Game(
                        fileName = "old.gba",
                        fileUri = original,
                        title = "Original",
                        systemId = "gba",
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 10,
                        lastPlayedAt = 20,
                        isFavorite = true,
                        customName = "Custom",
                        customCoverUri = "file:///cover.jpg",
                    )
                db.gameDao().insert(listOf(game))
                val current = db.gameDao().selectShelfGames().first().single()
                val shelf = ShelfStore(context)
                val key = shelfGameKey(current.systemId, current.fileUri)
                shelf.update { it.reconcile(mapOf(key to current.displayName())) }
                val cell = shelf.read().sections.flatMap { it.cells }.single { it.gameKey == key }
                assertThrows(IllegalArgumentException::class.java) {
                    rebindVerifiedRom(current, destination, "new.gba", 3L to "old", 3L to "different")
                }
                val proof = 3L to "matching-checksum"
                val journal = LibraryRefreshJournal(context)
                journal.prepare(listOf(current))
                db.gameDao().update(rebindVerifiedRom(current, destination, "new.gba", proof, proof))
                val persisted = db.gameDao().selectShelfGames().first().single()
                assertEquals(current.copy(fileUri = destination, fileName = "new.gba"), persisted)
                LibraryRefreshJournal(context).reconcile(listOf(persisted), shelf)
                val newKey = shelfGameKey(persisted.systemId, persisted.fileUri)
                assertEquals(cell.id, shelf.read().sections.flatMap { it.cells }.single { it.gameKey == newKey }.id)
                assertFalse(journal.pending())
            } finally {
                db.close()
            }
        }
}
