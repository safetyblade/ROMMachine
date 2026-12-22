package com.swordfish.lemuroid.lib.storage.local

import android.content.Context
import com.swordfish.lemuroid.common.kotlin.calculateCrc32
import com.swordfish.lemuroid.common.kotlin.toStringCRC32
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.StorageFile
import com.swordfish.lemuroid.lib.storage.scanner.NativeDiscFolderIdentity
import com.swordfish.lemuroid.lib.storage.scanner.NextGenDiscIdentity
import com.swordfish.lemuroid.lib.storage.scanner.SerialScanner
import com.swordfish.lemuroid.lib.storage.scanner.WiiDiscIdentity
import com.swordfish.lemuroid.lib.storage.scanner.Xbox360ContentIdentity
import com.swordfish.lemuroid.lib.storage.scanner.XboxDiscIdentity
import timber.log.Timber
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

object DocumentFileParser {
    private const val MAX_CHECKED_ENTRIES = 3
    private const val SINGLE_ARCHIVE_THRESHOLD = 0.9
    private const val MAX_SIZE_CRC32 = 1_000_000_000

    // Full-file CRC has no useful scanner identity for these native disc
    // containers. A 0.95 GB CISO or ambiguous ISO could otherwise consume
    // hundreds of megabytes of SAF reads and make refresh appear to hang.
    private val NO_FULL_FILE_CRC_DISC_EXTENSIONS =
        setOf(
            "iso", "xiso", "ciso", "chd", "cdi", "gdi", "gcm", "rvz", "gcz", "cso", "isz", "tgc", "wbfs",
            "sfo", "pkg", "zar", "xcp", "xex", "wua", "wud", "wux", "rpx", "elf", "tmd",
        )

    private val ARCHIVE_DESCRIPTOR_EXTENSIONS = setOf("cue", "gdi", "m3u")
    private val ARCHIVE_EXCLUDED_EXTENSIONS =
        setOf(
            "iso", "xiso", "ciso", "chd", "cdi", "gcm", "rvz", "gcz", "cso", "isz", "tgc", "wbfs",
            "sfo", "pkg", "zar", "xcp", "xex", "wua", "wud", "wux", "rpx", "elf", "tmd",
        )

    fun expandArchiveEntries(
        context: Context,
        baseStorageFile: BaseStorageFile,
    ): List<BaseStorageFile> {
        if (!ArchiveReader.isArchiveName(baseStorageFile.name)) return listOf(baseStorageFile)

        val supportedExtensions =
            (
                GameSystem.all().flatMap { it.supportedExtensions } +
                    ARCHIVE_DESCRIPTOR_EXTENSIONS
            ).map { it.lowercase(java.util.Locale.US) }.toSet() -
                ARCHIVE_EXCLUDED_EXTENSIONS

        val scanned =
            ArchiveReader.scanArchive(context, baseStorageFile, supportedExtensions) { member, input ->
                parseArchiveMemberMetadata(member, input)
            }
        if (scanned.isEmpty()) return listOf(baseStorageFile)

        val totalSize = scanned.sumOf { it.size }
        val legacyPrimary =
            if (baseStorageFile.extension == "zip" && scanned.size > 1 && totalSize > 0L) {
                scanned.singleOrNull { it.size.toDouble() / totalSize.toDouble() > SINGLE_ARCHIVE_THRESHOLD }
            } else {
                null
            }

        return scanned.map { member ->
            val keepSourceIdentity = '/' !in member.name && (scanned.size == 1 || member == legacyPrimary)
            val memberUri = ArchiveReader.memberUri(baseStorageFile.uri, member.name, keepSourceIdentity)
            val parsed = member.parsedStorageFile?.copy(uri = memberUri, path = baseStorageFile.path)
            BaseStorageFile(member.name.substringAfterLast('/'), member.size, memberUri, baseStorageFile.path, parsed)
        }
    }

