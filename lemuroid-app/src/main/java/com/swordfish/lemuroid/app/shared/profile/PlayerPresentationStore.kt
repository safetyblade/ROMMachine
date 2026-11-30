package com.swordfish.lemuroid.app.shared.profile

import android.util.AtomicFile
import com.swordfish.lemuroid.app.mobile.feature.shelf.decode
import com.swordfish.lemuroid.app.mobile.feature.shelf.encode
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/**
 * Staging store. Not mounted in production. Future callers must hold authenticated session
 * authority and migration fences. Never writes legacy presentation, ROM or save files.
 */
internal class PlayerPresentationStore(private val root: File) {
    fun read(playerId: String): PlayerPresentation? =
        locked(playerId) { file -> readLocked(file, playerId) }

    fun create(
        playerId: String,
        initial: PlayerPresentation,
    ): PlayerPresentation =
        locked(playerId) { file ->
            check(readLocked(file, playerId) == null) { "Player presentation already exists" }
            require(initial.playerId == playerId && initial.revision == 0L)
            writeLocked(file, initial)
            initial
        }

    fun update(
        playerId: String,
        expectedRevision: Long,
        transform: (PlayerPresentation) -> PlayerPresentation,
    ): PlayerPresentation =
        locked(playerId) { file ->
            val current = checkNotNull(readLocked(file, playerId)) { "Player presentation missing" }
            check(current.revision == expectedRevision) { "Player presentation changed" }
            val candidate = transform(current)
            require(candidate.playerId == playerId && candidate.revision == expectedRevision)
            check(expectedRevision < Long.MAX_VALUE)
            val next = candidate.copy(revision = expectedRevision + 1).validate()
            writeLocked(file, next)
            next
        }

    private fun readLocked(
        file: File,
        playerId: String,
    ): PlayerPresentation? {
        if (!file.exists() && !File(file.path + ".bak").exists()) return null
        val bytes =
            AtomicFile(file).openRead().use { stream ->
                val content = stream.readBytesLimited()
                require(content.size <= MAX_BYTES) { "Player presentation exceeds size limit" }
                content
            }
        val json = JSONObject(bytes.toString(Charsets.UTF_8))
        require(json.getInt("version") == 1 && json.getString("playerId") == playerId)
        val history = json.getJSONObject("history")
        return PlayerPresentation(
            playerId = playerId,
            revision = json.getLong("revision"),
            shelf = decode(json.getString("shelf")),
            favourites = ids(json.getJSONArray("favourites")),
            hidden = ids(json.getJSONArray("hidden")),
            history = history.keys().asSequence().associateWith { history.getLong(it) },
        ).validate()
    }

    private fun java.io.InputStream.readBytesLimited(): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_BYTES) { "Player presentation exceeds size limit" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun ids(array: JSONArray): Set<String> =
        (0 until array.length()).map { array.getString(it) }.toSet()

    private fun writeLocked(
        file: File,
        state: PlayerPresentation,
    ) {
        state.validate()
        val json =
            JSONObject().apply {
                put("version", 1)
                put("playerId", state.playerId)
                put("revision", state.revision)
                put("shelf", encode(state.shelf))
                put("favourites", JSONArray(state.favourites.sorted()))
                put("hidden", JSONArray(state.hidden.sorted()))
                put("history", JSONObject(state.history))
            }
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES)
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (failure: Throwable) {
            atomic.failWrite(stream)
            throw failure
        }
    }

    private fun <T> locked(
        playerId: String,
        action: (File) -> T,
    ): T {
        require(PlayerPresentation.isCanonicalId(playerId))
        val directory = File(root, "cartdeck/player-presentation-v1/$playerId")
        check(directory.mkdirs() || directory.isDirectory)
        // Serialize this JVM and hold an OS lock across read/compare/commit.
        synchronized(processLock) {
            RandomAccessFile(File(directory, "presentation.lock"), "rw").use { handle ->
                handle.channel.lock().use {
                    return action(File(directory, "presentation.json"))
                }
            }
        }
    }

    companion object {
        private const val MAX_BYTES = 16 * 1024 * 1024
        private val processLock = Any()

        /** No automatic copy or fallback from another profile. */
        fun newPlayer(player: PlayerProfile): PlayerPresentation {
            require(!player.archived && player.profileId != PlayerProfile.LEGACY_OWNER_ID)
            PlayerProfile.Role.valueOf(player.role)
            return PlayerPresentation(player.profileId).validate()
        }
    }
}
