package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Source-disc metadata is independent of cartridge, save and GEM release identity. */
internal class GemDiscIdentity(context: Context) {
    private val app = context.applicationContext
    private val root = File(app.noBackupFilesDir, "gem-disc-identity")
    private val installed = File(root, VERSION)

    data class Part(val number: Int, val size: Long, val sha1: String)

    enum class Representation(val key: String) {
        ISO("redump_canonical_iso"),
        TRACKS("redump_canonical_track"),
        DECRYPTED_PS3("redump_decrypted_dat"),
    }

    data class SourceDisc(val id: String, val title: String, val sourceStatus: String, val reviewHold: Boolean)

    sealed interface Match {
        data class Confirmed(val disc: SourceDisc) : Match

        data class Review(val candidates: List<SourceDisc>) : Match

        data object Unknown : Match
    }

    fun isInstalled(): Boolean = installed.isDirectory && SYSTEMS.all { File(installed, "$it.sqlite").isFile }

    fun installedVersion(): String? = VERSION.takeIf { isInstalled() }

    suspend fun install(uri: Uri) =
        withContext(Dispatchers.IO) {
            check(root.isDirectory || root.mkdirs())
            val staging = File(root, "install-${java.util.UUID.randomUUID()}")
            check(staging.mkdir())
            try {
                val archive = File(staging, "input.zip")
                requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                    require(copyAndHash(input, archive, PACKAGE_BYTES, "SHA-256") == PACKAGE_SHA256)
                }
                val content = File(staging, "content")
                check(content.mkdir())
                ZipFile(archive).use { zip ->
                    val manifestEntry = requireNotNull(zip.getEntry("shards/manifest.json"))
                    require(manifestEntry.size in 1..32_768)
                    val manifest = zip.getInputStream(manifestEntry).bufferedReader().use { JSONObject(it.readText()) }
                    require(manifest.getInt("schema_version") == 1 && manifest.getString("version") == VERSION)
                    val shards = manifest.getJSONArray("shards")
                    require(shards.length() == 15)
                    val seen = mutableSetOf<String>()
                    repeat(shards.length()) { index ->
                        val shard = shards.getJSONObject(index)
                        val system = shard.getString("system_id")
                        val size = shard.getLong("bytes")
                        require(seen.add(system) && size in 1..96_000_000)
                        if (system in SYSTEMS) {
                            val file = "$system.sqlite"
                            require(shard.getString("file") == file)
                            val entry = requireNotNull(zip.getEntry("shards/$file"))
                            require(entry.size == size)
                            val output = File(content, file)
                            zip.getInputStream(entry).use {
                                require(copyAndHash(it, output, size, "SHA-256") == shard.getString("sha256"))
                            }
                            open(output).use { db ->
                                db.rawQuery("PRAGMA quick_check", null).use {
                                    require(it.moveToFirst() && it.getString(0) == "ok")
                                }
                                db.rawQuery("PRAGMA foreign_key_check", null).use { require(!it.moveToFirst()) }
                            }
                        }
                    }
                    require(seen.containsAll(SYSTEMS))
                }
                synchronized(installLock) {
                    if (!installed.exists()) check(content.renameTo(installed))
                }
            } finally {
                staging.deleteRecursively()
            }
            Unit
        }

    suspend fun resolveRaw(game: Game): Match =
        withContext(Dispatchers.IO) {
            val extension = game.fileName.substringAfterLast('.').lowercase()
            if (game.systemId !in SYSTEMS || !isInstalled() ||
                (extension != "iso" && !(game.systemId == "gc" && extension == "gcm"))
            ) {
                return@withContext Match.Unknown
            }
            val part = hashPart(Uri.parse(game.fileUri), 1) ?: return@withContext Match.Unknown
            resolve(game.systemId, Representation.ISO, listOf(part))
        }

    suspend fun resolveDocuments(
        system: String,
        uris: List<Uri>,
        decrypted: Boolean = false,
    ): Match =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty() || uris.size > 99 || !isInstalled()) return@withContext Match.Unknown
            if (decrypted) {
                if (system != "ps3" || uris.size != 1) return@withContext Match.Unknown
                val uri = uris.single()
                if (!name(uri).endsWith(".iso", ignoreCase = true)) return@withContext Match.Unknown
                val part = hashPart(uri, 1) ?: return@withContext Match.Unknown
                return@withContext resolve(system, Representation.DECRYPTED_PS3, listOf(part))
            }
            if (system !in TRACK_SYSTEMS) return@withContext Match.Unknown
            val numbered =
                uris.map { uri ->
                    val number =
                        TRACK_NAME.matchEntire(name(uri))?.groupValues?.get(1)?.toIntOrNull()
                            ?: return@withContext Match.Unknown
                    number to uri
                }.sortedBy { it.first }
            if (numbered.withIndex().any { (index, pair) -> pair.first != index + 1 }) {
                return@withContext Match.Unknown
            }
            val parts =
                numbered.map { (number, uri) ->
                    hashPart(uri, number) ?: return@withContext Match.Unknown
                }
            resolve(system, Representation.TRACKS, parts)
        }

    private fun name(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()

    private suspend fun hashPart(
        uri: Uri,
        number: Int,
    ): Part? {
        val input = app.contentResolver.openInputStream(uri) ?: return null
        val digest = MessageDigest.getInstance("SHA-1")
        var length = 0L
        input.use {
            val buffer = ByteArray(256 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = it.read(buffer)
                if (read < 0) break
                length += read
                if (length > MAX_DISC_BYTES) return null
                digest.update(buffer, 0, read)
            }
        }
        return Part(number, length, digest.hex())
    }

    fun resolve(
        system: String,
        representation: Representation,
        parts: List<Part>,
        serial: String? = null,
    ): Match {
        if (system !in SYSTEMS || parts.size > 99) return Match.Unknown
        if (representation == Representation.DECRYPTED_PS3 && system != "ps3") return Match.Unknown
        if (representation != Representation.TRACKS && parts.size > 1) return Match.Unknown
        if (parts.withIndex().any {
                    (index, part) ->
                part.number != index + 1 || part.size <= 0 || !SHA1.matches(part.sha1)
            }
        ) {
            return Match.Unknown
        }
        val shard = File(installed, "$system.sqlite")
        if (!shard.isFile) return Match.Unknown
        val first = parts.firstOrNull()
        return open(shard).use { db ->
            val matches = mutableListOf<SourceDisc>()
            if (first != null) {
                db.rawQuery(
                    """SELECT DISTINCT d.id, d.identity_id, d.title, d.source_status, d.disposition, d.review_hold
                   FROM component c JOIN disc d ON d.id = c.disc_id
                   WHERE c.representation = ? AND c.sha1 = ? AND c.size = ?""",
                    arrayOf(representation.key, first.sha1, first.size.toString()),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        if (representation == Representation.TRACKS &&
                            !sameTracks(db, cursor.getString(0), parts)
                        ) {
                            continue
                        }
                        val hold = cursor.getInt(5) != 0 || cursor.getString(4) == "NON_GAME_METADATA_ONLY"
                        matches += SourceDisc(cursor.getString(1), cursor.getString(2), cursor.getString(3), hold)
                    }
                }
            }
            val serialMatches =
                serial?.trim()?.takeIf { it.isNotEmpty() && it.length <= 64 }?.let { hint ->
                    db.rawQuery(
                        """SELECT DISTINCT d.identity_id, d.title, d.source_status, d.disposition, d.review_hold
                       FROM serial s JOIN disc d ON d.id = s.disc_id
                       WHERE s.normalized = ? COLLATE NOCASE LIMIT 100""",
                        arrayOf(hint),
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                val hold = cursor.getInt(4) != 0 || cursor.getString(3) == "NON_GAME_METADATA_ONLY"
                                add(SourceDisc(cursor.getString(0), cursor.getString(1), cursor.getString(2), hold))
                            }
                        }
                    }
                }.orEmpty()
            val unique = matches.singleOrNull()
            val conflict = serial != null && serialMatches.singleOrNull()?.id != unique?.id
            when {
                unique != null && unique.sourceStatus == "Verified" && !unique.reviewHold && !conflict ->
                    Match.Confirmed(unique)
                matches.isNotEmpty() || serialMatches.isNotEmpty() ->
                    Match.Review((matches + serialMatches).distinctBy { it.id })
                else -> Match.Unknown
            }
        }
    }

    data class Edition(
        val system: String,
        val identityId: String,
        val title: String,
        val alternateTitle: String?,
        val edition: String?,
        val revision: String?,
        val disc: String?,
        val regions: String,
        val languages: String,
        val media: String,
        val sourceStatus: String,
        val reviewHold: Boolean,
        val serials: String?,
    )

    fun routedSystems(): Set<String> = SYSTEMS.toSet()

    /** Bounded metadata-only search, never a local cartridge association or byte identity claim. */
    suspend fun browse(
        query: String,
        system: String?,
        region: String,
        limit: Int,
    ): List<Edition> =
        withContext(Dispatchers.IO) {
            require(query.length <= 160 && region.length <= 16 && limit in 1..241)
            require(system == null || system in SYSTEMS)
            if (!isInstalled() || (query.isBlank() && system == null && region.isBlank())) {
                return@withContext emptyList()
            }
            val term = query.trim()
            val regions = region.trim().lowercase()
            val found = mutableListOf<Edition>()
            for (route in SYSTEMS.sorted().filter { system == null || system == it }) {
                currentCoroutineContext().ensureActive()
                open(File(installed, "$route.sqlite")).use { db ->
                    db.rawQuery(
                        """
                        SELECT d.identity_id, d.title, d.alternate_title, d.edition, d.revision,
                               d.disc_number, d.regions_json, d.languages_json, d.media_code,
                               d.source_status, d.review_hold,
                               (SELECT group_concat(raw_value, ', ') FROM serial WHERE disc_id = d.id)
                        FROM disc d
                        WHERE d.category = 'Games' AND d.disposition <> 'NON_GAME_METADATA_ONLY'
                        AND (? = '' OR instr(lower(d.regions_json), lower(?)) > 0)
                        AND (? = '' OR instr(lower(d.title), lower(?)) > 0
                            OR instr(lower(coalesce(d.alternate_title, '')), lower(?)) > 0
                            OR instr(lower(d.identity_id), lower(?)) > 0
                            OR instr(lower(coalesce(d.edition, '')), lower(?)) > 0
                            OR instr(lower(coalesce(d.revision, '')), lower(?)) > 0
                            OR EXISTS (SELECT 1 FROM serial s WHERE s.disc_id = d.id
                                AND instr(lower(s.normalized), lower(?)) > 0))
                        ORDER BY d.title COLLATE NOCASE, d.identity_id
                        LIMIT ?
                        """.trimIndent(),
                        arrayOf(regions, "\"$regions\"", term, term, term, term, term, term, term, limit.toString()),
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            found +=
                                Edition(
                                    route,
                                    cursor.getString(0),
                                    cursor.getString(1),
                                    cursor.getString(2),
                                    cursor.getString(3),
                                    cursor.getString(4),
                                    cursor.getString(5),
                                    cursor.getString(6),
                                    cursor.getString(7),
                                    cursor.getString(8),
                                    cursor.getString(9),
                                    cursor.getInt(10) != 0,
                                    cursor.getString(11),
                                )
                        }
                    }
                }
            }
            found.sortedWith(
                compareBy<Edition> { it.title.lowercase(java.util.Locale.ROOT) }
                    .thenBy { it.identityId }.thenBy { it.system },
            ).take(limit)
        }

    private fun sameTracks(
        db: SQLiteDatabase,
        disc: String,
        parts: List<Part>,
    ): Boolean =
        db.rawQuery(
            """SELECT component, size, sha1 FROM component
               WHERE disc_id = ? AND representation = ? ORDER BY CAST(component AS INTEGER)""",
            arrayOf(disc, Representation.TRACKS.key),
        ).use { tracks ->
            tracks.count == parts.size &&
                parts.all {
                    tracks.moveToNext() && tracks.getString(0).toIntOrNull() == it.number &&
                        tracks.getLong(1) == it.size && tracks.getString(2) == it.sha1
                }
        }

    private suspend fun copyAndHash(
        input: InputStream,
        target: File,
        bytes: Long,
        algorithm: String,
    ): String {
        val hash = MessageDigest.getInstance(algorithm)
        var length = 0L
        target.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                length += count
                require(length <= bytes)
                hash.update(buffer, 0, count)
                output.write(buffer, 0, count)
            }
        }
        require(length == bytes)
        return hash.hex()
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

    private fun open(path: File) = SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY)

    companion object {
        private const val VERSION = "gem-id-runtime-2026.12.03.1"
        private const val PACKAGE_BYTES = 60_478_317L
        private const val PACKAGE_SHA256 = "11f9944d72a35c1ea33b85f53b7066674c1b1b00d57e87a6052b698c1a87f4a5"
        private const val MAX_DISC_BYTES = 64L * 1024 * 1024 * 1024
        private val TRACK_NAME = Regex(".*track[ _-]*([0-9]{1,2})[^0-9]*[.](bin|raw)", RegexOption.IGNORE_CASE)
        internal val TRACK_SYSTEMS = setOf("dc", "scd", "psx", "ps2")
        private val SHA1 = Regex("[0-9a-f]{40}")
        private val SYSTEMS = setOf("dc", "gc", "scd", "ps2", "ps3", "psp", "psx", "wii", "wiiu", "xbox", "xbox360")
        private val installLock = Any()
    }
}