    fun parseDocumentFile(
        context: Context,
        baseStorageFile: BaseStorageFile,
    ): StorageFile {
        baseStorageFile.parsedStorageFile?.let { return it }
        return if (ArchiveReader.entryName(baseStorageFile.uri, baseStorageFile.name) != null) {
            Timber.d("Detected archive member. ${baseStorageFile.name}")
            parseStandardFile(context, baseStorageFile)
        } else if (baseStorageFile.extension == "zip") {
            Timber.d("Detected zip file. ${baseStorageFile.name}")
            parseZipFile(context, baseStorageFile)
        } else {
            Timber.d("Detected standard file. ${baseStorageFile.name}")
            parseStandardFile(context, baseStorageFile)
        }
    }

    private fun parseArchiveMemberMetadata(
        baseStorageFile: BaseStorageFile,
        inputStream: InputStream,
    ): StorageFile? {
        if (baseStorageFile.extension in ARCHIVE_DESCRIPTOR_EXTENSIONS) return null

        val checksum = CRC32()
        val checkedInput = CheckedInputStream(inputStream, checksum)
        val diskInfo =
            SerialScanner.extractInfo(
                baseStorageFile.name,
                NonClosingInputStream(checkedInput),
            )
        val uniqueNativeSystem =
            if (diskInfo.systemID == null) {
                GameSystem.findByUniqueFileExtension(baseStorageFile.extension)
                    ?.id?.takeIf {
                        it == SystemID.DREAMCAST ||
                            it == SystemID.GAMECUBE ||
                            it == SystemID.PLAYSTATION_2 ||
                            it == SystemID.WII_U
                    }
            } else {
                null
            }
        val system =
            NativeDiscFolderIdentity.resolve(
                baseStorageFile.name,
                baseStorageFile.path,
                GameSystem.all().map { it.id }.toSet(),
                verified = uniqueNativeSystem,
                legacy = diskInfo.systemID,
            )
        val needsCrc =
            baseStorageFile.size < MAX_SIZE_CRC32 &&
                diskInfo.serial == null &&
                system == null &&
                baseStorageFile.extension !in NO_FULL_FILE_CRC_DISC_EXTENSIONS
        if (needsCrc) {
            val buffer = ByteArray(64 * 1024)
            while (checkedInput.read(buffer) != -1) {
                // Drain the member while computing its full-file checksum.
            }
        }
        val crc32 = if (needsCrc) checksum.value.toStringCRC32() else null

        return StorageFile(
            baseStorageFile.name,
            baseStorageFile.size,
            crc32,
            diskInfo.serial,
            baseStorageFile.uri,
            baseStorageFile.path,
            system,
        )
    }

    private fun openInputStream(
        context: Context,
        baseStorageFile: BaseStorageFile,
    ): InputStream? {
        val entryName = ArchiveReader.entryName(context, baseStorageFile.uri, baseStorageFile.name)
        return if (entryName != null) {
            ArchiveReader.openEntry(context, baseStorageFile.uri, entryName)
        } else {
            context.contentResolver.openInputStream(baseStorageFile.uri)
        }
    }

    private class NonClosingInputStream(input: InputStream) : FilterInputStream(input) {
        override fun close() = Unit
    }

    private fun parseZipFile(
        context: Context,
        baseStorageFile: BaseStorageFile,
    ): StorageFile {
        val inputStream = context.contentResolver.openInputStream(baseStorageFile.uri)
        return ZipInputStream(inputStream).use {
            val gameEntry = findGameEntry(it, baseStorageFile.size)
            if (gameEntry != null) {
                Timber.d("Handing zip file as compressed game: ${baseStorageFile.name}")
                parseCompressedGame(baseStorageFile, gameEntry, it)
            } else {
                Timber.d("Handing zip file as standard: ${baseStorageFile.name}")
                parseStandardFile(context, baseStorageFile)
            }
        }
    }

    private fun parseCompressedGame(
        baseStorageFile: BaseStorageFile,
        entry: ZipEntry,
        zipInputStream: ZipInputStream,
    ): StorageFile {
        Timber.d("Processing zipped entry: ${entry.name}")

        val diskInfo = SerialScanner.extractInfo(entry.name, zipInputStream)

        return StorageFile(
            entry.name,
            entry.size,
            entry.crc.toStringCRC32(),
            diskInfo.serial,
            baseStorageFile.uri,
            baseStorageFile.uri.path,
            diskInfo.systemID,
        )
    }

