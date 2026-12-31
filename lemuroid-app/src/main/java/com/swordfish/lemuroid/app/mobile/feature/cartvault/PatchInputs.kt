package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal data class PatchBase(
    val name: String,
    val size: Long,
    val sha256: String,
    val sha1: String,
    val crc: Long,
    val detected: String?,
    val revision: String?,
    val prepared: String? = null,
    val sparse: Boolean = false,
    val discId: String? = null,
    val discRevision: Int? = null,
)

internal data class PatchChoice(
    val entry: String?,
    val label: String,
    val format: String,
    val hash: String,
    val bytes: Long,
    val archiveBytes: Long,
    val target: Long,
    val requiredSource: Long = 0,
    val sourceCrc: Long? = null,
) {
    // Akaneia Builder 1.0.1, bound to patch.xdelta inside the published 7z.
    val akaneia: Boolean get() = hash == "005d5667dffa345bfba5f08e6849a4ff2965633584e8a3da74ceba7556204608"
    val title: String? get() = if (akaneia) "Akaneia Build 1.0.1" else remix

    // The official 2.0.1 VCDIFF streams omit per-window checksums. Bind the
    // known source contract to the raw delta bytes, never the archive name.
    val remix: String? get() =
        when (hash) {
            "2e9a36ac89705327726c5693105db7240cad757ddf27cb44a62372987f5556da" -> "Smash Remix 2.0.1"
            "621e962551abb30fa758b03b2dfd49274dca029b528705db3910ddc38fc84a89" -> "Smash Remix 2.0.1 PAL60"
            else -> null
        }

    fun needed(base: PatchBase) =
        if (format == "PSP") 65 * MB else maxOf(target, if (format == "IPS") base.size else 0L) + 65 * MB

    fun mismatch(base: PatchBase): String? =
        when {
            akaneia && (base.discId != "GALE01" || base.detected != "gc" || base.discRevision != 2) ->
                "Akaneia needs Super Smash Bros. Melee USA Rev 2 (v1.02, GALE01). Choose the matching original."
            akaneia && (
                base.size != DiscPreparation.SIZE || base.crc != 0x5365c84bL ||
                    base.sha1 != "d4e70c064cc714ba8400a849cf299dbd1aa326fc"
            ) ->
                "Melee Rev 2 checksum mismatch. Scrubbing or changes can remove required data. " +
                    "Use a complete unmodified dump (CRC32 5365C84B)."
            remix != null && (
                base.detected != "n64" || base.crc != 0xeb97929eL ||
                    base.sha1 != "e2929e10fccc0aa84e5776227e798abc07cedabf"
            ) ->
                "Smash Remix needs Super Smash Bros. USA v1.0 in Z64 byte order (CRC32 EB97929E). Choose another base."
            format == "UPS" && sourceCrc != null && (base.crc != sourceCrc || base.size != requiredSource) ->
                "UPS needs CRC32 %08X (%d bytes). Selected %08X (%d bytes). ".format(
                    sourceCrc, requiredSource, base.crc, base.size,
                ) +
                    if (base.sparse) {
                        "Omitted blocks may differ. Choose the matching unmodified disc dump."
                    } else {
                        "Select the exact original revision required by this patch."
                    }
            sourceCrc != null && (base.crc != sourceCrc || base.size != requiredSource) ->
                "Wrong source revision. This $format patch needs CRC32 %08X and %d bytes.".format(
                    sourceCrc,
                    requiredSource,
                )
            requiredSource > base.size -> "This Xdelta needs a larger source. Check the original game and revision."
            else -> null
        }
}

internal object PatchInputs {
    private const val PATCH_LIMIT = 4096 * MB
    private const val OUTPUT_LIMIT = 8192 * MB

