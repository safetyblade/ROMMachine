package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * B2-15 tile / pattern editor model for the Maker studio. Pure host-side logic for the
 * GB / GBC targets only: a fixed 8x8 tile (the GB tile shape) whose pixels are 2-bit
 * palette indices (0..3, the GB/GBC colour-index range). Every edit is validated before
 * it lands — an out-of-bounds coordinate or a palette overflow is rejected with a
 * reason and the tile is left unchanged.
 */
data class MakerTile(
    val pixels: List<Int> = List(PIXEL_COUNT) { 0 },
) {
    fun pixel(
        x: Int,
        y: Int,
    ): Int = pixels[y * TILE_SIZE + x]

    companion object {
        const val TILE_SIZE = 8
        const val PIXEL_COUNT = TILE_SIZE * TILE_SIZE
        const val MAX_PALETTE_INDEX = 3
        const val BYTES_PER_TILE = 16

        fun blank() = MakerTile()
    }
}

class MakerTileEditor(
    initial: MakerTile = MakerTile.blank(),
) {
    var tile: MakerTile = initial
        private set

    private val history = MakerEditHistory<MakerTile>()

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun setPixel(
        x: Int,
        y: Int,
        paletteIndex: Int,
    ): MakerEditResult {
        validateCoordinates(x, y)?.let { return MakerEditResult.rejected(it) }
        validatePalette(paletteIndex)?.let { return MakerEditResult.rejected(it) }
        val next = tile.pixels.toMutableList()
        next[y * MakerTile.TILE_SIZE + x] = paletteIndex
        return apply(MakerTile(next))
    }

    fun clearPixel(
        x: Int,
        y: Int,
    ): MakerEditResult = setPixel(x, y, 0)

    fun fill(paletteIndex: Int): MakerEditResult {
        validatePalette(paletteIndex)?.let { return MakerEditResult.rejected(it) }
        return apply(MakerTile(List(MakerTile.PIXEL_COUNT) { paletteIndex }))
    }

    fun clear(): MakerEditResult = apply(MakerTile.blank())

    fun undo(): Boolean {
        val previous = history.undo(tile) ?: return false
        tile = previous
        return true
    }

    fun redo(): Boolean {
        val next = history.redo(tile) ?: return false
        tile = next
        return true
    }

    private fun apply(next: MakerTile): MakerEditResult {
        history.record(tile)
        tile = next
        return MakerEditResult.ACCEPTED
    }

    private fun validateCoordinates(
        x: Int,
        y: Int,
    ): String? =
        if (x !in 0 until MakerTile.TILE_SIZE || y !in 0 until MakerTile.TILE_SIZE) {
            "pixel: ($x, $y) outside ${MakerTile.TILE_SIZE}x${MakerTile.TILE_SIZE} tile"
        } else {
            null
        }

    private fun validatePalette(paletteIndex: Int): String? =
        if (paletteIndex !in 0..MakerTile.MAX_PALETTE_INDEX) {
            "palette: index $paletteIndex outside 0..${MakerTile.MAX_PALETTE_INDEX}"
        } else {
            null
        }
}
