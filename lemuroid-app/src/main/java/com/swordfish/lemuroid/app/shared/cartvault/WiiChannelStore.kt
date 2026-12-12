package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.security.MessageDigest
import java.util.Properties

/** Native ES operations run against a cloned NAND; only a verified clone can become live. */
internal class WiiChannelStore(context: Context) {
    private val user = File(DirectoriesManager(context).getSavesDirectory().canonicalFile, "native/wii/User")
    private val live = File(user, "Wii")
    private val root = File(user, ".cartdeck-wad")
    private val pending = File(root, "pending")
    private val journal = AtomicFile(File(pending, "transaction.properties"))

    data class Channel(val title: String, val version: Int, val installed: Boolean)

    private fun channel(id: String): File {
        require(id.matches(Regex("00010001[0-9a-f]{8}")))
        return File(root, "channels/$id").also { require(it == it.canonicalFile) }
    }

    private fun hashes(directory: File): Map<String, String> {
        require(directory == directory.canonicalFile)
        if (!directory.exists()) return emptyMap()
        require(directory.isDirectory)
        val result = sortedMapOf<String, String>()
        var visited = 0
        var bytes = 0L

        fun walk(
            node: File,
            depth: Int,
        ) {
            require(++visited <= 50000 && depth <= 32 && node == node.canonicalFile)
            if (node.isDirectory) {
                requireNotNull(node.listFiles()).forEach { walk(it, depth + 1) }
            } else {
                require(node.isFile && node.length() <= LIMIT - bytes)
                bytes += node.length()
                result[node.relativeTo(directory).invariantSeparatorsPath] = ModFiles.sha256(node)
            }
        }
        walk(directory, 0)
        return result
    }

