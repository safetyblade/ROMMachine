package dev.prestwich.cartdeck.windows

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

class GameStoreTest {
    @Test fun safeSaveAndRecentRoundTrip() {
        val root=Files.createTempDirectory("cartdeck-store-test").toFile()
        try {
            val store=GameStore(root)
            val rom=File(root,"fixture.gba").apply{writeBytes(byteArrayOf(1,2,3))}
            val game=store.identify(rom)
            store.remember(game)
            assertEquals(game,store.recent())
            val original=store.save(game)
            original.writeBytes(ByteArray(32768){42})
            store.state(game).writeBytes(byteArrayOf(9))
            val exported=File(root,"backup.sav")
            store.export(game,exported)
            assertFails { store.export(game,exported) }
            assertEquals(42,exported.readBytes()[0].toInt())
            val bad=File(root,"bad.sav").apply{writeBytes(byteArrayOf(2))}
            assertFails {store.restore(game,bad)}
            assertEquals(42,original.readBytes()[0].toInt())
            exported.writeBytes(ByteArray(32768){7})
            store.restore(game,exported)
            assertEquals(7,original.readBytes()[0].toInt())
            assertFalse(store.state(game).exists())
            val archive=File(root,"safesave/${game.digest}").listFiles()?.single()
            assertNotNull(archive)
            assertEquals(42,File(archive,"previous.sav").readBytes()[0].toInt())
            assertEquals(9,File(archive,"previous.state").readBytes()[0].toInt())
            store.saveNotes(game,"fixture notes")
            assertEquals("fixture notes",store.loadNotes(game))
            rom.writeBytes(byteArrayOf(4))
            assertEquals(null,store.recent())
            println("SAFESAVE_STORE_PASS backup=1 restore=1 invalid_rejected=1 recent_identity=1 notes=1")
        } finally { root.deleteRecursively() }
    }
}