    fun base(
        name: String,
        input: InputStream,
        output: java.io.OutputStream? = null,
        footer: CisoFooter? = null,
        tick: (Long) -> Unit,
    ): PatchBase {
        val sha = MessageDigest.getInstance("SHA-1")
        val digest = MessageDigest.getInstance("SHA-256")
        val crc = CRC32()
        val head = ByteArray(65536)
        val bytes = ByteArray(128 * 1024)
        var size = 0L
        while (true) {
            val n = input.read(bytes)
            if (n < 0) break
            require(n > 0 && size + n <= OUTPUT_LIMIT) { "Base unreadable or larger than 8 GiB." }
            if (size < head.size) bytes.copyInto(head, size.toInt(), 0, minOf(n, head.size - size.toInt()))
            output?.write(bytes, 0, n)
            size += n
            footer?.update(bytes, n)
            sha.update(bytes, 0, n)
            crc.update(bytes, 0, n)
            digest.update(bytes, 0, n)
            tick(size)
        }
        return identified(name, size, head, digest, sha, crc)
    }

    // A GameCube image is 1.36 GiB. Use two bounded buffers, never a second file scan
    // or an unbounded submission queue. The worker only owns the SHA-256 stream.
    fun prepared(
        input: InputStream,
        footer: CisoFooter?,
        tick: (Long) -> Unit,
    ): PatchBase {
        val sha = MessageDigest.getInstance("SHA-1")
        val digest = MessageDigest.getInstance("SHA-256")
        val crc = CRC32()
        val head = ByteArray(65536)
        var size = 0L
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        var pending: java.util.concurrent.Future<*>? = null
        val buffers = Array(2) { ByteArray(512 * 1024) }
        var index = 0
        try {
            while (true) {
                val bytes = buffers[index]
                val n = input.read(bytes)
                if (n < 0) break
                require(n > 0 && size + n <= OUTPUT_LIMIT) { "Prepared image unreadable or too large." }
                if (size < head.size) bytes.copyInto(head, size.toInt(), 0, minOf(n, head.size - size.toInt()))
                pending?.get()
                pending = worker.submit { digest.update(bytes, 0, n) }
                footer?.update(bytes, n)
                sha.update(bytes, 0, n)
                crc.update(bytes, 0, n)
                index = 1 - index
                size += n
                tick(size)
            }
            pending?.get()
            return identified("prepared.iso", size, head, digest, sha, crc)
        } finally {
            worker.shutdownNow()
        }
    }

    private fun identified(
        name: String,
        size: Long,
        head: ByteArray,
        digest: MessageDigest,
        sha: MessageDigest,
        crc: CRC32,
    ): PatchBase {
        require(size > 0) { "The base game is empty. Choose an uncompressed game." }
        val header = java.nio.ByteBuffer.wrap(head)
        val ext = File(name).extension.lowercase()
        val gc = header.getInt(28) == 0xc2339f3d.toInt()
        val iso = String(head, 32769, 5, Charsets.US_ASCII) == "CD001"
        require(header.getInt(24) != 0x5d1c9ea3) { "Wii images are unsupported. Use Wii — Riivolution." }
        require(ext != "iso" || gc || iso) { "Expected an uncompressed ISO 9660 or GameCube disc image." }
        require(ext != "gcm" || gc) { "The GameCube header is missing. Use an uncompressed disc." }
        require(
            (ext == "cso" && header.getInt(0) == 0x4349534f) ||
                header.getInt(0) !in listOf(0x504b0304, 0x377abcaf, 0x4349534f, 0x01c00bb1, 0x52565a01, 0x57424653),
        ) {
            "Extract or convert the original to an uncompressed single game file first."
        }
        val n64 = header.getInt(0) == 0x80371240.toInt()
        require(ext != "z64" || n64) { "Invalid Z64 byte order. Choose the original big-endian game." }

        fun hex(md: MessageDigest) = md.digest().joinToString("") { "%02x".format(it) }
        return PatchBase(
            name,
            size,
            hex(digest),
            hex(sha),
            crc.value,
            when {
                gc -> "gc"
                n64 -> "n64"
                else -> null
            },
            when {
                gc -> "Disc revision ${head[7].toInt() and 255}"
                n64 -> "ROM revision ${head[63].toInt() and 255}"
                else -> null
            },
            discId = if (gc) String(head, 0, 6, Charsets.US_ASCII) else null,
            discRevision = if (gc) head[7].toInt() and 255 else null,
        )
    }

