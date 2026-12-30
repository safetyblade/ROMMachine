package com.swordfish.lemuroid.lib.storage.local

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.StorageFile
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/**
 * Bounded ZIP/7z reader. ZIP uses libarchive when available and retains a ZipFile fallback;
 * 7z requires the pinned libarchive Android binding.
 */
object ArchiveReader {
    class Failure(val stage: String, cause: Throwable) : IOException(stage, cause)

    private inline fun <T> operation(
        stage: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (e: Failure) {
            throw e
        } catch (e: IOException) {
            val reason =
                when {
                    e.message?.contains("CRC", true) == true -> "checksum failure"
                    e.message?.contains("unsupported", true) == true -> "unsupported compression or structure"
                    e.message?.contains("seek", true) == true -> "archive seek"
                    else -> stage
                }
            throw Failure(reason, e)
        }

    fun inspect(file: File): List<Member> {
        require(file.isFile && file.length() in 1..MAX_ARCHIVE_BYTES)
        val base = BaseStorageFile(file.name, file.length(), Uri.fromFile(file))
        val members =
            try {
                scanWithLibarchive(file, file.extension, base, emptySet(), { _, _ -> null }, true)
            } catch (error: LinkageError) {
                if (file.extension != ZIP) throw Failure("7z decoder unavailable", error)
                scanZipFallback(file, base, emptySet(), { _, _ -> null }, true)
            }
        if (members.distinctBy { it.name.lowercase() }.size != members.size) throw IOException("Duplicate member names")
        return members
    }

    data class Member(
        val name: String,
        val size: Long,
        val parsedStorageFile: StorageFile?,
    )

    data class SourceMetadata(
        val size: Long,
        val modifiedAt: Long,
    )

    private data class Session(
        val archive: Long,
        val descriptor: ParcelFileDescriptor,
    ) {
        fun close() {
            runCatching { Archive.readClose(archive) }
            runCatching { Archive.free(archive) }
            runCatching { descriptor.close() }
        }
    }

    private const val ZIP = "zip"
    private const val SEVEN_ZIP = "7z"
    private const val MAX_ARCHIVE_BYTES = 32L * 1024L * 1024L * 1024L
    private const val MAX_MEMBER_BYTES = 16L * 1024L * 1024L * 1024L
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 64L * 1024L * 1024L * 1024L
    private const val MAX_ENTRIES = 2048
    private const val ARCHIVE_SOURCE_CACHE_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L
    private val sourceCacheLock = Any()
    private const val BUFFER_SIZE = 64 * 1024
    private val memberSizeCache = ConcurrentHashMap<String, Long>()

    fun isArchiveName(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in setOf(ZIP, SEVEN_ZIP)

    fun isArchiveUri(uri: Uri): Boolean {
        val source = ArchiveEntryUri.source(uri)
        return isArchiveName(Uri.decode(source.lastPathSegment.orEmpty()))
    }

    // The SAF document ID can be opaque. Discovery already uses DISPLAY_NAME.
    // Re-resolve it for legacy single-member URIs and after the size cache is evicted.
    private fun sourceName(
        context: Context,
        source: Uri,
    ): String {
        val segment = source.lastPathSegment.orEmpty()
        if (source.scheme != "content" || isArchiveName(segment)) return segment
        return DocumentFile.fromSingleUri(context, source)?.name ?: segment
    }

    fun entryName(
        context: Context,
        uri: Uri,
        fallbackName: String,
    ): String? {
        entryName(uri, fallbackName)?.let { return it }
        val source = ArchiveEntryUri.source(uri)
        if (source.scheme != "content" || isArchiveUri(source) || isArchiveName(fallbackName)) return null
        if (source.authority == "com.android.externalstorage.documents" &&
            source.lastPathSegment?.substringAfter(':')?.substringAfterLast('/') == fallbackName
        ) {
            return null
        }
        val name = sourceName(context, source)
        return fallbackName.takeIf { isArchiveName(name) && ArchiveEntryUri.isSafeMemberName(it) }
    }

    fun entryName(
        uri: Uri,
        fallbackName: String,
    ): String? {
        ArchiveEntryUri.entry(uri)?.let { return it }
        if (!isArchiveUri(uri)) return null
        val source = ArchiveEntryUri.source(uri)
        // SAF document IDs often include a volume and full relative path.
        // A raw archive is not an archive member just because the ID differs from its display name.
        val documentId = source.lastPathSegment.orEmpty()
        val sourceName =
            if (source.authority == "com.android.externalstorage.documents") {
                documentId.substringAfter(':').substringAfterLast('/')
            } else {
                documentId.substringAfterLast('/')
            }
        return fallbackName.takeIf { it != documentId && it != sourceName }
    }

    fun memberUri(
        uri: Uri,
        memberName: String,
        keepSourceIdentity: Boolean,
    ): Uri =
        if (keepSourceIdentity) {
            ArchiveEntryUri.source(uri)
        } else {
            ArchiveEntryUri.withEntry(uri, memberName)
        }

    fun sourceMetadata(
        context: Context,
        uri: Uri,
    ): SourceMetadata {
        val source = ArchiveEntryUri.source(uri)
        if (source.scheme == "file") {
            val file = File(source.path ?: throw IOException("Archive path is missing"))
            if (!file.isFile) throw FileNotFoundException(file.path)
            return SourceMetadata(file.length(), file.lastModified())
        }
        val document = DocumentFile.fromSingleUri(context, source)
        return SourceMetadata(
            size = document?.length()?.coerceAtLeast(0L) ?: 0L,
            modifiedAt = document?.lastModified()?.coerceAtLeast(0L) ?: 0L,
        )
    }

    fun scanArchive(
        context: Context,
        baseStorageFile: BaseStorageFile,
        supportedExtensions: Set<String>,
        parseMember: (BaseStorageFile, InputStream) -> StorageFile?,
    ): List<Member> {
        val extension = baseStorageFile.name.substringAfterLast('.', "").lowercase()
        if (extension !in setOf(ZIP, SEVEN_ZIP)) return emptyList()

        val source = ArchiveEntryUri.source(baseStorageFile.uri)
        val archiveFile = operation("scratch storage") { sourceFile(context, source, extension) }
        if (archiveFile.length() > MAX_ARCHIVE_BYTES) {
            throw IOException("Archive exceeds the supported size limit")
        }

        val members =
            try {
                scanWithLibarchive(
                    archiveFile = archiveFile,
                    extension = extension,
                    baseStorageFile = baseStorageFile,
                    supportedExtensions = supportedExtensions,
                    parseMember = parseMember,
                )
            } catch (error: LinkageError) {
                if (extension != ZIP) throw Failure("7z decoder unavailable", error)
                scanZipFallback(
                    archiveFile = archiveFile,
                    baseStorageFile = baseStorageFile,
                    supportedExtensions = supportedExtensions,
                    parseMember = parseMember,
                )
            }
        cacheMemberSizes(context, source, members)
        return members
    }

    fun openEntry(
        context: Context,
        uri: Uri,
        entryName: String,
    ): InputStream {
        require(ArchiveEntryUri.isSafeLookup(entryName)) { "Unsafe archive member name" }
        val source = ArchiveEntryUri.source(uri)
        val extension = sourceName(context, source).substringAfterLast('.', "").lowercase()
        if (extension !in setOf(ZIP, SEVEN_ZIP)) throw IOException("Unsupported archive format")
        val archiveFile = operation("scratch storage") { sourceFile(context, source, extension) }

        return try {
            openLibarchiveEntry(archiveFile, extension, entryName)
        } catch (error: LinkageError) {
            // A failed native class initialization also surfaces as NoClassDefFoundError
            // on subsequent attempts. Keep ZIP extraction usable in that case.
            if (extension != ZIP) throw Failure("7z decoder unavailable", error)
            openZipFallback(archiveFile, entryName)
        }
    }

    fun stageEntry(
        context: Context,
        uri: Uri,
        entryName: String,
        destination: File,
    ): File {
        val source = ArchiveEntryUri.source(uri)
        val extension = sourceName(context, source).substringAfterLast('.', "").lowercase()
        if (extension !in setOf(ZIP, SEVEN_ZIP)) throw IOException("Unsupported archive format")
        val archiveFile = operation("scratch storage") { sourceFile(context, source, extension) }
        val metadata = sourceMetadata(context, source)
        val expectedBytes =
            memberSizes(context, source, setOf(entryName))[entryName]
                ?: throw FileNotFoundException("Archive member not found: $entryName")
        return CachedRomStager.stage(
            destination = destination,
            expectedBytes = expectedBytes,
            expectedModifiedAt = metadata.modifiedAt,
            sourceBytes = archiveFile.length(),
        ) {
            openEntry(context, source, entryName)
        }
    }

    fun memberSizes(
        context: Context,
        uri: Uri,
        memberNames: Set<String>,
    ): Map<String, Long> {
        if (memberNames.isEmpty()) return emptyMap()
        val source = ArchiveEntryUri.source(uri)
        val metadata = sourceMetadata(context, source)
        val missing = memberNames.filter { memberSizeCache[memberCacheKey(source, metadata, it)] == null }
        if (missing.isNotEmpty()) {
            val sourceName = sourceName(context, source)
            val base = BaseStorageFile(sourceName, metadata.size, source, source.path)
            val extensions = missing.map { it.substringAfterLast('.', "").lowercase() }.toSet()
            scanArchive(context, base, extensions) { _, _ -> null }
        }
        return memberNames.mapNotNull { name ->
            memberSizeCache[memberCacheKey(source, metadata, name)]?.let { name to it }
        }.toMap()
    }

    private fun cacheMemberSizes(
        context: Context,
        sourceUri: Uri,
        members: List<Member>,
    ) {
        if (members.isEmpty()) return
        val source = ArchiveEntryUri.source(sourceUri)
        val metadata = sourceMetadata(context, source)
        if (memberSizeCache.size > 4096) memberSizeCache.clear()
        members.forEach { member ->
            memberSizeCache[memberCacheKey(source, metadata, member.name)] = member.size
        }
    }

    private fun memberCacheKey(
        sourceUri: Uri,
        metadata: SourceMetadata,
        memberName: String,
    ): String = "$sourceUri|${metadata.size}|${metadata.modifiedAt}|$memberName"

    /** Stream solid 7z once into private ZIP staging for the existing install verifier. */
    fun stageSevenZip(
        source: File,
        destination: File,
        maxBytes: Long,
        onDirectory: (String) -> Unit = {},
        progress: (Long) -> Unit,
    ) {
        try {
            val session = openSession(source, SEVEN_ZIP)
            try {
                java.util.zip.ZipOutputStream(destination.outputStream().buffered()).use { output ->
                    output.setLevel(0)
                    var count = 0
                    var total = 0L
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        checkStagingActive()
                        val entry = operation("archive enumeration") { Archive.readNextHeader(session.archive) }
                        if (entry == 0L) break
                        require(++count <= 50000) { "Too many 7z entries." }
                        val name = requireNotNull(entryPath(entry, SEVEN_ZIP))
                        validateArchivePath(name)
                        require(name.length <= 1024 && !name.contains('\\'))
                        require(!ArchiveEntry.hardlinkIsSet(entry) && !ArchiveEntry.isEncrypted(entry))
                        if (ArchiveEntry.filetype(entry) == ArchiveEntry.AE_IFDIR) {
                            onDirectory(name)
                            operation("skipping archive member") { Archive.readDataSkip(session.archive) }
                            continue
                        }
                        require(ArchiveEntry.filetype(entry) == ArchiveEntry.AE_IFREG && ArchiveEntry.sizeIsSet(entry))
                        val expected = ArchiveEntry.size(entry)
                        require(expected in 0L..(maxBytes - total)) { "Insufficient space or oversized 7z content." }
                        output.putNextEntry(java.util.zip.ZipEntry(name))
                        var written = 0L
                        ArchiveEntryInputStream(session, false).use { input ->
                            while (true) {
                                val bytes = input.read(buffer)
                                if (bytes < 0) break
                                written += bytes
                                require(written <= expected)
                                total += bytes
                                progress(total)
                                output.write(buffer, 0, bytes)
                            }
                        }
                        require(written == expected) { "Incomplete 7z member." }
                        output.closeEntry()
                    }
                    require(Archive.readHasEncryptedEntries(session.archive) <= 0)
                }
            } finally {
                session.close()
            }
        } catch (error: LinkageError) {
            throw IOException("7z reader unavailable. Choose a ZIP or extracted folder.", error)
        }
    }

    private fun scanWithLibarchive(
        archiveFile: File,
        extension: String,
        baseStorageFile: BaseStorageFile,
        supportedExtensions: Set<String>,
        parseMember: (BaseStorageFile, InputStream) -> StorageFile?,
        inventory: Boolean = false,
    ): List<Member> {
        val session = openSession(archiveFile, extension)
        try {
            val members = mutableListOf<Member>()
            val wrapped = mutableListOf<Member>()
            var entryCount = 0
            var totalBytes = 0L
            while (true) {
                checkStagingActive()
                val entry = operation("archive enumeration") { Archive.readNextHeader(session.archive) }
                if (entry == 0L) break

                val name =
                    entryPath(entry, extension)
                        ?: throw IOException("Archive contains an entry without a name")
                validateArchivePath(name)

                if (++entryCount > MAX_ENTRIES) throw IOException("Archive contains too many entries")
                val fileType = ArchiveEntry.filetype(entry)
                if (fileType == ArchiveEntry.AE_IFDIR) {
                    operation("skipping archive member") { Archive.readDataSkip(session.archive) }
                    continue
                }
                if (fileType != ArchiveEntry.AE_IFREG || ArchiveEntry.hardlinkIsSet(entry)) {
                    throw IOException("Archive contains a link or unsupported file type")
                }
                if (ArchiveEntry.isEncrypted(entry)) {
                    throw IOException("Encrypted archive entries are not supported")
                }
                if (!ArchiveEntry.sizeIsSet(entry)) {
                    throw IOException("Archive entry size is unavailable")
                }

                val size = ArchiveEntry.size(entry)
                if (size < 0L || size > MAX_MEMBER_BYTES) {
                    throw IOException("Archive entry exceeds the supported size limit")
                }
                totalBytes = Math.addExact(totalBytes, size)
                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw IOException("Archive expands beyond the supported size limit")
                }

                val extensionForEntry = name.substringAfterLast('.', "").lowercase()
                val topLevel = !name.contains('/') && !name.contains('\\')
                if (size == 0L) {
                    operation("skipping archive member") { Archive.readDataSkip(session.archive) }
                    continue
                }
                // Keep previously indexed top-level files authoritative. For a
                // wrapped 7z use only a single sibling group, never a flattened tree.
                if (inventory) {
                    if (!ArchiveEntryUri.isSafeLookup(name)) throw IOException("Unsafe archive member name")
                    members += Member(name, size, null)
                } else if ((topLevel || extension == SEVEN_ZIP) && extensionForEntry in supportedExtensions) {
                    if (!ArchiveEntryUri.isSafeLookup(name)) throw IOException("Unsafe archive member name")
                    val memberBase =
                        BaseStorageFile(
                            name = name.substringAfterLast('/'),
                            size = size,
                            uri = baseStorageFile.uri,
                            path = baseStorageFile.path,
                        )
                    val input = ArchiveEntryInputStream(session, closeSessionOnClose = false)
                    val parsed = operation("member identification") { parseMember(memberBase, input) }
                    val group = if (topLevel) members else wrapped
                    group += Member(name, size, parsed)
                }

                operation("skipping archive member") { Archive.readDataSkip(session.archive) }
            }

            if (Archive.readHasEncryptedEntries(session.archive) > 0) {
                throw IOException("Encrypted archive entries are not supported")
            }
            if (members.isNotEmpty() || wrapped.isEmpty()) return members
            val parent = wrapped.first().name.substringBeforeLast('/')
            if (wrapped.any { it.name.substringBeforeLast('/') != parent }) return emptyList()
            if (wrapped.distinctBy { it.name.lowercase() }.size != wrapped.size) {
                throw IOException("Duplicate archive member names")
            }
            return wrapped
        } catch (error: ArithmeticException) {
            throw IOException("Archive expands beyond the supported size limit", error)
        } finally {
            session.close()
        }
    }

