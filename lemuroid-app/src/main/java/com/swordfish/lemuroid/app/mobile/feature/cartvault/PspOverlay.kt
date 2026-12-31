package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Keep unchanged LBAs. Extend the directory tree only for packages adding files. */
internal object PspOverlay {
    private const val SECTOR = 2048

    internal data class Entry(val record: Long, val start: Long, val bytes: Long, val path: String)

    internal data class Layout(val source: File, val files: Map<String, Entry>, val directories: Map<String, String>)

    private fun word(
        b: ByteBuffer,
        at: Int,
    ): Long {
        val value = b.order(ByteOrder.LITTLE_ENDIAN).getInt(at)
        require(value == b.order(ByteOrder.BIG_ENDIAN).getInt(at + 4)) { "Invalid ISO extent." }
        return value.toLong() and 0xffffffffL
    }

    private fun index(
        f: RandomAccessFile,
        tick: (String, Long) -> Unit,
        directories: MutableMap<String, String> = mutableMapOf(),
    ): Map<String, Entry> {
        val files = linkedMapOf<String, Entry>()
        val protected = mutableListOf<LongRange>()
        val dirs = mutableSetOf<Long>()
        var visited = 0L

        fun read(
            at: Long,
            n: Int,
        ): ByteBuffer {
            f.seek(at)
            return ByteBuffer.wrap(ByteArray(n).also(f::readFully))
        }
        val header = read(16L * SECTOR, SECTOR)
        require(
            header.get(0).toInt() == 1 && String(header.array(), 1, 5, Charsets.US_ASCII) == "CD001" &&
                header.getShort(130).toInt() == SECTOR && word(header, 80) * SECTOR <= f.length() &&
                read(17L * SECTOR, 1).get(0).toInt() == -1 && f.length() % SECTOR == 0L,
        ) {
            "Use a single-volume PSP ISO. Compressed or alternate filesystem layouts cannot be overlaid."
        }
        val limit = word(header, 80) * SECTOR
        require(header.get(6).toInt() == 1 && header.order(ByteOrder.LITTLE_ENDIAN).getShort(128).toInt() == SECTOR)
        val table = word(header, 132)
        require(table in 1..limit)
        for (i in listOf(140, 144, 148, 152)) {
            val order = if (i < 148)ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val start = header.order(order).getInt(i) * SECTOR.toLong()
            if (start != 0L) {
                require(start >= 18L * SECTOR && start <= limit - table) { "Invalid PSP path table." }
                protected += start until start + table
            } else {
                require(i == 144 || i == 152) { "Missing PSP path table." }
            }
        }

        fun walk(
            prefix: String,
            dir: ByteBuffer,
            offset: Int,
            depth: Int,
        ) {
            val pos = word(dir, offset + 2) * SECTOR
            val length = word(dir, offset + 10)
            require(pos >= 18L * SECTOR && pos <= limit - length) { "Invalid PSP directory extent." }
            protected += pos until pos + length
            visited += length
            require(dirs.add(pos) && depth <= 24 && length in 1..1048576 && visited <= 32 * MB)
            tick("Checking disc layout", visited)
            val b = read(pos, length.toInt())
            var i = 0
            while (i < length) {
                val n = b.get(i).toInt() and 255
                if (n == 0) {
                    i = (i / SECTOR + 1) * SECTOR
                    continue
                }
                require(n >= 34 && i + n <= length && i % SECTOR + n <= SECTOR)
                val count = b.get(i + 32).toInt() and 255
                require(count in 1..n - 33)
                val flags = b.get(i + 25).toInt() and 255
                require(
                    flags and 128 == 0 &&
                        listOf(1, 26, 27).all {
                            b.get(i + it).toInt() == 0
                        },
                ) { "Unsupported multi-extent or interleaved PSP image." }
                if (count != 1 || b.get(i + 33).toInt() !in 0..1) {
                    val name = String(b.array(), i + 33, count, Charsets.US_ASCII).removeSuffix(";1")
                    require(name.isNotBlank() && name.all { it.code in 32..126 && it !in "/\\;" })
                    require(name != "." && name != "..")
                    val full = prefix + name
                    val path = full.uppercase()
                    require(path !in directories && path !in files) { "Duplicate PSP disc path." }
                    if (flags and 2 != 0) {
                        require(directories.size < 8192)
                        directories[path] = full
                        walk("$full/", b, i, depth + 1)
                    } else {
                        val entry = Entry(pos + i, word(b, i + 2) * SECTOR, word(b, i + 10), full)
                        require(
                            entry.start + entry.bytes <= limit &&
                                files.size < 100000 && files.put(path, entry) == null,
                        )
                    }
                }
                i += n
            }
        }
        walk("", header, 156, 0)
        require(listOf("PSP_GAME/PARAM.SFO", "PSP_GAME/SYSDIR/EBOOT.BIN").all { (files[it]?.bytes ?: 0) > 0 })
        val ranges = protected.sortedBy { it.first }
        var next = 0
        for (file in files.values.filter { it.bytes > 0 }.sortedBy { it.start }) {
            while (next < ranges.size && ranges[next].last < file.start)next++
            require(
                file.start >= 18L * SECTOR && (next == ranges.size || file.start + file.bytes <= ranges[next].first),
            ) {
                "Disc data overlaps filesystem metadata."
            }
        }
        return files
    }