    /** Only write fixed private filenames, never names supplied by the archive. */
    fun read(
        input: InputStream,
        name: String,
        folder: File,
        retain: (PatchChoice, File) -> Unit = { _, _ -> },
        tick: (String, Long) -> Unit,
    ): List<PatchChoice> {
        var packed = File(folder, "package.tmp")
        val patch = File(folder, "patch")

        fun copy(
            stream: InputStream,
            dest: File,
            action: String,
            limit: Long = PATCH_LIMIT,
        ): String =
            stream.digestTo(dest) {
                require(it <= limit) { "Patch or package exceeds 4 GiB. Select a smaller individual patch." }
                tick(action, it)
            }
        val hash = copy(input, packed, "Reading modification")
        var magic = RandomAccessFile(packed, "r").use { it.readInt() }
        if (magic == 0x377abcaf) {
            val zip = File(folder, "staged.zip")
            val budget = minOf(PATCH_LIMIT, folder.usableSpace - 70 * MB)
            require(budget > 0) { "Free space to prepare this 7z package." }
            com.swordfish.lemuroid.lib.storage.local.ArchiveReader.stageSevenZip(packed, zip, budget) {
                tick("Opening 7z package", it)
            }
            check(packed.delete()) { "Cannot release temporary package." }
            packed = zip
            magic = RandomAccessFile(zip, "r").use { it.readInt() }
            require(magic == 0x504b0304) { "No usable files in this 7z package." }
        }
        require(magic != 0x52617221) { "Extract the RAR first, then select its patch." }
        require(magic != 0x504b0506) { "This ZIP is empty. Choose a package containing a patch." }
        if (magic != 0x504b0304) {
            check(packed.renameTo(patch)) { "Cannot stage patch. Check available storage." }
            val raw = inspect(patch, name, null, hash, 0)
            retain(raw, patch)
            return listOf(raw)
        }
        val results = mutableListOf<PatchChoice>()
        val names = mutableSetOf<String>()
        var expanded = 0L
        val errors = mutableListOf<String>()
        ZipFile(packed).use { zip ->
            require(zip.size() in 1..1024) { "ZIP is empty or contains more than 1,024 entries." }
            for (e in zip.entries().asSequence()) {
                val path = e.name
                require(
                    path.length in 1..512 && !path.contains('\\') && ':' !in path &&
                        path.removeSuffix("/").split('/').all { it.isNotEmpty() && it != "." && it != ".." } &&
                        path.none { it.isISOControl() } && names.add(path.lowercase()),
                ) { "ZIP contains an unsafe or duplicate path." }
                if (e.isDirectory) continue
                if (path.substringAfterLast('.', "").lowercase() in
                    setOf(
                        "exe", "bat", "cmd", "sh", "com", "dll", "app", "ps1", "js", "py",
                    )
                ) {
                    continue
                }
                require(e.size in 0..PATCH_LIMIT) { "ZIP entry exceeds 4 GiB. Select the individual patch." }
                if (e.size < 4) continue
                zip.getInputStream(e).buffered().use entry@{ stream ->
                    stream.mark(8)
                    val signature = java.io.DataInputStream(stream).readInt()
                    stream.reset()
                    if (signature !in signatures) return@entry
                    expanded += e.size
                    require(
                        expanded <= OUTPUT_LIMIT && results.size < 64,
                    ) { "ZIP exceeds 8 GiB of patches or 64 choices." }
                    check(folder.usableSpace >= e.size + 70 * MB) {
                        "Free space for the extracted patch (${(e.size + MB - 1) / MB} MiB) plus 70 MiB."
                    }
                    val crc = CRC32()
                    val label = path.substringAfterLast('/')
                    val digest = copy(java.util.zip.CheckedInputStream(stream, crc), patch, "Extracting $label", e.size)
                    tick("Checking $label", patch.length())
                    require(
                        patch.length() == e.size && crc.value == e.crc,
                    ) { "Damaged ZIP entry. Obtain a fresh copy." }
                    try {
                        val item = inspect(patch, label, path, digest, packed.length())
                        retain(item, patch)
                        results += item
                    } catch (bad: IllegalArgumentException) {
                        errors += bad.message.orEmpty()
                    } catch (_: java.io.EOFException) {
                        errors += "Truncated patch in ZIP."
                    }
                }
            }
        }
        if (patch.exists() && results.isNotEmpty() && !patch.delete()) error("Cannot clear patch scratch file.")
        check(packed.delete()) { "Could not release temporary storage." }
        require(results.isNotEmpty()) { errors.firstOrNull() ?: "No supported patch found inside this ZIP." }
        return results.sortedBy { it.label.contains("PAL60", true) }
    }