    private fun parseStandardFile(
        context: Context,
        baseStorageFile: BaseStorageFile,
    ): StorageFile {
        val ps3 = identifyPs3(context, baseStorageFile)
        val xbox = identifyXboxDisc(context, baseStorageFile)
        val xbox360 =
            if (xbox == null && Xbox360ContentIdentity.acceptsExtension(baseStorageFile.extension)) {
                runCatching {
                    context.contentResolver.openFileDescriptor(baseStorageFile.uri, "r")?.use { fd ->
                        FileInputStream(fd.fileDescriptor).channel.use {
                            Xbox360ContentIdentity.probe(baseStorageFile.name, it).takeIf { result -> result.valid }
                        }
                    }
                }.getOrNull()
            } else {
                null
            }
        val discIdentity = identifyNativeDisc(context, baseStorageFile)
        val nativeSystem =
            when (discIdentity?.platform) {
                NextGenDiscIdentity.Platform.DREAMCAST -> SystemID.DREAMCAST
                NextGenDiscIdentity.Platform.GAMECUBE -> SystemID.GAMECUBE
                NextGenDiscIdentity.Platform.PS2 -> SystemID.PLAYSTATION_2
                NextGenDiscIdentity.Platform.WII ->
                    SystemID.WII.takeIf {
                        GameSystem.all().any {
                                system ->
                            system.id == it
                        }
                    }
                else -> null
            }
        val diskInfo =
            openInputStream(context, baseStorageFile)
                ?.let { inputStream -> SerialScanner.extractInfo(baseStorageFile.name, inputStream) }

        // Positive signatures and old PS1/PSP serials always take priority.
        // GDI/CDI/GCM are uniquely assigned to registered native consoles;
        // shared ISO/CHD and compressed disc formats require a clear folder.
        // Wii magic must never become GameCube/PS2 just because of a folder.
        val uniqueNativeSystem =
            if (discIdentity?.platform == null && diskInfo?.systemID == null) {
                GameSystem.findByUniqueFileExtension(baseStorageFile.extension)
                    ?.id?.takeIf {
                        it == SystemID.DREAMCAST ||
                            it == SystemID.GAMECUBE ||
                            it == SystemID.PLAYSTATION_2 ||
                            it == SystemID.WII_U
                    }
            } else {
                null
            }
        val system =
            NativeDiscFolderIdentity.resolve(
                baseStorageFile.name,
                baseStorageFile.path,
                GameSystem.all().map { it.id }.toSet(),
                verified =
                    (
                        if (xbox != null) {
                            SystemID.XBOX
                        } else if (xbox360 != null) {
                            SystemID.XBOX360
                        } else {
                            null
                        }
                    )
                        ?: ps3?.let { SystemID.PLAYSTATION_3 } ?: nativeSystem ?: uniqueNativeSystem,
                legacy = diskInfo?.systemID,
                foreignDisc = discIdentity?.platform == NextGenDiscIdentity.Platform.WII && nativeSystem == null,
            )
        if (system != null && nativeSystem == null && diskInfo?.systemID == null) {
            Timber.i("Native disc identified from explicit console folder: ${system.dbname}")
        }
        val crc32 =
            if (baseStorageFile.size < MAX_SIZE_CRC32 &&
                diskInfo?.serial == null &&
                system == null &&
                baseStorageFile.extension.lowercase(java.util.Locale.US) !in NO_FULL_FILE_CRC_DISC_EXTENSIONS
            ) {
                openInputStream(context, baseStorageFile)?.calculateCrc32()
            } else {
                null
            }

        Timber.d("Parsed standard file: $baseStorageFile")

        return StorageFile(
            baseStorageFile.name,
            baseStorageFile.size,
            crc32,
            ps3?.id ?: xbox?.titleId ?: diskInfo?.serial,
            baseStorageFile.uri,
            baseStorageFile.path,
            system,
            ps3?.name ?: Xbox360ContentIdentity.displayTitle(baseStorageFile.name, xbox360?.packageIdentity),
        )
    }

