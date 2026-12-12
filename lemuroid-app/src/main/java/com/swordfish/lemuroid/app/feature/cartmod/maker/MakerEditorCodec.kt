package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * B2-15 editor-state codec, in the same bounded line format style as B2-14's
 * [MakerStudioCodec] (format header, strict decode), so the studio can persist
 * editor state alongside project state. A tile row is one line of single-digit
 * palette indices; a map row is comma-separated tile references (-1 = empty).
 */
object MakerEditorCodec {
    const val FORMAT_HEADER = "cartdeck.maker.editor/1"

    fun encode(state: MakerEditorState): String {
        val lines = mutableListOf(FORMAT_HEADER)
        lines += "project\t${state.projectUuid}\t${escape(state.title)}\t${escape(state.targetSystem)}"
        lines += "tiles\t${state.tiles.size}"
        for (tile in state.tiles) {
            require(tile.pixels.size == MakerTile.PIXEL_COUNT) { "Tile has wrong pixel count" }
            require(tile.pixels.all { it in 0..9 }) { "Palette index not encodable" }
            lines += tile.pixels.joinToString("") { it.toString() }
        }
        lines += "map\t${state.map.width}\t${state.map.height}"
        for (y in 0 until state.map.height) {
            val row = (0 until state.map.width).map { x -> state.map.cell(x, y) }
            lines += row.joinToString(",")
        }
        lines += "end"
        return lines.joinToString("\n")
    }

    fun decode(text: String): MakerEditorState {
        val lines = text.split("\n")
        require(lines.firstOrNull() == FORMAT_HEADER) { "Unknown maker editor format" }
        require(lines.lastOrNull() == "end") { "Truncated maker editor data" }
        var index = 1

        val projectFields = lines[index++].split("\t")
        require(projectFields.size == 4 && projectFields[0] == "project") { "Malformed project line" }

        val tileFields = lines[index++].split("\t")
        require(tileFields.size == 2 && tileFields[0] == "tiles") { "Malformed tiles line" }
        val tileCount = tileFields[1].toInt()
        val tiles = mutableListOf<MakerTile>()
        repeat(tileCount) {
            val row = lines[index++]
            require(row.length == MakerTile.PIXEL_COUNT) { "Malformed tile row" }
            tiles += MakerTile(row.map { it.digitToInt() })
        }

        val mapFields = lines[index++].split("\t")
        require(mapFields.size == 3 && mapFields[0] == "map") { "Malformed map line" }
        val width = mapFields[1].toInt()
        val height = mapFields[2].toInt()
        val cells = mutableListOf<Int>()
        repeat(height) {
            val row = lines[index++].split(",")
            require(row.size == width) { "Malformed map row" }
            cells += row.map { it.toInt() }
        }
        require(index == lines.size - 1) { "Trailing maker editor data" }
        return MakerEditorState(
            projectUuid = projectFields[1],
            title = unescape(projectFields[2]),
            targetSystem = unescape(projectFields[3]),
            tiles = tiles,
            map = MakerMapGrid(width, height, cells),
        )
    }

    private fun escape(value: String): String =
        value
            .replace("%", "%25")
            .replace("\t", "%09")
            .replace("\n", "%0A")
            .replace("\r", "%0D")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < value.length) {
            if (value[index] == '%' && index + 2 <= value.lastIndex) {
                when (value.substring(index + 1, index + 3)) {
                    "25" -> out.append('%')
                    "09" -> out.append('\t')
                    "0A" -> out.append('\n')
                    "0D" -> out.append('\r')
                    else -> out.append(value[index])
                }
                index += 3
            } else {
                out.append(value[index])
                index++
            }
        }
        return out.toString()
    }
}
