package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

/** GameCube raw-data path from Dolphin DiscIO WIABlob, WIACompression and LaggedFibonacciGenerator. */
internal class RvzReader(private val source: RandomAccessFile) {
    private val codecs by lazy { Xdelta { true } }

    private fun bytes(
        offset: Long,
        size: Int,
    ): ByteArray {
        require(size in 1..8388608 && offset in 0..source.length() - size) { "Invalid RVZ block location or size." }
        source.seek(offset)
        return ByteArray(size).also(source::readFully)
    }

    private fun decode(
        data: ByteArray,
        size: Int,
        codec: Int,
    ): ByteArray {
        require(size in 1..8388608) { "RVZ block exceeds the preparation limit." }
        if (codec == 0) {
            require(data.size == size) { "Invalid uncompressed RVZ block." }
            return data
        }
        val output = ByteArray(size)
        require(codecs.unpack(codec, data, output)) { "Cannot decode RVZ block. Check the image or use a full ISO." }
        return output
    }

    fun convert(
        out: OutputStream,
        space: (Long) -> Unit,
        tick: (Long) -> Unit,
    ) {
        val first = ByteBuffer.wrap(bytes(0, 72))
        val hash = MessageDigest.getInstance("SHA-1")
        require(
            hash.digest(first.array().copyOf(52)).contentEquals(first.array().copyOfRange(52, 72)) &&
                first.getLong(44) == source.length(),
        ) { "RVZ header checksum or length mismatch." }
        val length = first.getLong(36)
        require(
            first.getInt(4) >= 0x30000 && first.getInt(8) in 0..0x1000000 &&
                first.getInt(12) in 213..220 && length in 128..DiscPreparation.SIZE,
        ) { "Unsupported RVZ version or disc size." }
        val h = ByteBuffer.wrap(bytes(72, first.getInt(12)))
        require(
            hash.digest(h.array()).contentEquals(first.array().copyOfRange(16, 36)),
        ) { "RVZ disc header checksum failed." }
        val header = h.array().copyOfRange(16, 144)
        DiscPreparation.header(header)
        val codec = h.getInt(4)
        val chunk = h.getInt(12)
        require(h.getInt(0) == 1 && h.getInt(144) == 0 && h.getInt(180) == 1) {
            "Choose a single GameCube RVZ without Wii partitions."
        }
        require(codec in setOf(0, 2, 5) && chunk in 32768..4194304 && chunk % 32768 == 0) {
            "Use a GameCube RVZ with Zstandard, Bzip2 or no compression and blocks up to 4 MiB."
        }
        val raw = ByteBuffer.wrap(decode(bytes(h.getLong(184), h.getInt(192)), 24, codec))
        val count = h.getInt(196)
        require(
            raw.getLong(0) == 128L && raw.getLong(8) == length - 128 &&
                raw.getInt(16) == 0 && raw.getInt(20) == count && count.toLong() == (length + chunk - 1) / chunk,
        ) {
            "Incomplete or unsupported RVZ data map."
        }
        space(length)
        val table = ByteBuffer.wrap(decode(bytes(h.getLong(200), h.getInt(208)), count * 12, codec))
        for (i in 0 until count) {
            val start = i.toLong() * chunk
            val size = minOf(length - start, chunk.toLong()).toInt()
            val offset = (table.int.toLong() and 0xffffffffL) * 4
            val flags = table.int
            val packed = table.int
            val stored = flags and Int.MAX_VALUE
            val block =
                if (stored == 0) {
                    require(packed == 0) { "Malformed RVZ zero block." }
                    ByteArray(size)
                } else {
                    val decoded =
                        decode(bytes(offset, stored), if (packed == 0) size else packed, if (flags < 0) codec else 0)
                    if (packed == 0) decoded else unpack(ByteBuffer.wrap(decoded), size)
                }
            if (i == 0) header.copyInto(block)
            out.write(block)
            tick(start + size)
        }
    }

    // RVZ stores runs of reproducible disc padding as a 17-word seed.
    internal fun unpack(
        input: ByteBuffer,
        size: Int,
    ): ByteArray {
        val result = ByteArray(size)
        var position = 0
        while (input.hasRemaining()) {
            require(input.remaining() >= 4) { "Truncated RVZ run." }
            val token = input.int
            val n = token and Int.MAX_VALUE
            require(n in 1..size - position && input.remaining() >= (if (token < 0) 68 else n)) { "Invalid RVZ run." }
            if (token >= 0) {
                input.get(result, position, n)
            } else {
                val state = IntArray(521)
                for (i in 0..16) state[i] = input.int
                for (i in 17..520) {
                    state[i] = (state[i - 17] shl 23) xor (state[i - 16] ushr 9) xor state[i - 1]
                }
                for (i in state.indices) {
                    val x = state[i]
                    state[i] = (x and 0xff00ffff.toInt()) or ((x ushr 2) and 0xff0000)
                }

                fun forward() {
                    for (i in state.indices) state[i] = state[i] xor state[(i + 489) % 521]
                }
                repeat(4) { forward() }
                var skip = position % 32768
                while (skip >= 2084) {
                    forward()
                    skip -= 2084
                }
                for (j in 0 until n) {
                    result[position + j] = (state[skip / 4] ushr (24 - 8 * (skip % 4))).toByte()
                    if (++skip == 2084) {
                        forward()
                        skip = 0
                    }
                }
            }
            position += n
        }
        require(position == size) { "Incomplete RVZ group." }
        return result
    }
}
