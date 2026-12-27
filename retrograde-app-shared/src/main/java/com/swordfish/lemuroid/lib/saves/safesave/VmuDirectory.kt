package com.swordfish.lemuroid.lib.saves.safesave

/** Standard 200-block Dreamcast VMU. Directory slots run down from block 253.
 * A repair is allowed only for a single unambiguous save with a matching original VMS CRC.
 */
object VmuDirectory {
    private const val BLOCK = 512
    private const val FAT = 254 * BLOCK
    private const val ROOT = 255 * BLOCK
    private const val FREE = 0xfffc
    private const val END = 0xfffa
    private const val CAPACITY = 200
    private const val LAST_PHASE = 192

    data class Report(val label: String, val repair: ByteArray? = null)

    private fun ByteArray.word(i: Int) = (this[i].toInt() and 255) or ((this[i + 1].toInt() and 255) shl 8)

    private fun ByteArray.name(
        i: Int,
        length: Int,
    ) = String(this, i, length, Charsets.US_ASCII).trim(' ', '\u0000').filter { it in ' '..'~' }

    fun inspect(card: ByteArray): Report {
        if (card.size != 256 * BLOCK || (0..15).any { card[ROOT + it].toInt() != 0x55 } ||
            card.word(ROOT + 70) != 254 || card.word(ROOT + 72) != 1 || card.word(ROOT + 74) != 253 ||
            card.word(ROOT + 76) != 13 || card.word(ROOT + 80) != CAPACITY
        ) {
            return Report("Nonstandard VMU")
        }
        val entries = (241 * BLOCK until FAT step 32).filter { card[it].toInt() != 0 }
        if (entries.isEmpty()) return Report("No directory entries")
        if (entries.size > 1) {
            val names = entries.take(3).joinToString(" · ") { card.name(it + 4, 12) }
            return Report("${entries.size} entries · $names")
        }
        val dir = entries.single()
        val file = card.name(dir + 4, 12)
        val first = card.word(dir + 2)
        val blocks = card.word(dir + 24)
        if (card[dir].toInt() != 0x33 || first !in 0 until CAPACITY || blocks !in 1..(first + 1) ||
            card.word(dir + 26) != 0 || file.isBlank()
        ) {
            return Report(file.ifBlank { "Unrecognised directory entry" })
        }
        val title = card.name(first * BLOCK + 16, 32).ifBlank { card.name(first * BLOCK, 16) }
        val label = listOf(title, file).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        val last = first - blocks + 1
        var missing = false
        val payload = ByteArray(blocks * BLOCK)
        for (block in 0 until CAPACITY) {
            val link = card.word(FAT + 2 * block)
            if (block !in last..first) {
                if (link != FREE) return Report(label)
                continue
            }
            card.copyInto(payload, (first - block) * BLOCK, block * BLOCK, (block + 1) * BLOCK)
            if (link != next(block, last)) {
                if (block < LAST_PHASE || link != FREE) return Report(label)
                missing = true
            }
        }
        if (!missing) return Report(label)
        if (!verified(payload, blocks)) return Report("$label · Checksum not verified")
        val repaired = card.copyOf()
        for (block in maxOf(last, LAST_PHASE)..first) {
            val offset = FAT + block * 2
            val link = next(block, last)
            repaired[offset] = link.toByte()
            repaired[offset + 1] = (link ushr 8).toByte()
        }
        return Report(label, repaired)
    }

    private fun next(
        block: Int,
        last: Int,
    ) = if (block == last) END else block - 1

    private fun verified(
        data: ByteArray,
        blocks: Int,
    ): Boolean {
        val icons = data.word(64)
        if (icons > 3 || data.word(74) > 1) return false
        val eye = intArrayOf(0, 8064, 4544, 2048).getOrNull(data.word(68)) ?: return false
        val length = data.word(72) + (data.word(74) shl 16)
        val size = 128 + icons * BLOCK + eye + length
        if (length == 0 || size !in ((blocks - 1) * BLOCK + 1)..data.size) return false
        var crc = 0
        for (index in 0 until size) {
            if (index !in 70..71) crc = crc xor ((data[index].toInt() and 255) shl 8)
            repeat(8) {
                crc = ((crc shl 1) xor if (crc and 0x8000 != 0) 0x1021 else 0) and 65535
            }
        }
        return crc == data.word(70)
    }
}
