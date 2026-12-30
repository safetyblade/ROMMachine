package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/** Inspect only ISO directories and PARAM.SFO, including CISO v1 compressed sectors. */
internal data class PspDisc(val id: String, val version: String?, val title: String?) {
    companion object {
        fun read(image: File): PspDisc =
            if (image.extension == PspDirectory.EXT) {
                PspDirectory.identity(image)
            } else {
                RandomAccessFile(image, "r").use { f ->
                    fun bytes(
                        at: Long,
                        size: Int,
                    ): ByteArray {
                        require(at >= 0 && size in 1..1048576 && at <= f.length() - size) { "Incomplete PSP image" }
                        f.seek(at)
                        return ByteArray(size).also(f::readFully)
                    }

                    fun little(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
                    val h = little(bytes(0, 24))
                    val cso = h.getInt(0) == 0x4f534943
                    val block = if (cso) h.getInt(16) else 2048
                    val shift = if (cso) h.get(21).toInt() else 0
                    val length = if (cso) h.getLong(8) else f.length()
                    require(
                        length in 34816L..(4L shl 30) && block in 2048..65536 && block.countOneBits() == 1 &&
                            shift in 0..16 && (!cso || h.get(20).toInt() in 0..1),
                    ) { "Unsupported PSP disc geometry" }

                    fun readAt(
                        offset: Long,
                        size: Int,
                    ): ByteArray {
                        require(size in 1..1048576 && offset >= 0 && offset + size <= length)
                        if (!cso) return bytes(offset, size)
                        val result = ByteArray(size)
                        var done = 0
                        while (done < size) {
                            val position = offset + done
                            val idx = little(bytes(24 + position / block * 4, 8))
                            val a = idx.int
                            val start = (a.toLong() and 0x7fffffff) shl shift
                            val end = (idx.int.toLong() and 0x7fffffff) shl shift
                            require(end - start in 1L..(block * 2L + 65536) && end <= f.length())
                            val raw = bytes(start, (end - start).toInt())
                            val decoded =
                                if (a < 0) {
                                    raw
                                } else {
                                    val inflater = Inflater(true)
                                    try {
                                        inflater.setInput(raw)
                                        ByteArray(
                                            block,
                                        ).also { require(inflater.inflate(it) == block) { "Incomplete CSO sector" } }
                                    } finally {
                                        inflater.end()
                                    }
                                }
                            val from = (position % block).toInt()
                            val count = minOf(size - done, block - from)
                            decoded.copyInto(result, done, from, from + count)
                            done += count
                        }
                        return result
                    }
                    val pvd = readAt(32768, 2048)
                    require(String(pvd, 1, 5, Charsets.US_ASCII) == "CD001" && pvd[0].toInt() == 1)

                    fun entry(
                        record: ByteArray,
                        start: Int,
                    ): ByteArray {
                        val b = little(record)
                        return readAt(b.getInt(start + 2) * 2048L, b.getInt(start + 10))
                    }

                    fun child(
                        directory: ByteArray,
                        name: String,
                    ): ByteArray {
                        var i = 0
                        while (i < directory.size) {
                            val size = directory[i].toInt() and 255
                            if (size == 0) {
                                i = (i / 2048 + 1) * 2048
                                continue
                            }
                            require(size >= 34 && i + size <= directory.size)
                            val n = directory[i + 32].toInt() and 255
                            require(n + 33 <= size)
                            if (String(
                                    directory,
                                    i + 33,
                                    n,
                                    Charsets.US_ASCII,
                                ).substringBefore(';').equals(name, true)
                            ) {
                                return entry(directory, i)
                            }
                            i += size
                        }
                        error("Missing PSP disc component $name")
                    }
                    val game = child(entry(pvd, 156), "PSP_GAME")
                    fromSfo(child(game, "PARAM.SFO"))
                }
            }

        // PPSSPP ParamSFOData::ReadSFO reads UTF-8 up to the first NUL or max length.
        // User-edited discs may omit unused capacity or exclude the terminator from param_len.
        private fun discFields(bytes: ByteArray): Map<String, String> {
            require(bytes.size in 20..1048576) { "Incomplete PARAM.SFO header." }
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == 0x46535000) { "PARAM.SFO is not a PSP metadata file." }
            b.int // The engine treats version as advisory.
            val keys = b.int
            val data = b.int
            val count = b.int
            require(count in 1..256 && keys >= 20 + count * 16 && data in keys..bytes.size) {
                "Invalid PARAM.SFO directory. Check the supplied disc files."
            }
            val fields = mutableMapOf<String, String>()
            val offsets =
                (0 until count).map { i ->
                    data.toLong() + (b.getInt(20 + 16 * i + 12).toLong() and 0xffffffffL)
                }
            repeat(count) {
                val key = keys + (b.short.toInt() and 65535)
                val type = b.short.toInt() and 65535
                val length = b.int
                val capacity = b.int
                val offset = offsets[it]
                b.int // next index entry
                require(
                    key in keys until data && length in 0..1048576 && capacity in length..1048576 &&
                        offset + length <= bytes.size,
                ) { "Invalid PARAM.SFO entry ${it + 1}. Check the full package." }
                var end = key
                while (end < data && bytes[end] != 0.toByte() && end - key <= 128) end++
                require(end < data && end - key in 1..128) { "Invalid PARAM.SFO key at entry ${it + 1}." }
                val name = String(bytes, key, end - key, Charsets.US_ASCII)
                if (name !in setOf("DISC_ID", "DISC_VERSION", "TITLE")) return@repeat
                require(type == 0x204 && name !in fields) { "Ambiguous PSP field $name." }
                val start = offset.toInt()
                // Editors can leave param_len stale. Stay within this field even if capacity is inflated.
                val next = offsets.filter { it > offset }.minOrNull() ?: bytes.size.toLong()
                val limit = minOf(start + capacity, bytes.size, next.coerceAtMost(bytes.size.toLong()).toInt())
                var stop = start
                while (stop < limit && bytes[stop] != 0.toByte())stop++
                require(capacity > 0 && (stop < limit || (stop == start + capacity && length == capacity))) {
                    "Truncated PSP field $name."
                }
                fields[name] = String(bytes, start, stop - start, Charsets.UTF_8)
            }
            return fields
        }

        fun fromSfo(bytes: ByteArray): PspDisc {
            val fields = discFields(bytes)
            val id = fields["DISC_ID"].orEmpty()
            require(
                id.isNotBlank() && id.length in 1..64 &&
                    id.none {
                        it.isISOControl() || it in "/\\:"
                    } && id !in setOf(".", ".."),
            ) { "PSP disc identifier missing" }
            return PspDisc(id, fields["DISC_VERSION"]?.takeIf { it.isNotBlank() }, fields["TITLE"])
        }
    }
}