    private fun identifyPs3(
        context: Context,
        file: BaseStorageFile,
    ): com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata.Title? {
        val parser = com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
        return runCatching {
            when (file.extension.lowercase(java.util.Locale.US)) {
                "iso" ->
                    context.contentResolver.openFileDescriptor(file.uri, "r")?.use { fd ->
                        FileInputStream(fd.fileDescriptor).channel.use { parser.iso(it) }
                    }
                "sfo" ->
                    if (file.name.equals("PARAM.SFO", true) && file.size in 20..1048576) {
                        context.contentResolver.openInputStream(file.uri)?.use { parser.sfo(it.readBytes()) }
                            ?.takeIf { it.category in setOf("DG", "HG", "HM", "CB") }
                    } else {
                        null
                    }
                "pkg" ->
                    context.contentResolver.openInputStream(file.uri)?.use {
                        val header = ByteArray(128)
                        var count = 0
                        while (count < header.size) {
                            val n = it.read(header, count, header.size - count)
                            if (n <= 0) break
                            count += n
                        }
                        parser.pkg(header.copyOf(count), file.size)?.let {
                                id ->
                            com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata.Title(id, id, "PKG", null)
                        }
                    }
                else -> null
            }
        }.getOrNull()
    }

    private fun identifyXboxDisc(
        context: Context,
        file: BaseStorageFile,
    ): XboxDiscIdentity.Identity? {
        if (file.extension.lowercase(java.util.Locale.US) !in setOf("iso", "xiso")) return null
        return runCatching {
            context.contentResolver.openFileDescriptor(file.uri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel.use { XboxDiscIdentity.probe(file.name, it) }
            }
        }.getOrNull()
    }

    private fun identifyNativeDisc(
        context: Context,
        file: BaseStorageFile,
    ): NextGenDiscIdentity.Result? {
        return runCatching {
            when (file.extension.lowercase(java.util.Locale.US)) {
                "gdi", "cue" ->
                    openInputStream(context, file)?.use {
                        val text = it.takeIf { file.size in 1..65536 }?.bufferedReader()?.readText()
                        if (file.extension.equals("cue", true)) {
                            text?.let(NextGenDiscIdentity::probeDreamcastCue)
                        } else {
                            NextGenDiscIdentity.probe(file.name, gdiText = text)
                        }
                    }
                // Unlike a shared .iso suffix, a real Nintendo CISO's mapped
                // first block identifies GameCube/Wii without folder guesses.
                "ciso" ->
                    context.contentResolver.openInputStream(file.uri)?.use {
                        NextGenDiscIdentity.probeNintendoCiso(it)
                    }
                "iso", "gcm", "chd", "wbfs", "rvz" ->
                    context.contentResolver.openFileDescriptor(file.uri, "r")?.use { descriptor ->
                        FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                            if (file.extension.lowercase(java.util.Locale.US) in setOf("wbfs", "rvz")) {
                                WiiDiscIdentity.probe(file.name, channel)
                            } else if (file.extension.equals("chd", ignoreCase = true)) {
                                NextGenDiscIdentity.probeDreamcastChd(channel)
                            } else {
                                NextGenDiscIdentity.probePs2Iso(
                                    if (file.extension.equals(
                                            "gcm",
                                            ignoreCase = true,
                                        )
                                    ) {
                                        file.name.dropLast(3) + "iso"
                                    } else {
                                        file.name
                                    },
                                    channel,
                                )
                            }
                        }
                    }
                else -> null
            }
        }.getOrNull()
    }

    /* Finds a zip entry which we assume is a game. Lemuroid only supports single archive games,
       so we are looking for an entry which occupies a large percentage of the archive space.
       This is very fast heuristic to compute and avoids reading the whole stream in most
       scenarios.*/
    fun findGameEntry(
        openedInputStream: ZipInputStream,
        fileSize: Long = -1,
    ): ZipEntry? {
        for (i in 0..MAX_CHECKED_ENTRIES) {
            val entry = openedInputStream.nextEntry ?: break
            if (!isGameEntry(entry, fileSize)) continue
            return entry
        }
        return null
    }

    private fun isGameEntry(
        entry: ZipEntry,
        fileSize: Long,
    ): Boolean {
        if (fileSize <= 0 || entry.compressedSize <= 0) return false
        return (entry.compressedSize.toFloat() / fileSize.toFloat()) > SINGLE_ARCHIVE_THRESHOLD
    }
}
