package app.duo.home

import app.duo.home.core.theme.ColorMath
import app.duo.home.core.theme.DuoColorSchemeFactory
import app.duo.home.core.theme.DuoPalettes
import app.duo.home.domain.model.PaletteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun `hsl to argb produces expected pure colors`() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.hslToArgb(0f, 1f, 0.5f))
        assertEquals(0xFF00FF00.toInt(), ColorMath.hslToArgb(120f, 1f, 0.5f))
        assertEquals(0xFF0000FF.toInt(), ColorMath.hslToArgb(240f, 1f, 0.5f))
        assertEquals(0xFFFFFFFF.toInt(), ColorMath.hslToArgb(0f, 0f, 1f))
        assertEquals(0xFF000000.toInt(), ColorMath.hslToArgb(0f, 0f, 0f))
    }

    @Test
    fun `argb to hsl round trip keeps hue and saturation`() {
        val original = ColorMath.hslToArgb(37f, 0.62f, 0.48f)
        val hsl = ColorMath.argbToHsl(original)
        assertTrue("hue ${hsl[0]}", kotlin.math.abs(hsl[0] - 37f) < 2f)
        assertTrue("sat ${hsl[1]}", kotlin.math.abs(hsl[1] - 0.62f) < 0.03f)
        assertTrue("light ${hsl[2]}", kotlin.math.abs(hsl[2] - 0.48f) < 0.03f)
    }

    @Test
    fun `contrast of text on surface is readable in both schemes`() {
        PaletteId.presets.forEach { palette ->
            val seed = DuoPalettes.seedOf(palette, 0xFFC68A5B.toInt())

            val light = DuoColorSchemeFactory.tones(seed, dark = false)
            assertTrue(
                "light onSurface/$palette",
                ColorMath.contrastRatio(light.onSurface, light.surface) >= 7.0
            )
            assertTrue(
                "light onPrimary/$palette",
                ColorMath.contrastRatio(light.onPrimary, light.primary) >= 4.5
            )

            val dark = DuoColorSchemeFactory.tones(seed, dark = true, amoled = true)
            assertTrue(
                "dark onSurface/$palette",
                ColorMath.contrastRatio(dark.onSurface, dark.surface) >= 7.0
            )
            assertTrue(
                "dark primary/$palette",
                ColorMath.contrastRatio(dark.primary, dark.surface) >= 4.5
            )
        }
    }

    @Test
    fun `amoled scheme uses true black surfaces`() {
        val tones = DuoColorSchemeFactory.tones(0xFFC68A5B.toInt(), dark = true, amoled = true)
        assertEquals(0xFF000000.toInt(), tones.background)
        assertEquals(0xFF000000.toInt(), tones.surface)
    }
}