    // Read the generated filesystem independently of the writer's sector map.
    fun verifyExtracted(
        image: File,
        parts: List<PspPart>,
        layout: Layout? = null,
        directories: Set<String> = emptySet(),
        tick: (String, Long) -> Unit,
    ) {
        RandomAccessFile(image, "r").use { input ->
            val indexedDirs = mutableMapOf<String, String>()
            val manifest = index(input, tick, indexedDirs)
            require(directories.all { indexedDirs[it.uppercase()] == it }) { "Missing PSP folder in output." }
            val updates = parts.map { it.path.removePrefix("DISC/root/").uppercase() }.toSet()
            val retained = layout?.files.orEmpty() - updates
            require(
                manifest.keys == updates + retained.keys && updates.size == parts.size,
            ) { "Extracted PSP manifest mismatch." }
            for ((key, entry) in retained) {
                val next = manifest.getValue(key)
                require(next.start == entry.start && next.bytes == entry.bytes && next.path == entry.path) {
                    "Original PSP extent changed."
                }
            }
            val buffer = ByteArray(131072)
            var total = 0L
            for (part in parts) {
                val entry =
                    requireNotNull(manifest[part.path.removePrefix("DISC/root/").uppercase()]) { "Missing PSP file." }
                require(entry.bytes == part.bytes && entry.path == part.path.removePrefix("DISC/root/")) {
                    "PSP file name or size changed during assembly."
                }
                input.seek(entry.start)
                val hash = MessageDigest.getInstance("SHA-256")
                var left = entry.bytes
                while (left > 0) {
                    val count = minOf(left, buffer.size.toLong()).toInt()
                    input.readFully(buffer, 0, count)
                    hash.update(buffer, 0, count)
                    left -= count
                    total += count
                    tick("Checking assembled disc files", total)
                }
                require(
                    hash.digest().joinToString("") {
                        "%02x".format(it)
                    } == part.hash,
                ) { "Assembled PSP file differs from package." }
            }
        }
    }

