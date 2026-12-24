package com.swordfish.lemuroid.lib.storage.local

import com.swordfish.lemuroid.lib.library.DiscReferences
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** Stages the reachable descriptor graph, preserving its exact references and all source bytes. */
object DiscFamilyStager {
    data class Source(
        val size: Long,
        val modifiedAt: Long,
        val sourceBytes: Long = size,
        val open: () -> InputStream,
    )

    fun stage(
        primary: String,
        sources: Map<String, Source>,
        directory: File,
    ): List<File> {
        val planned = linkedMapOf<String, Pair<String, Source>>()
        val active = mutableSetOf<String>()

        fun visit(
            requested: String,
            depth: Int,
        ) {
            checkStagingActive()
            if (depth > 2 || planned.size >= 512) {
                throw IOException(
                    "Disc family exceeds the supported flat playlist limits",
                )
            }
            val actual =
                DiscReferences.resolve(requested, sources.keys)
                    ?: throw IOException("Missing/ambiguous companion: $requested. Restore files and refresh.")
            if (requested in planned) return
            if (!active.add(actual)) throw IOException("Cyclic disc descriptor; restore the original playlist")
            if (planned.keys.any { it.equals(requested, true) && planned[it]?.first != actual }) {
                throw IOException("Conflicting disc companion names; use separate disc folders")
            }
            val source = sources.getValue(actual)
            val extension = requested.substringAfterLast('.', "").lowercase(java.util.Locale.US)
            if (extension in setOf("gdi", "cue", "m3u")) {
                val text =
                    source.open().use { input ->
                        val bytes = ByteArray(65537)
                        var count = 0
                        while (count < bytes.size) {
                            val read = input.read(bytes, count, bytes.size - count)
                            if (read <= 0) break
                            count += read
                        }
                        if (count > 65536) throw IOException("Disc descriptor is too large")
                        String(bytes, 0, count, Charsets.UTF_8)
                    }
                val references =
                    DiscReferences.parse(requested, text)
                        ?: throw IOException("Malformed disc descriptor; restore the original GDI/CUE/M3U and tracks")
                references.forEach { visit(it, depth + 1) }
            }
            active.remove(actual)
            planned[requested] = actual to source
        }
        visit(primary, 0)
        // Build the complete family beside the live cache, then publish it with one directory
        // rename. A failed track copy must never replace a previously usable disc set.
        val parent = directory.parentFile ?: throw IOException("Disc cache has no parent directory")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Could not create disc cache parent")
        val stagingDirectory = File(parent, ".${directory.name}.pending-${UUID.randomUUID()}")
        val backupDirectory = File(parent, ".${directory.name}.backup-${UUID.randomUUID()}")
        if (!stagingDirectory.mkdirs()) throw IOException("Could not create temporary disc cache")

        var backedUp = false
        try {
            // Dependencies finish first. Never hand an incomplete primary to Flycast.
            planned.forEach { (name, entry) ->
                CachedRomStager.stage(
                    File(stagingDirectory, name),
                    entry.second.size,
                    entry.second.modifiedAt,
                    sourceBytes = entry.second.sourceBytes,
                    openSource = entry.second.open,
                )
            }

            checkStagingActive()
            if (directory.exists()) {
                if (!directory.renameTo(backupDirectory)) {
                    throw IOException("Could not protect the previous disc cache")
                }
                backedUp = true
            }
            if (!stagingDirectory.renameTo(directory)) {
                throw IOException("Could not publish the complete disc cache")
            }
            if (backedUp) backupDirectory.deleteRecursively()
            return listOf(File(directory, primary)) +
                planned.keys.filter { it != primary }.map { File(directory, it) }
        } catch (error: Throwable) {
            stagingDirectory.deleteRecursively()
            if (backedUp && !directory.exists() && backupDirectory.exists()) {
                if (!backupDirectory.renameTo(directory)) {
                    error.addSuppressed(IOException("Could not restore the previous disc cache"))
                }
            }
            throw error
        } finally {
            if (stagingDirectory.exists()) stagingDirectory.deleteRecursively()
            if (backupDirectory.exists() && directory.exists()) backupDirectory.deleteRecursively()
        }
    }
}
