package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

// NKit CISO metadata follows all physically stored blocks. See nod/src/io/{ciso,nkit}.rs.
internal class CisoFooter private constructor(
    private val block: Int,
    private val bits: ByteArray,
    private val crc: Long?,
    private val md5: ByteArray?,
    private val sha1: ByteArray?,
    private val xxh: Long?,
) {
    private val digest = md5?.let { MessageDigest.getInstance("MD5") }
    private val fast = xxh?.let { DiscHash64() }

    fun update(
        data: ByteArray,
        count: Int,
    ) {
        digest?.update(data, 0, count)
        fast?.update(data, count)
    }

    fun verify(base: PatchBase) {
        require(
            (crc == null || base.crc == crc) &&
                (sha1 == null || base.sha1 == sha1.joinToString("") { "%02x".format(it) }) &&
                (md5 == null || md5.contentEquals(digest!!.digest())) &&
                (xxh == null || xxh == fast!!.finish()),
        ) {
            "The rebuilt disc failed its NKit checksum. Scrubbed or damaged data could not " +
                "be restored. Use a full dump."
        }
    }

    // Recreate only sectors explicitly marked as generated padding. Unmarked holes stay zero.
    fun restore(
        file: File,
        tick: (Long) -> Unit,
    ) {
        if (bits.all { it.toInt() == 0 }) return
        RandomAccessFile(file, "rw").use { iso ->
            val id = ByteArray(7).also(iso::readFully)
            val reader = RvzReader(iso)
            for (index in bits.indices) {
                if (bits[index].toInt() == 0) continue
                repeat(8) { bit ->
                    if (bits[index].toInt() and (128 ushr bit) != 0) {
                        var offset = (index * 8L + bit) * block
                        val end = minOf(DiscPreparation.SIZE, offset + block)
                        iso.seek(offset)
                        while (offset < end) {
                            iso.write(reader.unpack(seed(id, (offset / 32768).toInt()), 32768))
                            offset += 32768
                            tick(offset)
                        }
                    }
                }
            }
        }
    }

    companion object {
        internal fun seed(
            id: ByteArray,
            sector: Int,
        ): ByteBuffer {
            val initial =
                ByteBuffer.wrap(
                    byteArrayOf(id[2], id[1], (id[3] + id[2]).toByte(), (id[0] + id[1]).toByte()),
                ).int
            var n = ((initial xor (id[6].toInt() and 255)) * 0x260bcd5) xor (sector * 0x1ef29123)
            val buffer = ByteBuffer.allocate(72).putInt(Int.MIN_VALUE or 32768)
            repeat(17) { i ->
                var word = 0
                repeat(32) {
                    n = n * 0x5d588b65 + 1
                    word = (word ushr 1) or (n and Int.MIN_VALUE)
                }
                if (i == 16) word = word xor (buffer.getInt(4) ushr 9) xor (word shl 23)
                buffer.putInt(word)
            }
            buffer.position(0)
            return buffer
        }

        fun read(
            input: DataInputStream,
            block: Int,
            head: ByteArray,
            count: Int,
        ): CisoFooter? {
            val first = input.read()
            if (first < 0) return null
            if (first == 0) {
                // Some writers align the file including the 32 KiB header, or append a zero guard block.
                var length = 1
                val buf = ByteArray(32768)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    length += n
                    require(
                        length <= block && (0 until n).all { buf[it].toInt() == 0 },
                    ) { "Unexpected data after CISO blocks." }
                }
                require(length == block - 32768 || length == block) { "Invalid CISO alignment padding." }
                return null
            }
            val tag = ByteArray(8)
            tag[0] = first.toByte()
            input.readFully(tag, 1, 7)
            val version = String(tag, Charsets.US_ASCII)
            require(version == "NKIT  v1" || version == "NKIT  v2") {
                "Unrecognised CISO trailer after the mapped blocks. Choose a standard image or a full ISO."
            }
            val v1 = version.endsWith("1")
            val length = if (v1) 56 else input.readUnsignedShort()
            val flags = if (v1) 30 else input.readUnsignedShort()
            val sizes = intArrayOf(8, 4, 16, 20, 8)

            fun has(i: Int) = flags and (1 shl i) != 0
            require(
                flags and 0x5f == flags && length == (if (v1) 8 else 12) +
                    sizes.indices.sumOf { if (has(it)) sizes[it] else 0 },
            ) { "Unsupported NKit footer fields." }
            require(
                !has(0) || input.readLong() == DiscPreparation.SIZE,
            ) { "NKit metadata describes a different disc size." }
            val crc = if (has(1)) input.readInt().toLong() and 0xffffffffL else null
            val md5 = if (has(2)) ByteArray(16).also(input::readFully) else null
            val sha = if (has(3)) ByteArray(20).also(input::readFully) else null
            val xxh = if (has(4)) input.readLong() else null
            val bits = ByteArray(((8511160320L + 8L * block - 1) / (8L * block)).toInt()).also(input::readFully)
            for (i in 0 until bits.size * 8) {
                if (bits[i / 8].toInt() and (128 ushr (i % 8)) != 0) {
                    require(i < count && head[i + 8].toInt() == 0) { "NKit padding conflicts with the CISO block map." }
                }
            }
            require(input.read() < 0) { "Unexpected data after the NKit map." }
            return CisoFooter(block, bits, crc, md5, sha, xxh)
        }
    }
}

// XXH64, seed zero. A full GameCube disc consists of whole 32-byte stripes.
internal class DiscHash64 {
    private val p1 = -7046029288634856825L
    private val p2 = -4417276706812531889L
    private val p3 = 1609587929392839161L
    private val p4 = -8796714831421723037L
    private val lanes = longArrayOf(p1 + p2, p2, 0, -p1)
    private val pending = ByteBuffer.allocate(32).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    private var size = 0L

    private fun round(
        v: Long,
        x: Long,
    ) = java.lang.Long.rotateLeft(v + x * p2, 31) * p1

    private fun stripe(data: ByteBuffer) {
        for (i in lanes.indices) lanes[i] = round(lanes[i], data.long)
    }

    fun update(
        bytes: ByteArray,
        n: Int,
    ) {
        size += n
        val data = ByteBuffer.wrap(bytes, 0, n).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        if (pending.position() > 0) {
            while (pending.hasRemaining() && data.hasRemaining()) pending.put(data.get())
            if (!pending.hasRemaining()) {
                pending.flip()
                stripe(pending)
                pending.clear()
            }
        }
        while (data.remaining() >= 32) stripe(data)
        pending.put(data)
    }

    fun finish(): Long {
        require(size >= 32 && pending.position() == 0)
        var h = intArrayOf(1, 7, 12, 18).mapIndexed { i, r -> java.lang.Long.rotateLeft(lanes[i], r) }.sum()
        for (lane in lanes) h = (h xor round(0, lane)) * p1 + p4
        h += size
        h = (h xor (h ushr 33)) * p2
        h = (h xor (h ushr 29)) * p3
        return h xor (h ushr 32)
    }
}