    private fun fingerprint(entries: Map<String, String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        entries.toSortedMap().forEach { (name, hash) ->
            digest.update(name.encodeToByteArray())
            digest.update(0.toByte())
            digest.update(hash.encodeToByteArray())
            digest.update(0.toByte())
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun titleMetadata(
        nand: File,
        id: String,
    ): NintendoInstallEvidence.Title? {
        val file = File(nand, "title/00010001/${id.takeLast(8)}/content/title.tmd")
        if (file != file.canonicalFile || !file.isFile || file.length() !in 1L..1048576L) return null
        return NintendoInstallEvidence.tmd(file.readBytes(), NintendoInstallEvidence.Format.WAD)
            ?.takeIf { it.id == id }
    }

    private fun contentPresent(
        nand: File,
        id: String,
    ): Boolean =
        File(nand, "title/00010001/${id.takeLast(8)}/content").listFiles().orEmpty().any {
            it.isFile && it.extension == "app"
        }

    fun channels(): List<Channel> {
        require(root == root.canonicalFile)
        return File(root, "channels").listFiles().orEmpty().mapNotNull { directory ->
            runCatching {
                val id = directory.name
                require(directory == channel(id))
                val wad = File(directory, "original.wad")
                val recorded = File(directory, "sha256").readText()
                require(wad.isFile && recorded.matches(Regex("[0-9a-f]{64}")))
                val title =
                    wad.inputStream().use {
                        checkNotNull(NintendoInstallEvidence.inspect(it.channel, NintendoInstallEvidence.Format.WAD))
                    }
                require(title.id == id)
                Channel(id, title.version, contentPresent(live, id))
            }.getOrNull()
        }
    }

    fun needsRecovery(): Boolean = pending.exists()

    /** Recovery only completes a recorded forward activation, or discards an uncommitted clone. */
    fun recover() {
        if (!pending.exists()) return
        require(pending == pending.canonicalFile)
        val old = File(pending, "previous")
        val next = File(pending, "User/Wii")
        if (!journal.baseFile.exists() && !File(journal.baseFile.path + ".bak").exists()) {
            require(!old.exists()) { "Unrecorded NAND backup; manual recovery required" }
            check(pending.deleteRecursively())
            return
        }
        val p = Properties().also { props -> journal.openRead().use(props::load) }
        val before = p.getProperty("before")
        val after = p.getProperty("after")
        require(before.matches(SHA) && after.matches(SHA))
        if (old.exists()) require(fingerprint(hashes(old)) == before)
        if (next.exists()) {
            require(fingerprint(hashes(next)) == after)
            if (live.exists()) {
                require(!old.exists() && fingerprint(hashes(live)) == before)
                check(live.renameTo(old))
            } else {
                require(old.exists() || before == fingerprint(emptyMap()))
            }
            check(next.renameTo(live))
        }
        require(live.isDirectory && fingerprint(hashes(live)) == after)
        // Keep the complete prior NAND checkpoint. Never replay it after guest progress.
        val retained = File(root, "retained-${java.util.UUID.randomUUID()}")
        check(pending.renameTo(retained)) { "NAND active; retain recovery record until archive can be sealed" }
    }

    private fun change(
        id: String,
        version: Int,
        wad: File,
        remove: Boolean,
        native: (File, File, Long, Boolean) -> Boolean,
    ) {
        check(!needsRecovery()) { "Recover the interrupted Wii channel operation first" }
        require(root == root.canonicalFile && live == live.canonicalFile)
        check(live.isDirectory) { "Initialise the Wii NAND by running a Wii game first" }
        check(root.isDirectory || root.mkdirs())
        check(pending.mkdir())
        try {
            val before = hashes(live)
            val clone = File(pending, "User/Wii")
            check(clone.mkdirs())
            if (live.exists()) check(live.copyRecursively(clone, overwrite = false))
            require(hashes(clone) == before)
            val titleBefore = titleMetadata(live, id)
            if (remove) {
                require(titleBefore?.version == version && contentPresent(live, id))
            } else {
                require(!contentPresent(live, id)) { "Archive the installed channel before reinstalling" }
            }
            check(native(clone.parentFile!!, wad, id.toLong(16), remove)) { "Dolphin native operation refused" }
            val after = hashes(clone)
            val titlePrefix = "title/00010001/${id.takeLast(8)}/content/"
            val ticket = "ticket/00010001/${id.takeLast(8)}.tik"

            fun allowed(path: String): Boolean =
                path.startsWith(titlePrefix) || path == ticket ||
                    path.startsWith("shared1/") || path == "sys/uid.sys" || path == "sys/space.sys"
            val changes = (before.keys + after.keys).filter { before[it] != after[it] }
            require(changes.all(::allowed)) { "Native operation changed protected NAND files" }
            // Shared files are never deleted or replaced; existing tickets remain untouched on removal.
            require(
                before.filterKeys { it.startsWith("shared1/") && it != "shared1/content.map" }
                    .all { (name, hash) -> after[name] == hash },
            )
            for (relative in listOf("shared1/content.map", "sys/uid.sys")) {
                if (relative in before && before[relative] != after[relative]) {
                    val prior = File(live, relative)
                    val updated = File(clone, relative)
                    require(prior.length() <= 1048576L && updated.length() in prior.length()..1048576L)
                    val prefix = ByteArray(prior.length().toInt())
                    java.io.DataInputStream(updated.inputStream()).use { it.readFully(prefix) }
                    require(prefix.contentEquals(prior.readBytes())) { "Native operation rewrote shared identity data" }
                }
            }
            if (remove) {
                require(!contentPresent(clone, id))
                require(before[ticket] == after[ticket])
            } else {
                require(titleMetadata(clone, id)?.version == version && contentPresent(clone, id))
            }
            require(hashes(live) == before)
            val p =
                Properties().apply {
                    setProperty("before", fingerprint(before))
                    setProperty("after", fingerprint(after))
                }
            val output = journal.startWrite()
            try {
                p.store(output, "Verified Wii NAND activation")
                journal.finishWrite(output)
            } catch (failure: Throwable) {
                journal.failWrite(output)
                throw failure
            }
            recover()
        } catch (failure: Throwable) {
            // Do not erase a recorded activation or displaced NAND on failure.
            if (!journal.baseFile.exists() && !File(journal.baseFile.path + ".bak").exists() &&
                !File(pending, "previous").exists()
            ) {
                pending.deleteRecursively()
            }
            throw failure
        }
    }

    fun import(
        context: Context,
        source: Uri,
        expected: NintendoInstallEvidence.Title,
        native: (File, File, Long, Boolean) -> Boolean,
    ) {
        require(expected.format == NintendoInstallEvidence.Format.WAD)
        check(!needsRecovery())
        val directory = channel(expected.id)
        require(!directory.exists()) { "A managed original already exists; use restore or archive" }
        check(directory.mkdirs())
        val wad = File(directory, "original.wad")
        try {
            requireNotNull(context.contentResolver.openInputStream(source)).use {
                ModFiles.copyBounded(it, wad, 2L * 1024 * 1024 * 1024)
            }
            val actual =
                wad.inputStream().use {
                    NintendoInstallEvidence.inspect(it.channel, NintendoInstallEvidence.Format.WAD)
                }
            require(actual == expected)
            File(directory, "sha256").writeText(ModFiles.sha256(wad))
            change(expected.id, expected.version, wad, false, native)
        } catch (failure: Throwable) {
            // Preserve a verified original for recovery; incomplete input can be removed.
            if (!File(directory, "sha256").isFile) directory.deleteRecursively()
            throw failure
        }
    }

    fun setInstalled(
        id: String,
        installed: Boolean,
        native: (File, File, Long, Boolean) -> Boolean,
    ) {
        val channel = channels().single { it.title == id }
        require(channel.installed != installed)
        val directory = channel(id)
        val wad = File(directory, "original.wad")
        require(ModFiles.sha256(wad) == File(directory, "sha256").readText())
        change(id, channel.version, wad, !installed, native)
    }

    private companion object {
        val SHA = Regex("[0-9a-f]{64}")
        const val LIMIT = 32L * 1024 * 1024 * 1024
    }
}