    internal val signatures =
        mapOf(
            0xd6c3c400.toInt() to "Xdelta",
            0x50415443 to "IPS",
            0x42505331 to "BPS",
            0x55505331 to "UPS",
        )

    internal fun inspect(
        file: File,
        label: String,
        path: String?,
        hash: String,
        packed: Long,
    ): PatchChoice =
        RandomAccessFile(file, "r").use { f ->
            val format =
                requireNotNull(signatures[f.readInt()]) {
                    "Unrecognised file header. Choose a ZIP package or an Xdelta, IPS, BPS or UPS patch."
                }
            var target = 0L
            var source = 0L
            var crc: Long? = null
            when (format) {
                "Xdelta" -> {
                    fun number(): Long {
                        var n = 0L
                        repeat(6) {
                            val byte = f.readUnsignedByte()
                            n = n * 128 + (byte and 127)
                            if (byte < 128) return n
                        }
                        error("Invalid VCDIFF length.")
                    }

                    fun advance(count: Long) {
                        require(count in 0..(f.length() - f.filePointer)) { "Truncated Xdelta window." }
                        f.seek(f.filePointer + count)
                    }
                    val flags = f.readUnsignedByte()
                    require(flags and 5 == flags) { "Unsupported Xdelta version or custom code table." }
                    if (flags and 1 != 0) {
                        require(f.readUnsignedByte() in 1..2) {
                            "Unsupported Xdelta compression. Use LZMA, DJW or an uncompressed delta."
                        }
                    }
                    if (flags and 4 != 0) advance(number())
                    var windows = 0
                    while (f.filePointer < f.length()) {
                        val type = f.readUnsignedByte()
                        require(++windows <= 65536 && type and 5 == type) { "Unsupported Xdelta window." }
                        if (type and 1 != 0) source = maxOf(source, number() + number())
                        val length = number()
                        val end = f.filePointer + length
                        target += number()
                        advance(end - f.filePointer)
                    }
                }
                "IPS" -> {
                    require(f.readUnsignedByte() == 72) { "Damaged IPS header." }
                    var records = 0
                    while (true) {
                        require(++records <= 2000000) { "Too many IPS records." }
                        val offset = f.readUnsignedByte() * 65536 + f.readUnsignedShort()
                        if (offset == 0x454f46) break
                        val n = f.readUnsignedShort()
                        val length = if (n == 0) f.readUnsignedShort() else n
                        require(length > 0) { "Empty IPS record." }
                        target = maxOf(target, offset.toLong() + length)
                        f.seek(f.filePointer + if (n == 0) 1 else n.toLong())
                    }
                    require(f.length() - f.filePointer in setOf(0L, 3L)) { "Unexpected data after IPS end marker." }
                    if (f.length() - f.filePointer == 3L) {
                        target = maxOf(target, f.readUnsignedByte() * 65536L + f.readUnsignedShort())
                    }
                    target = maxOf(1L, target)
                }
                else -> {
                    val decoder = PatchDecoder()
                    source = decoder.variable(f, f.length() - 12)
                    target = decoder.variable(f, f.length() - 12)
                    f.seek(f.length() - 12)
                    crc = Integer.reverseBytes(f.readInt()).toLong() and 0xffffffffL
                }
            }
            require(target in 1..OUTPUT_LIMIT) { "Invalid output size or over 8 GiB." }
            PatchChoice(path, label, format, hash, file.length(), packed, target, source, crc)
        }
}
