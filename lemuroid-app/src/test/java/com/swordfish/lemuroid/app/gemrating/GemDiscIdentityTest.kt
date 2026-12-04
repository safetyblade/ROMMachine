package com.swordfish.lemuroid.app.gemrating

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GemDiscIdentityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val first = GemDiscIdentity.Part(1, 100, "a".repeat(40))
    private val second = GemDiscIdentity.Part(2, 200, "b".repeat(40))

    @Test
    fun requiresCompleteOrderedTracksAndExactRepresentation() {
        fixture("psx") { db ->
            disc(db, "verified")
            component(db, "verified", GemDiscIdentity.Representation.TRACKS, first)
            component(db, "verified", GemDiscIdentity.Representation.TRACKS, second)
        }
        val resolver = GemDiscIdentity(context)
        val tracks = GemDiscIdentity.Representation.TRACKS
        assertTrue(resolver.resolve("psx", tracks, listOf(first, second)) is GemDiscIdentity.Match.Confirmed)
        assertEquals(GemDiscIdentity.Match.Unknown, resolver.resolve("psx", tracks, listOf(first)))
        assertEquals(GemDiscIdentity.Match.Unknown, resolver.resolve("psx", tracks, listOf(second, first)))
        assertEquals(
            GemDiscIdentity.Match.Unknown,
            resolver.resolve("psx", tracks, listOf(first, second.copy(size = 201))),
        )
        assertEquals(GemDiscIdentity.Match.Unknown, resolver.resolve("ps2", tracks, listOf(first, second)))
        assertEquals(
            GemDiscIdentity.Match.Unknown,
            resolver.resolve("psx", GemDiscIdentity.Representation.ISO, listOf(first)),
        )
    }

    @Test
    fun keepsDuplicatesNonGameAndDecryptedEvidenceSeparate() {
        val iso = GemDiscIdentity.Representation.ISO
        val decrypted = GemDiscIdentity.Representation.DECRYPTED_PS3
        fixture("ps3") { db ->
            disc(db, "region-a")
            disc(db, "region-b")
            disc(db, "non-game", "NON_GAME_METADATA_ONLY")
            component(db, "region-a", iso, first)
            component(db, "region-b", iso, first)
            component(db, "non-game", iso, second)
            component(db, "region-b", decrypted, first)
            db.execSQL("CREATE TABLE serial (disc_id TEXT, normalized TEXT)")
            db.execSQL("INSERT INTO serial VALUES ('region-a', 'ABCD-12345')")
        }
        val resolver = GemDiscIdentity(context)
        val matches = resolver.resolve("ps3", iso, listOf(first)) as GemDiscIdentity.Match.Review
        assertEquals(setOf("region-a", "region-b"), matches.candidates.map { it.id }.toSet())
        assertEquals(
            "region-b",
            (resolver.resolve("ps3", decrypted, listOf(first)) as GemDiscIdentity.Match.Confirmed).disc.id,
        )
        assertTrue(resolver.resolve("ps3", iso, listOf(second.copy(number = 1))) is GemDiscIdentity.Match.Review)
        assertTrue(resolver.resolve("ps3", iso, emptyList(), "ABCD-12345") is GemDiscIdentity.Match.Review)
        assertTrue(resolver.resolve("ps3", decrypted, listOf(first), "ABCD-12345") is GemDiscIdentity.Match.Review)
        assertEquals(GemDiscIdentity.Match.Unknown, resolver.resolve("ps2", decrypted, listOf(first)))
    }

    @Test
    fun rejectsAlteredArchiveWithoutReplacingInstalledIdentity() =
        runBlocking {
            val iso = GemDiscIdentity.Representation.ISO
            fixture("gc") { db ->
                disc(db, "installed")
                component(db, "installed", iso, first)
            }
            val file = File(context.cacheDir, "altered-gem.zip").apply { writeText("altered archive") }
            val resolver = GemDiscIdentity(context)
            assertTrue(runCatching { resolver.install(Uri.fromFile(file)) }.isFailure)
            val retained = resolver.resolve("gc", iso, listOf(first)) as GemDiscIdentity.Match.Confirmed
            assertEquals("installed", retained.disc.id)
        }

    private fun fixture(
        system: String,
        block: (SQLiteDatabase) -> Unit,
    ) {
        val root = File(context.noBackupFilesDir, "gem-disc-identity/gem-id-runtime-2026.12.03.1")
        root.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(File(root, "$system.sqlite"), null).use { db ->
            db.execSQL(
                """CREATE TABLE disc (id TEXT PRIMARY KEY, identity_id TEXT, title TEXT,
                   source_status TEXT, disposition TEXT, review_hold INTEGER)""",
            )
            db.execSQL(
                """CREATE TABLE component (disc_id TEXT, representation TEXT,
                   component TEXT, size INTEGER, sha1 TEXT)""",
            )
            block(db)
        }
    }

    private fun disc(
        db: SQLiteDatabase,
        id: String,
        status: String = "EXISTING_TITLE_CANDIDATE",
    ) {
        db.execSQL("INSERT INTO disc VALUES (?, ?, ?, 'Verified', ?, 0)", arrayOf(id, id, "Same title", status))
    }

    private fun component(
        db: SQLiteDatabase,
        id: String,
        representation: GemDiscIdentity.Representation,
        part: GemDiscIdentity.Part,
    ) {
        db.execSQL(
            "INSERT INTO component VALUES (?, ?, ?, ?, ?)",
            arrayOf(id, representation.key, part.number.toString(), part.size, part.sha1),
        )
    }
}
