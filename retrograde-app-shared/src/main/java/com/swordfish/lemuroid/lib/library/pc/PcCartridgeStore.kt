package com.swordfish.lemuroid.lib.library.pc

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Explicit local PC imports only. An immutable DOSZ holds optical media; the core
 * receives it through the normal DOS launcher. Guest and save paths are separate.
 */
class PcCartridgeStore(
    private val filesRoot: File,
) {
    private val root = File(filesRoot, "pc-cartridges-v1")

    data class Entry(
        val id: UUID,
        val title: String,
        val content: File,
    )

    private data class Disc(
        val file: File,
        val crc: Long,
    )

    fun entries(): List<Entry> {
        if (!root.exists()) return emptyList()
        return checkNotNull(root.listFiles())
            .filter { runCatching { UUID.fromString(it.name) }.isSuccess }
            .map { checkNotNull(readEntry(it)) { "Managed PC cartridge is incomplete" } }
    }

    fun resolve(content: File): Entry? {
        val parent = content.parentFile ?: return null
        if (parent.parentFile?.canonicalFile != root.canonicalFile) return null
        val entry = checkNotNull(readEntry(parent)) { "Managed PC cartridge is incomplete" }
        check(entry.content.canonicalFile == content.canonicalFile) { "Unexpected PC cartridge content" }
        return entry
    }

    /**
     * A quarantined entry. [verified] is true only when the entry passes the same
     * canonical-path, symlink and content checks that restore and purge require;
     * unverified records are listed so they are visible, never silently dropped,
     * but they cannot be restored or purged until they verify.
     */
    data class RemovedMedia(
        val id: UUID,
        val title: String,
        val verified: Boolean = true,
    )

    // Same-filesystem quarantine; the scanner ignores this non-UUID directory.
    // The entire owned source family moves atomically; no workspace is touched.
    private fun recoveryRoot(): File {
        check(root.isDirectory || root.mkdirs())
        val recovery = File(root, ".recently-deleted")
        check(recovery.isDirectory || recovery.mkdir())
        check(
            !java.nio.file.Files
                .isSymbolicLink(recovery.toPath()),
        )
        check(recovery.canonicalFile == File(root.canonicalFile, recovery.name))
        return recovery
    }

    @Synchronized
    fun removeMedia(entry: Entry) {
        check(resolve(entry.content) == entry)
        val directory = entry.content.parentFile
        check(
            !java.nio.file.Files
                .isSymbolicLink(directory.toPath()),
        )
        val destination = File(recoveryRoot(), entry.id.toString())
        check(
            !destination.exists() &&
                !java.nio.file.Files
                    .isSymbolicLink(destination.toPath()),
        )
        java.nio.file.Files
            .move(directory.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    fun removedMedia(): List<RemovedMedia> {
        val recovery = File(root, ".recently-deleted")
        if (!recovery.exists()) return emptyList()
        return checkNotNull(recoveryRoot().listFiles())
            .mapNotNull { directory ->
                val id = runCatching { UUID.fromString(directory.name) }.getOrNull() ?: return@mapNotNull null
                // One corrupt record must not hide the rest: a directory that fails
                // verification is reported as unverified instead of aborting the list.
                runCatching { verifiedRemovedMedia(directory, id) }.getOrElse {
                    RemovedMedia(id, unverifiedTitle(directory, id), verified = false)
                }
            }.sortedBy { it.title }
    }

    // A quarantined entry is owned by this store only when it is a real directory
    // directly under the recovery root (canonical path, no symlink), named by its
    // UUID, holding a canonical title file and its canonical DOSZ archive.
    private fun verifiedRemovedMedia(
        directory: File,
        id: UUID,
    ): RemovedMedia {
        val recovery = File(root.canonicalFile, ".recently-deleted")
        check(
            directory.isDirectory &&
                !java.nio.file.Files
                    .isSymbolicLink(directory.toPath()),
        )
        check(directory.canonicalFile == File(recovery.canonicalFile, id.toString()))
        val title = File(directory, "title.txt")
        check(title.isFile && title.canonicalFile == File(directory.canonicalFile, title.name))
        check(title.length() in 1..512)
        val archive = File(directory, "$id.dosz")
        check(archive.isFile && archive.canonicalFile == File(directory.canonicalFile, archive.name))
        val text = title.readText(Charsets.UTF_8)
        check(text.isNotBlank() && text.length <= 120 && text.none { it.isISOControl() })
        return RemovedMedia(id, text, verified = true)
    }

    // Best-effort label for an unverified record; nothing is read through a path
    // that fails the canonical checks, so an unverified record stays a label only.
    private fun unverifiedTitle(
        directory: File,
        id: UUID,
    ): String {
        val recovery = File(root.canonicalFile, ".recently-deleted")
        if (directory.canonicalFile != File(recovery.canonicalFile, id.toString())) return "Untitled"
        val title = File(directory, "title.txt")
        if (!title.isFile || title.canonicalFile != File(directory.canonicalFile, title.name)) return "Untitled"
        if (title.length() !in 1..512) return "Untitled"
        val text = runCatching { title.readText(Charsets.UTF_8) }.getOrNull() ?: return "Untitled"
        return text.takeIf { it.isNotBlank() && it.length <= 120 && it.none { char -> char.isISOControl() } }
            ?: "Untitled"
    }

    @Synchronized
    fun restoreMedia(id: UUID) {
        val recovery = recoveryRoot()
        val directory = File(recovery, id.toString())
        val destination = File(root, id.toString())
        check(directory.isDirectory && directory.canonicalFile == File(recovery.canonicalFile, id.toString()))
        check(
            !destination.exists() &&
                !java.nio.file.Files
                    .isSymbolicLink(destination.toPath()),
        )
        val archive = File(directory, "$id.dosz")
        check(archive.isFile && archive.canonicalFile == File(directory.canonicalFile, archive.name))
        check(removedMedia().any { it.id == id && it.verified })
        java.nio.file.Files
            .move(directory.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    /**
     * Permanently deletes one verified quarantined entry, media archive included.
     * This follows the remove/restore boundary: only the quarantined cartridge
     * directory under .recently-deleted is deleted. The entry's PcWorkspace —
     * installed environment, guest disks and saves, which live outside the
     * cartridge store — is deliberately not touched.
     */
    @Synchronized
    fun purgeMedia(id: UUID) {
        val recovery = recoveryRoot()
        val directory = File(recovery, id.toString())
        check(
            directory.isDirectory &&
                !java.nio.file.Files
                    .isSymbolicLink(directory.toPath()),
        )
        check(directory.canonicalFile == File(recovery.canonicalFile, id.toString()))
        // Ownership: the id must resolve to a verified quarantined entry, exactly
        // as restore requires, and nothing inside it may be a symlink, so the
        // recursive delete can only ever reach files this store quarantined.
        check(removedMedia().any { it.id == id && it.verified })
        check(
            directory.walkTopDown().none {
                java.nio.file.Files
                    .isSymbolicLink(it.toPath())
            },
        )
        check(directory.deleteRecursively())
        check(!directory.exists())
    }

    fun workspace(entry: Entry): PcWorkspace = PcWorkspace(filesRoot, LOCAL_PLAYER, entry.id)

    fun workspace(
        entry: Entry,
        profile: UUID,
    ): PcWorkspace = PcWorkspace(filesRoot, profile, entry.id)

    fun launchRecipe(entry: Entry): PcWindowsLaunchRecipe? {
        val file = File(entry.content.parentFile, "launch-exe.txt")
        if (!file.exists()) return null
        check(file.canonicalFile == File(entry.content.parentFile.canonicalFile, file.name))
        check(file.length() in 1..240)
        return PcWindowsLaunchRecipe(file.readText(Charsets.US_ASCII))
    }

    /** Explicit recipe update does not modify the immutable optical archive or any guest disk. */
    @Synchronized
    fun setLaunchRecipe(
        entry: Entry,
        recipe: PcWindowsLaunchRecipe,
    ) {
        check(resolve(entry.content)?.id == entry.id)
        val directory = entry.content.parentFile
        val target = File(directory, "launch-exe.txt")
        val temporary = File.createTempFile(".launch-", ".tmp", directory)
        try {
            temporary.outputStream().use {
                it.write(recipe.executable.toByteArray(Charsets.US_ASCII))
                it.fd.sync()
            }
            java.nio.file.Files.move(
                temporary.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            temporary.delete()
        }
    }

    /**
     * The caller selects and opens streams read-only, and owns them. Nothing is
     * published to the library until the whole archive has been validated and synced.
     */
    fun importIso(
        title: String,
        game: InputStream,
        windows: InputStream? = null,
        launchRecipe: PcWindowsLaunchRecipe? = null,
        checkCancellation: () -> Unit = {},
    ): Entry {
        val cleanTitle = title.trim().take(120)
        require(cleanTitle.isNotEmpty() && cleanTitle.none { it.isISOControl() })
        check(root.isDirectory || root.mkdirs())
        val id = UUID.randomUUID()
        val stage = File(root, ".$id.import")
        check(stage.mkdir())
        try {
            val gameDisc = copyIso(stage, "01-game.iso", game, checkCancellation)
            val osDisc = windows?.let { copyIso(stage, "00-windows.iso", it, checkCancellation) }
            val discs = listOfNotNull(osDisc, gameDisc)
            val totalSize = discs.sumOf { it.file.length() }
            require(totalSize <= MAX_ISO) { "Combined PC media exceeds the current 2 GiB limit" }
            check(stage.usableSpace > totalSize + RESERVE) { "Not enough storage for PC cartridge" }
            val archive = File(stage, "$id.dosz")
            archive.outputStream().use { output ->
                ZipOutputStream(output).use { zip ->
                    for (disc in discs) {
                        val entry =
                            ZipEntry(disc.file.name).apply {
                                method = ZipEntry.STORED
                                size = disc.file.length()
                                compressedSize = size
                                crc = disc.crc
                            }
                        zip.putNextEntry(entry)
                        disc.file.inputStream().use { copyBounded(it, zip, checkCancellation) }
                        zip.closeEntry()
                    }
                    if (launchRecipe != null) {
                        zip.putNextEntry(ZipEntry("CARTPLAY.LNK"))
                        zip.write(launchRecipe.startupShortcut())
                        zip.closeEntry()
                    }
                    zip.finish()
                    zip.flush()
                    output.fd.sync()
                }
            }
            discs.forEach { check(it.file.delete()) }
            File(stage, "title.txt").outputStream().use {
                it.write(cleanTitle.toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            if (launchRecipe != null) {
                File(stage, "launch-exe.txt").outputStream().use {
                    it.write(launchRecipe.executable.toByteArray(Charsets.US_ASCII))
                    it.fd.sync()
                }
            }
            check(archive.setReadOnly())
            checkCancellation()
            val destination = File(root, id.toString())
            check(!destination.exists() && stage.renameTo(destination))
            return checkNotNull(readEntry(destination))
        } finally {
            if (stage.exists()) stage.deleteRecursively()
        }
    }

    private fun copyIso(
        stage: File,
        name: String,
        source: InputStream,
        checkCancellation: () -> Unit,
    ): Disc {
        val target = File(stage, name)
        val crc = CRC32()
        target.outputStream().use { output ->
            copyBounded(source, output, checkCancellation) { bytes, count ->
                check(stage.usableSpace > RESERVE) { "Not enough storage for PC media" }
                crc.update(bytes, 0, count)
            }
            output.fd.sync()
        }
        require(PcMediaInspector.inspect(target) == PcMediaInspector.Kind.ISO9660) { "Not a supported ISO image" }
        return Disc(target, crc.value)
    }

    private fun copyBounded(
        input: InputStream,
        output: OutputStream,
        checkCancellation: () -> Unit,
        onChunk: (ByteArray, Int) -> Unit = { _, _ -> },
    ) {
        val buffer = ByteArray(128 * 1024)
        var total = 0L
        while (true) {
            checkCancellation()
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count
            require(total <= MAX_ISO) { "PC ISO exceeds the current 2 GiB import limit" }
            onChunk(buffer, count)
            output.write(buffer, 0, count)
        }
    }

    private fun readEntry(directory: File): Entry? {
        val id = runCatching { UUID.fromString(directory.name) }.getOrNull() ?: return null
        if (directory.canonicalFile != File(root.canonicalFile, id.toString())) return null
        val archive = File(directory, "$id.dosz")
        val titleFile = File(directory, "title.txt")
        if (!archive.isFile || !titleFile.isFile || titleFile.length() !in 1..512) return null
        if (archive.canonicalFile != File(directory.canonicalFile, archive.name) ||
            titleFile.canonicalFile != File(directory.canonicalFile, titleFile.name)
        ) {
            return null
        }
        val title = titleFile.readText(Charsets.UTF_8)
        if (title.isBlank() || title.length > 120 || title.any { it.isISOControl() }) return null
        return Entry(id, title, archive)
    }

    companion object {
        // Current app has no shared player-profile service. Keep the single local
        // player explicit; a future profile service must supply authenticated IDs.
        private val LOCAL_PLAYER = UUID.fromString("00000000-0000-4000-8000-000000000001")
        private const val MAX_ISO = 2L * 1024 * 1024 * 1024
        private const val RESERVE = 512L * 1024 * 1024
    }
}
