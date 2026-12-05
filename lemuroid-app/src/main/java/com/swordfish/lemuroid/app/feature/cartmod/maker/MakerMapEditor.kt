package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * B2-15 map editor model: placing tile references on a bounded map grid. Map dimensions
 * are bounded by the MK-N01 contract's own grid limit ([MakerProjectContract.MAX_GRID_DIMENSION]);
 * a placement outside the grid or referencing a tile that does not exist in the tile set
 * is rejected with a reason and the map is left unchanged. GB / GBC targets only.
 */
data class MakerMapGrid(
    val width: Int,
    val height: Int,
    val cells: List<Int> = List(width * height) { EMPTY_CELL },
) {
    fun cell(
        x: Int,
        y: Int,
    ): Int = cells[y * width + x]

    companion object {
        const val EMPTY_CELL = -1
    }
}

class MakerMapEditor(
    width: Int,
    height: Int,
    initial: MakerMapGrid = MakerMapGrid(width, height),
) {
    var grid: MakerMapGrid = initial
        private set

    private val history = MakerEditHistory<MakerMapGrid>()

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun place(
        x: Int,
        y: Int,
        tileIndex: Int,
        tileCount: Int,
    ): MakerEditResult {
        validateCoordinates(x, y)?.let { return MakerEditResult.rejected(it) }
        if (tileIndex !in 0 until tileCount) {
            return MakerEditResult.rejected("tile: index $tileIndex does not exist in a set of $tileCount tiles")
        }
        val next = grid.cells.toMutableList()
        next[y * grid.width + x] = tileIndex
        return apply(MakerMapGrid(grid.width, grid.height, next))
    }

    fun clearCell(
        x: Int,
        y: Int,
    ): MakerEditResult {
        validateCoordinates(x, y)?.let { return MakerEditResult.rejected(it) }
        val next = grid.cells.toMutableList()
        next[y * grid.width + x] = MakerMapGrid.EMPTY_CELL
        return apply(MakerMapGrid(grid.width, grid.height, next))
    }

    fun undo(): Boolean {
        val previous = history.undo(grid) ?: return false
        grid = previous
        return true
    }

    fun redo(): Boolean {
        val next = history.redo(grid) ?: return false
        grid = next
        return true
    }

    private fun apply(next: MakerMapGrid): MakerEditResult {
        history.record(grid)
        grid = next
        return MakerEditResult.ACCEPTED
    }

    private fun validateCoordinates(
        x: Int,
        y: Int,
    ): String? =
        if (x !in 0 until grid.width || y !in 0 until grid.height) {
            "map: ($x, $y) outside ${grid.width}x${grid.height} map"
        } else {
            null
        }
}
