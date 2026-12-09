package app.duo.home.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun `oklab roundtrip preserves srgb channels`() {
        val colors = listOf(
            intArrayOf(180, 85, 45),
            intArrayOf(255, 0, 0),
            intArrayOf(10, 10, 10),
            intArrayOf(240, 230, 220),
        )
        for (rgb in colors) {
            val lab = ColorMath.toOklab(rgb[0], rgb[1], rgb[2])
            val back = ColorMath.fromOklab(lab)
            for (i in 0..2) {
                assertEquals("канал $i цвета ${rgb.toList()}", rgb[i], back[i], 2.0)
            }
        }
    }

    @Test
    fun `relative luminance orders light above dark`() {
        val white = 0xFFFFFFFF
        val black = 0xFF000000
        assertTrue(ColorMath.relativeLuminance(white) > ColorMath.relativeLuminance(black) + 0.5)
    }

    @Test
    fun `polar keeps requested lightness`() {
        val rgb = ColorMath.polar(0.5, 0.12, 1.2)
        val lab = ColorMath.toOklab(rgb[0], rgb[1], rgb[2])
        assertEquals(0.5, lab.l, 0.02)
    }

    @Test
    fun `pack and unpack agree`() {
        val argb = 0xFFB4552DL
        val rgb = ColorMath.unpack(argb)
        assertEquals(0xB4, rgb[0])
        assertEquals(0x55, rgb[1])
        assertEquals(0x2D, rgb[2])
        assertEquals(argb, ColorMath.pack(rgb))
    }
}
