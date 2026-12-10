package app.duo.home.core.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemeGeneratorTest {

    @Test
    fun `hsl round trip keeps hue`() {
        val seed = Color(0xFFC58B5B)
        val (h, s, l) = SchemeGenerator.colorToHsl(seed)
        val back = SchemeGenerator.hslToColor(h, s, l)
        assertEquals(seed.red, back.red, 0.01f)
        assertEquals(seed.green, back.green, 0.01f)
        assertEquals(seed.blue, back.blue, 0.01f)
    }

    @Test
    fun `tones get lighter`() {
        val palette = SchemeGenerator.TonalPalette(hue = 30f, saturation = 0.5f)
        val t10 = palette.tone(10)
        val t50 = palette.tone(50)
        val t90 = palette.tone(90)
        assertTrue(t10.luminance() < t50.luminance())
        assertTrue(t50.luminance() < t90.luminance())
    }

    @Test
    fun `light and dark schemes differ in surfaces`() {
        val light = SchemeGenerator.fromSeed(Color(0xFF6B8F71), dark = false, amoled = false)
        val dark = SchemeGenerator.fromSeed(Color(0xFF6B8F71), dark = true, amoled = false)
        assertTrue(light.background.luminance() > 0.8f)
        assertTrue(dark.background.luminance() < 0.1f)
    }

    @Test
    fun `amoled uses pure black background`() {
        val amoled = SchemeGenerator.fromSeed(Color(0xFF8B7BB8), dark = true, amoled = true)
        assertEquals(Color.Black, amoled.background)
        assertEquals(Color.Black, amoled.surface)
    }

    @Test
    fun `nothing scheme is graphite and achromatic except error`() {
        val nothing = SchemeGenerator.nothing(dark = true)
        // Графит, а не чистый чёрный: заметно темнее карточек, но не #000.
        assertEquals(Color(0xFF171717), nothing.background)
        assertTrue(nothing.background.luminance() > 0.05f)
        assertTrue(nothing.surfaceContainerLow.luminance() > nothing.background.luminance())
        // Красный — только сигнальный (error); tertiary ахроматический, чтобы интерфейс не «краснел».
        assertEquals(Color(0xFFD71921), nothing.error)
        assertEquals(nothing.tertiary.red, nothing.tertiary.green, 0.001f)
        assertEquals(nothing.tertiary.green, nothing.tertiary.blue, 0.001f)
    }

    private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
}
