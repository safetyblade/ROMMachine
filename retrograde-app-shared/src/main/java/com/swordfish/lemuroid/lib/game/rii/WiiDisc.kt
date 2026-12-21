package com.swordfish.lemuroid.lib.game.rii

import java.io.DataInputStream
import java.io.InputStream

data class WiiDisc(val id: String, val number: Int, val revision: Int) {
    internal val key: String get() = "$id/$number/$revision"

    companion object {
        // Read the embedded uncompressed disc header, never infer the region from a title.
        fun read(input: InputStream): WiiDisc {
            val stream = DataInputStream(input)
            val head = ByteArray(32)
            stream.readFully(head)
            val offset =
                when (String(head, 0, 4, Charsets.US_ASCII)) {
                    "WBFS" -> {
                        require(head[8].toInt() in 9..20 && head[12].toInt() != 0) { "Invalid WBFS disc table" }
                        1L shl head[8].toInt()
                    }
                    "CISO" -> 0x8000L
                    "RVZ\u0001" -> 0x58L
                    else -> 0L
                }
            if (offset > 0) {
                // Android document providers may return a pipe with no seek/skip support.
                var remaining = (offset - head.size).toInt()
                val buffer = ByteArray(minOf(8192, remaining))
                while (remaining > 0) {
                    val length = minOf(remaining, buffer.size)
                    stream.readFully(buffer, 0, length)
                    remaining -= length
                }
                stream.readFully(head)
            }
            val id = String(head, 0, 6, Charsets.US_ASCII)
            require(id.matches(Regex("[A-Za-z0-9]{6}")) && java.nio.ByteBuffer.wrap(head).getInt(24) == 0x5d1c9ea3) {
                "Select an original Wii ISO, WBFS, CISO or RVZ disc"
            }
            return WiiDisc(id, head[6].toInt() and 255, head[7].toInt() and 255)
        }
    }
}