    private fun scanZipFallback(
        archiveFile: File,
        baseStorageFile: BaseStorageFile,
        supportedExtensions: Set<String>,
        parseMember: (BaseStorageFile, InputStream) -> StorageFile?,
        inventory: Boolean = false,
    ): List<Member> {
        ZipFile(archiveFile).use { zip ->
            val members = mutableListOf<Member>()
            val entries = zip.entries()
            var entryCount = 0
            var totalBytes = 0L
            while (entries.hasMoreElements()) {
                checkStagingActive()
                if (++entryCount > MAX_ENTRIES) throw IOException("Archive contains too many entries")
                val entry = entries.nextElement()
                validateArchivePath(entry.name)
                if (entry.isDirectory) continue
                val size = entry.size
                if (size < 0L || size > MAX_MEMBER_BYTES) {
                    throw IOException("Archive entry exceeds the supported size limit")
                }
                totalBytes = Math.addExact(totalBytes, size)
                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw IOException("Archive expands beyond the supported size limit")
                }

                val extensionForEntry = entry.name.substringAfterLast('.', "").lowercase()
                val topLevel = !entry.name.contains('/') && !entry.name.contains('\\')
                if (size == 0L) continue
                if (inventory) {
                    if (!ArchiveEntryUri.isSafeLookup(entry.name)) throw IOException("Unsafe archive member name")
                    members += Member(entry.name, size, null)
                } else if (topLevel && extensionForEntry in supportedExtensions) {
                    val memberBase =
                        BaseStorageFile(
                            name = entry.name,
                            size = size,
                            uri = baseStorageFile.uri,
                            path = baseStorageFile.path,
                        )
                    zip.getInputStream(entry).use { input ->
                        val parsed = operation("member identification") { parseMember(memberBase, input) }
                        members += Member(entry.name, size, parsed)
                    }
                }
            }
            return members
        }
    }

    private fun openLibarchiveEntry(
        archiveFile: File,
        extension: String,
        entryName: String,
    ): InputStream {
        val session = openSession(archiveFile, extension)
        try {
            while (true) {
                checkStagingActive()
                val entry = operation("archive enumeration") { Archive.readNextHeader(session.archive) }
                if (entry == 0L) throw FileNotFoundException("Archive member not found: $entryName")
                val name =
                    entryPath(entry, extension)
                        ?: throw IOException("Archive contains an entry without a name")
                validateArchivePath(name)

                if (name == entryName) {
                    if (ArchiveEntry.filetype(entry) != ArchiveEntry.AE_IFREG ||
                        ArchiveEntry.hardlinkIsSet(entry) ||
                        ArchiveEntry.isEncrypted(entry)
                    ) {
                        throw IOException("Archive member is not a safe regular file")
                    }
                    return ArchiveEntryInputStream(session, closeSessionOnClose = true)
                }
                operation("skipping archive member") { Archive.readDataSkip(session.archive) }
            }
        } catch (error: Throwable) {
            session.close()
            throw error
        }
    }

    private fun openZipFallback(
        archiveFile: File,
        entryName: String,
    ): InputStream {
        val zip = ZipFile(archiveFile)
        val entry = zip.getEntry(entryName)
        if (entry == null || entry.isDirectory) {
            zip.close()
            throw FileNotFoundException("Archive member not found: $entryName")
        }
        validateArchivePath(entry.name)
        val stream =
            try {
                zip.getInputStream(entry)
            } catch (error: Throwable) {
                zip.close()
                throw error
            }
        return object : FilterInputStream(stream) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    zip.close()
                }
            }
        }
    }

    // 7z stores UTF-16LE. Android libarchive's default locale can reject a Unicode
    // header before any data is read. With an explicit charset the converted bytes
    // are returned by pathname(), while pathnameUtf8() can still return null.
    private fun entryPath(
        entry: Long,
        extension: String,
    ): String? =
        if (extension == SEVEN_ZIP) {
            operation("member name decoding") {
                ArchiveEntry.pathname(entry)?.decodeToString(throwOnInvalidSequence = true)
            }
        } else {
            ArchiveEntry.pathnameUtf8(entry)
        }

    private fun openSession(
        archiveFile: File,
        extension: String,
    ): Session {
        val descriptor = ParcelFileDescriptor.open(archiveFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val archive =
            try {
                Archive.readNew()
            } catch (error: Throwable) {
                descriptor.close()
                throw error
            }
        if (archive == 0L) {
            descriptor.close()
            throw IOException("Could not allocate archive reader")
        }

        try {
            if (extension == SEVEN_ZIP) Archive.setCharset(archive, "UTF-8".toByteArray())
            Archive.readSupportFilterAll(archive)
            when (extension) {
                ZIP -> Archive.readSupportFormatZipSeekable(archive)
                SEVEN_ZIP -> Archive.readSupportFormat7zip(archive)
                else -> throw IOException("Unsupported archive format")
            }
            operation("decoder open") { Archive.readOpenFd(archive, descriptor.fd, BUFFER_SIZE.toLong()) }
            return Session(archive, descriptor)
        } catch (error: Throwable) {
            runCatching { Archive.readClose(archive) }
            runCatching { Archive.free(archive) }
            runCatching { descriptor.close() }
            throw error
        }
    }

    private fun sourceFile(
        context: Context,
        sourceUri: Uri,
        extension: String,
    ): File {
        val source = ArchiveEntryUri.source(sourceUri)
        if (source.scheme == "file") {
            val file = File(source.path ?: throw IOException("Archive path is missing"))
            if (!file.isFile) throw FileNotFoundException(file.path)
            return file
        }
        if (source.scheme != "content") throw IOException("Unsupported archive source")

        val metadata = sourceMetadata(context, source)
        val digest =
            MessageDigest.getInstance("SHA-256")
                .digest(source.toString().toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        val cacheRoot = File(context.cacheDir, "cartdeck-archive-sources")
        val sourceDirectory = File(cacheRoot, digest)
        synchronized(sourceCacheLock) {
            if (!sourceDirectory.exists() && !sourceDirectory.mkdirs()) {
                throw IOException("Could not create archive source cache")
            }
            File(sourceDirectory, "last-used").writeText(System.currentTimeMillis().toString())
            pruneSourceCache(cacheRoot, sourceDirectory, System.currentTimeMillis())
            val destination = File(sourceDirectory, "source.$extension")
            return CachedRomStager.stage(
                destination = destination,
                expectedBytes = metadata.size,
                expectedModifiedAt = metadata.modifiedAt,
                sourceBytes = metadata.size,
            ) {
                operation("document open") {
                    val stream = context.contentResolver.openInputStream(source) ?: throw FileNotFoundException()
                    object : FilterInputStream(stream) {
                        override fun read(
                            b: ByteArray,
                            off: Int,
                            len: Int,
                        ) = operation("document read") { super.read(b, off, len) }
                    }
                }
            }
        }
    }

    fun pruneSourceCache(
        context: Context,
        now: Long = System.currentTimeMillis(),
    ) {
        pruneSourceCache(File(context.cacheDir, "cartdeck-archive-sources"), null, now)
    }

    private fun pruneSourceCache(
        cacheRoot: File,
        keepDirectory: File?,
        now: Long,
    ) {
        val cutoff = now - ARCHIVE_SOURCE_CACHE_MAX_AGE_MS
        cacheRoot.listFiles()?.filter { it.isDirectory && it != keepDirectory }?.forEach { directory ->
            val lastUsed = directory.resolve("last-used")
            val lastUsedAt =
                runCatching { lastUsed.readText().toLong() }.getOrNull()
                    ?: directory.lastModified()
            if (lastUsedAt < cutoff) directory.deleteRecursively()
        }
    }

    private fun validateArchivePath(name: String) {
        if (name.isBlank() || name.contains('\u0000')) throw IOException("Archive contains an invalid path")
        val normalized = name.replace('\\', '/')
        if (normalized.startsWith('/') || Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
            throw IOException("Archive contains an absolute path")
        }
        val segments = normalized.removeSuffix("/").split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." }) {
            throw IOException("Archive contains a path traversal entry")
        }
    }

    private class ArchiveEntryInputStream(
        private val session: Session,
        private val closeSessionOnClose: Boolean,
    ) : InputStream() {
        private var closed = false
        private var eof = false

        override fun read(): Int {
            val single = ByteArray(1)
            val count = read(single, 0, 1)
            return if (count < 0) -1 else single[0].toInt() and 0xff
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            if (closed) throw IOException("Archive stream is closed")
            if (length == 0) return 0
            if (eof) return -1
            val byteBuffer = ByteBuffer.wrap(buffer, offset, length)
            val before = byteBuffer.position()
            operation("member decoding") { Archive.readData(session.archive, byteBuffer) }
            val count = byteBuffer.position() - before
            if (count == 0) {
                eof = true
                return -1
            }
            return count
        }

        override fun close() {
            if (closed) return
            closed = true
            if (closeSessionOnClose) session.close()
        }
    }
}
