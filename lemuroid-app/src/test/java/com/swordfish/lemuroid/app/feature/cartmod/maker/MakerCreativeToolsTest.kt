package com.swordfish.lemuroid.app.feature.cartmod.maker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MakerCreativeToolsTest {
    private val uuid = "11111111-1111-1111-1111-111111111111"

    @Test
    fun tileEditsValidateBoundsAndPalette() {
        val editor = MakerTileEditor()
        assertTrue(editor.setPixel(0, 0, 3).accepted)
        val before = editor.tile
        assertFalse(editor.setPixel(8, 0, 1).accepted)
        assertFalse(editor.setPixel(0, 0, 4).accepted)
        assertEquals(before, editor.tile)
    }

    @Test
    fun tileUndoRedoAndBoundedHistory() {
        val editor = MakerTileEditor()
        editor.fill(2)
        editor.setPixel(0, 0, 1)
        assertTrue(editor.undo())
        assertTrue(editor.tile.pixels.all { it == 2 })
        assertTrue(editor.redo())
        assertEquals(1, editor.tile.pixel(0, 0))

        val deep = MakerTileEditor()
        repeat(100) { deep.setPixel(it % 8, (it / 8) % 8, 1) }
        var undos = 0
        while (deep.undo()) undos++
        assertEquals(MakerEditHistory.MAX_DEPTH, undos)
    }

    @Test
    fun mapPlacementValidatesBoundsAndTileExistence() {
        val editor = MakerMapEditor(4, 3)
        assertTrue(editor.place(1, 1, 0, tileCount = 1).accepted)
        val before = editor.grid
        assertFalse(editor.place(0, 0, 1, tileCount = 1).accepted)
        assertFalse(editor.place(4, 0, 0, tileCount = 1).accepted)
        assertEquals(before, editor.grid)
        assertTrue(editor.undo())
        assertEquals(MakerMapGrid.EMPTY_CELL, editor.grid.cell(1, 1))
    }

    @Test
    fun validationSurfaceMatchesContractAndFlagsEditorErrors() {
        val state =
            MakerEditorState(
                projectUuid = uuid,
                title = "Fixture",
                targetSystem = "gbc",
                tiles = listOf(MakerTile()),
                map = MakerMapGrid(4, 3, List(12) { if (it == 5) 0 else -1 }),
            )
        assertTrue(MakerEditorValidation.validate(state).isValid)

        val wide = state.copy(map = MakerMapGrid(300, 3, List(900) { -1 }))
        assertEquals(
            MakerProjectContract.validate(MakerProjectContract.newProject(uuid, "Fixture", 300, 3)),
            MakerEditorValidation.validate(wide).contractErrors,
        )
        val gba = state.copy(targetSystem = "gba")
        assertTrue(MakerEditorValidation.validate(gba).editorErrors.any { it.contains("gba") })
    }

    @Test
    fun codecRoundTripsEditorState() {
        val editor = MakerTileEditor()
        editor.setPixel(2, 3, 3)
        val state =
            MakerEditorState(
                projectUuid = uuid,
                title = "Fixture",
                targetSystem = "gb",
                tiles = listOf(editor.tile, MakerTile()),
                map = MakerMapGrid(2, 2, listOf(0, -1, 1, -1)),
            )
        assertEquals(state, MakerEditorCodec.decode(MakerEditorCodec.encode(state)))
    }
}
