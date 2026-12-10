package app.duo.home.ui.home

import androidx.compose.ui.geometry.Offset
import app.duo.home.data.model.CoupleDoodle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DoodleLogicTest {
    @Test
    fun `doodle target is 400x250 widget-friendly`() {
        assertEquals(400, CoupleDoodle.WIDTH)
        assertEquals(250, CoupleDoodle.HEIGHT)
        assertEquals("coupleDoodle", CoupleDoodle.DOC_ID)
    }

    @Test
    fun `dot-matrix brush snaps a stroke to grid cells`() {
        val grid = 8f
        val single = dotCells(listOf(Offset(12f, 12f)), width = 2f, gridPx = grid)
        assertEquals(setOf(1 to 1), single)
        // Горизонтальный мазок от x=0 до x=40 по строке y≈4 — клетки 0..5 одной строки, без дыр.
        val line = dotCells(listOf(Offset(0f, 4f), Offset(40f, 4f)), width = 2f, gridPx = grid)
        assertEquals((0..5).map { it to 0 }.toSet(), line)
        // Толстая кисть задевает соседние клетки.
        val thick = dotCells(listOf(Offset(20f, 20f)), width = 16f, gridPx = grid)
        assertTrue(thick.size > 1 && (2 to 2) in thick && (1 to 2) in thick && (2 to 1) in thick)
    }

    @Test
    fun `nothing palette is white red black`() {
        assertEquals(3, DoodlePalette.nothing.size)
        assertEquals(3, DoodlePalette.widthsDp.size)
        assertEquals(8f, DoodlePalette.DOT_GRID)
    }
}