    fun apply(
        root: File,
        base: File,
        parts: List<PspPart>,
        tick: (String, Long) -> Unit,
    ): PspPart {
        val disc = PspDisc.read(base)
        val directories = mutableMapOf<String, String>()
        val original = RandomAccessFile(base, "r").use { index(it, tick, directories) }
        val changes = parts.associateBy { it.path.removePrefix("DISC/root/").uppercase() }
        require(changes.size == parts.size && changes.keys.any { it in original }) {
            "Replacement paths do not match the base ISO. Choose the matching game or a complete image."
        }
        changes["PSP_GAME/PARAM.SFO"]?.let { meta ->
            require(meta.bytes in 1..1048576)
            val target = PspDisc.fromSfo(meta.file.readBytes())
            require(target.id == disc.id && target.version == disc.version) {
                "Disc ID or revision mismatch. Choose a matching base."
            }
        }
        for (part in changes.values) part.verifyDiscInput()
        val entries = original.values.filter { it.bytes > 0 }.sortedBy { it.start }
        require(
            entries.zipWithNext().all {
                    (a, b) ->
                a.start + a.bytes <= b.start
            },
        ) { "Shared disc extents cannot be replaced safely." }

        val additions = changes.keys - original.keys
        if (additions.isNotEmpty()) {
            require(additions.all { it.startsWith("PSP_GAME/") && it !in directories || it == "UMD_DATA.BIN" }) {
                "Conflicting PSP file and directory."
            }
            val names = directories.toMutableMap()
            val mapped =
                changes.map { (key, part) ->
                    val path =
                        original[key]?.path ?: run {
                            val leaf = part.path.removePrefix("DISC/root/")
                            var parent = ""
                            val segments = leaf.split('/').dropLast(1)
                            for (segment in segments) {
                                val next = if (parent.isEmpty()) segment else "$parent/$segment"
                                require(next.uppercase() !in original && next.uppercase() !in changes) {
                                    "Conflicting PSP directory."
                                }
                                parent = names.getOrPut(next.uppercase()) { next }
                            }
                            if (parent.isEmpty()) leaf else "$parent/" + leaf.substringAfterLast('/')
                        }
                    part.copy(path = "DISC/root/$path")
                }
            val output = buildPspImage(root, mapped, Layout(base, original, directories), tick = tick)
            val after = PspDisc.read(output.file)
            require(after.id == disc.id && after.version == disc.version) { "Disc ID or revision changed." }
            return output.copy(additions = additions.size, retained = original.size - changes.size + additions.size)
        }

        fun padded(bytes: Long) = (bytes + SECTOR - 1) / SECTOR * SECTOR
        val growth =
            changes.entries.sumOf { (key, part) ->
                if (part.bytes > padded(original.getValue(key).bytes))padded(part.bytes) else 0L
            }
        val available = root.usableSpace
        requirePspSpace(root, base.length() + growth)
        val output = File(root, "overlay.iso")
        require(output.createNewFile()) { "PSP staging destination already exists. Retry the installation." }
        val hash = base.inputStream().use { it.digestTo(output) { n -> tick("Copying original ISO", n) } }
        require(output.inputStream().use { it.digestTo(null) { n -> tick("Checking original copy", n) } } == hash)
        RandomAccessFile(output, "rw").use { out ->
            val expected = original.toMutableMap()
            var total = 0L
            val buf = ByteArray(131072)
            for ((name, part) in changes) {
                val entry = original.getValue(name)
                val start =
                    if (part.bytes > padded(entry.bytes)) {
                        val appended = out.length()
                        out.setLength(appended + padded(part.bytes))
                        out.seek(entry.record + 2)
                        val lba = (appended / SECTOR).toInt()
                        out.writeInt(Integer.reverseBytes(lba))
                        out.writeInt(lba)
                        appended
                    } else {
                        entry.start
                    }
                expected[name] = entry.copy(start = start, bytes = part.bytes)
                out.seek(start)
                part.file.inputStream().use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0)break
                        require(n <= start + part.bytes - out.filePointer) { "Replacement size changed." }
                        total += n
                        tick("Applying disc replacements", total)
                        out.write(buf, 0, n)
                    }
                }
                require(out.filePointer == start + part.bytes)
                out.seek(entry.record + 10)
                out.writeInt(Integer.reverseBytes(pspWord(part.bytes)))
                out.writeInt(pspWord(part.bytes))
                out.seek(start)
                val digest = MessageDigest.getInstance("SHA-256")
                var left = part.bytes
                while (left > 0) {
                    val n = minOf(left, buf.size.toLong()).toInt()
                    out.readFully(buf, 0, n)
                    digest.update(buf, 0, n)
                    left -= n
                    tick("Verifying replacements", total - left)
                }
                require(digest.digest().joinToString("") { "%02x".format(it) } == part.hash)
            }
            if (growth > 0) {
                val sectors = (out.length() / SECTOR).toInt()
                out.seek(16L * SECTOR + 80)
                out.writeInt(Integer.reverseBytes(sectors))
                out.writeInt(sectors)
            }
            val result = index(out, tick)
            require(result == expected)
        }
        val after = PspDisc.read(output)
        require(
            after.id == disc.id && after.version == disc.version,
        ) { "Disc ID or revision changed. Choose a matching base." }
        val digest = output.inputStream().use { it.digestTo(null) { n -> tick("Verifying PSP ISO", n) } }
        return PspPart(
            output.name,
            output,
            digest,
            output.length(),
            retained = original.size - changes.size,
            required = output.length() + 70 * MB,
            available = available,
        )
    }
}
