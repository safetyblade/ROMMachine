package com.swordfish.lemuroid.app.shared.game.viewmodel

/** Pinned Flycast 1b7c7d63b, mcfg_SerializeDevices and maple_sega_vmu::serialize.
 * Never rewrite a state or card. Leave unknown layouts and manual slots alone.
 */
internal object FlycastResume {
    private const val ROOT = 255 * 512
    private const val CARD = 256 * 512
    private const val EMPTY = 10
    private const val VMU = 1
    private const val PAD = 0

    // Verified against the packaged ARM64 core. Do not search guest RAM for card-like data.
    private const val DMA_SIZE_OFFSET = 2_274_418

    fun conflict(
        state: ByteArray,
        image: ByteArray,
    ): String? {
        if (image.size != CARD || !formatted(image, ROOT)) return null
        val first = firstDevice(state) ?: return null
        if (missingCard(state, first)) return "no-vmu"
        if (state[first].toInt() != VMU || state[first + 1].toInt() != 0) return null
        val flash = first + 2
        if (!formatted(state, flash + ROOT)) return null
        for (offset in image.indices) {
            if (state[flash + offset] != image[offset]) return "different-vmu"
        }
        return null
    }

    private fun firstDevice(state: ByteArray): Int? {
        val data = java.nio.ByteBuffer.wrap(state).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        if (state.size < DMA_SIZE_OFFSET + CARD + 128 || data.getInt(0) != 0x356) return null
        // gdrom::serialize writes variable length DMA bytes and PIO words, then 63 bytes of registers.
        val dma = data.getInt(DMA_SIZE_OFFSET)
        if (dma !in 0..(2352 * 16)) return null
        val pio = data.getInt(DMA_SIZE_OFFSET + 12 + dma)
        if (pio !in 0..32768) return null
        var offset = DMA_SIZE_OFFSET + 16 + dma + 2 * pio + 63
        // mcfg_SerializeDevices stores two flags followed by address/word-count/data entries.
        if (state[offset].toInt() !in 0..1 || state[offset + 1].toInt() !in 0..1) return null
        val pending = data.getInt(offset + 2)
        if (pending !in 0..256) return null
        offset += 6
        repeat(pending) {
            if (offset > state.size - 8) return null
            val words = data.getInt(offset + 4)
            if (words !in 0..1024) return null
            offset += 8 + words * 4
        }
        return offset.takeIf { it <= state.size - CARD - 2 }
    }

    private fun formatted(
        data: ByteArray,
        root: Int,
    ): Boolean =
        (0 until 16).all { data[root + it].toInt() == 0x55 } &&
            data[root + 70].toInt() == -2 && data[root + 71].toInt() == 0 &&
            data[root + 72].toInt() == 1 && data[root + 73].toInt() == 0

    // Exact single-controller record reproduced with the ARM64 core. MDT_None has no player byte.
    private fun missingCard(
        state: ByteArray,
        start: Int,
    ): Boolean =
        state[start + 5].toInt() == PAD && state[start + 6].toInt() == 0 &&
            (0..4).all { state[start + it].toInt() == EMPTY } &&
            (7..24).all { state[start + it].toInt() == EMPTY }
}
