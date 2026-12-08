package com.swordfish.lemuroid.app.shared.profile

import android.content.Context
import android.util.AtomicFile
import java.io.File

/**
 * Persistent per-Junior-profile approved cartridge allowlist (Stage 3B.02 / 3C.03).
 *
 * Default-denies when no allowlist entry exists (PREP-08 rule). Mutations are
 * restricted to verified Manager sessions by callers; records are written atomically
 * so an interrupted write never corrupts existing approvals.
 */
internal class JuniorAllowlistStore(
    private val file: File,
) {
    fun readAll(): Map<String, Set<String>> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val text = AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val result = linkedMapOf<String, MutableSet<String>>()
            text.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val sep = line.indexOf('|')
                if (sep <= 0 || sep >= line.lastIndex) return@forEach
                val profileId = line.substring(0, sep).trim()
                val cartridgeId = line.substring(sep + 1).trim()
                if (profileId.isNotEmpty() && cartridgeId.isNotEmpty()) {
                    result.getOrPut(profileId) { linkedSetOf() }.add(cartridgeId)
                }
            }
            result.mapValues { it.value.toSet() }
        }.getOrDefault(emptyMap())
    }

    fun approvedFor(profileId: String): Set<String> = readAll()[profileId].orEmpty()

    fun setApproved(
        profileId: String,
        cartridgeId: String,
        approved: Boolean,
    ): Set<String> {
        require(profileId.isNotBlank() && '|' !in profileId && '\n' !in profileId)
        require(cartridgeId.isNotBlank() && '|' !in cartridgeId && '\n' !in cartridgeId)
        val current = readAll().mapValues { it.value.toMutableSet() }.toMutableMap()
        val set = current.getOrPut(profileId) { linkedSetOf() }
        if (approved) set.add(cartridgeId) else set.remove(cartridgeId)
        if (set.isEmpty()) current.remove(profileId)
        writeAll(current.mapValues { it.value.toSet() })
        return current[profileId]?.toSet().orEmpty()
    }

    fun setApprovedMany(
        profileId: String,
        cartridgeIds: Collection<String>,
        approved: Boolean,
    ): Set<String> {
        require(profileId.isNotBlank() && '|' !in profileId && '\n' !in profileId)
        val valid = cartridgeIds.filter { it.isNotBlank() && '|' !in it && '\n' !in it }
        val current = readAll().mapValues { it.value.toMutableSet() }.toMutableMap()
        val set = current.getOrPut(profileId) { linkedSetOf() }
        if (approved) set.addAll(valid) else set.removeAll(valid.toSet())
        if (set.isEmpty()) current.remove(profileId)
        writeAll(current.mapValues { it.value.toSet() })
        return current[profileId]?.toSet().orEmpty()
    }

    fun clearFor(profileId: String): Set<String> {
        require(profileId.isNotBlank() && '|' !in profileId && '\n' !in profileId)
        val current = readAll().toMutableMap()
        current.remove(profileId)
        writeAll(current)
        return emptySet()
    }

    private fun writeAll(allowlists: Map<String, Set<String>>) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) {
            check(parent.mkdirs() || parent.isDirectory) { "Cannot create Junior allowlist directory" }
        }
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            val content =
                buildString {
                    appendLine("# CARTDECK Junior Allowlist v1")
                    allowlists.toSortedMap().forEach { (profileId, cartridges) ->
                        cartridges.sorted().forEach { cartridgeId ->
                            append(profileId)
                            append('|')
                            appendLine(cartridgeId)
                        }
                    }
                }
            stream.write(content.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
    }

    companion object {
        fun open(context: Context): JuniorAllowlistStore =
            JuniorAllowlistStore(File(context.applicationContext.filesDir, "cartdeck/junior-allowlist.txt"))
    }
}
