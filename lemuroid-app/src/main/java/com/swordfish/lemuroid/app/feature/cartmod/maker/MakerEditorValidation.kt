package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * B2-15 data-validation surface: given editor state, produce exactly what B2-14's
 * packaging flow would refuse. The contract half is [MakerProjectContract.validate]
 * run verbatim over a project built from the editor state (map dimensions become the
 * contract grid); palette, tile-reference, target and size checks are reported
 * separately, with size limits taken from [MakerDeterministicPacker]'s own constants
 * and tile bytes at the GB 2bpp rate ([MakerTile.BYTES_PER_TILE]).
 */
data class MakerEditorState(
    val projectUuid: String,
    val title: String,
    val targetSystem: String,
    val tiles: List<MakerTile>,
    val map: MakerMapGrid,
)

data class MakerEditorValidationResult(
    val contractErrors: List<String>,
    val editorErrors: List<String>,
) {
    val allErrors: List<String> get() = contractErrors + editorErrors
    val isValid: Boolean get() = allErrors.isEmpty()
}

object MakerEditorValidation {
    /** GB / GBC are the only Maker targets (Cassia); no other backend exists yet. */
    val SUPPORTED_TARGETS = setOf("gb", "gbc")

    fun validate(state: MakerEditorState): MakerEditorValidationResult {
        val asProject =
            MakerProject(
                uuid = state.projectUuid,
                title = state.title,
                gridWidth = state.map.width,
                gridHeight = state.map.height,
                rules = emptyList(),
            )
        val contractErrors = MakerProjectContract.validate(asProject)

        val editorErrors = mutableListOf<String>()
        if (state.targetSystem !in SUPPORTED_TARGETS) {
            editorErrors += "targetSystem: '${state.targetSystem}' is not a supported Maker target (gb, gbc)"
        }
        state.tiles.forEachIndexed { index, tile ->
            if (tile.pixels.size != MakerTile.PIXEL_COUNT) {
                editorErrors += "tile $index: has ${tile.pixels.size} pixels, expected ${MakerTile.PIXEL_COUNT}"
            }
            val bad = tile.pixels.firstOrNull { it !in 0..MakerTile.MAX_PALETTE_INDEX }
            if (bad != null) editorErrors += "tile $index: palette index $bad outside 0..${MakerTile.MAX_PALETTE_INDEX}"
        }
        if (state.map.cells.size != state.map.width * state.map.height) {
            editorErrors += "map: cell count does not match dimensions"
        }
        val unknown = state.map.cells.firstOrNull { it != MakerMapGrid.EMPTY_CELL && it !in state.tiles.indices }
        if (unknown != null) editorErrors += "map: references unknown tile $unknown"
        if (state.tiles.size > MakerDeterministicPacker.MAX_ENTRIES) {
            editorErrors += "tiles: exceeds ${MakerDeterministicPacker.MAX_ENTRIES} packer entries"
        }
        val totalBytes = state.tiles.size * MakerTile.BYTES_PER_TILE + state.map.cells.size
        if (totalBytes > MakerDeterministicPacker.MAX_TOTAL_BYTES) {
            editorErrors += "size: $totalBytes bytes exceeds ${MakerDeterministicPacker.MAX_TOTAL_BYTES}"
        }
        return MakerEditorValidationResult(contractErrors, editorErrors)
    }
}
