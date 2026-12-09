package app.duo.home.core.theme

import androidx.compose.ui.graphics.toArgb
import app.duo.home.domain.model.PalettePreset
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemeGeneratorTest {

    private fun luminance(color: androidx.compose.ui.graphics.Color): Double =
        ColorMath.relativeLuminance(color.toArgb().toLong() and 0xFFFFFFFFL)

    @Test
    fun `light scheme has readable text on containers`() {
        val scheme = SchemeGenerator.scheme(0xFFB4552D, dark = false, mono = false)
        assertTrue(luminance(scheme.onPrimary) > luminance(scheme.primary) + 0.3)
        assertTrue(luminance(scheme.onPrimaryContainer) < luminance(scheme.primaryContainer) - 0.3)
        assertTrue(luminance(scheme.onSurface) < luminance(scheme.surface) - 0.3)
    }

    @Test
    fun `dark scheme keeps bright text on deep surfaces`() {
        val scheme = SchemeGenerator.scheme(0xFF6E9455, dark = true, mono = false)
        assertTrue(luminance(scheme.onSurface) > luminance(scheme.surface) + 0.3)
        assertTrue(luminance(scheme.background) < 0.1)
    }

    @Test
    fun `mono palette keeps neutral surfaces neutral`() {
        val scheme = SchemeGenerator.scheme(PalettePreset.NOTHING_MONO.seed, dark = true, mono = true)
        val surfaceLab = ColorMath.labOf(scheme.surfaceContainer.toArgb().toLong() and 0xFFFFFFFFL)
        assertTrue("хроматичность нейтралей мала: ${surfaceLab.chroma}", surfaceLab.chroma < 0.02)
    }

    @Test
    fun `amoled override paints pure black surfaces`() {
        val light = SchemeGenerator.scheme(0xFF7A6BB4, dark = true, mono = false)
        val amoled = SchemeGenerator.toAmoled(light)
        assertTrue(amoled.background == androidx.compose.ui.graphics.Color.Black)
        assertTrue(amoled.surface == androidx.compose.ui.graphics.Color.Black)
    }

    @Test
    fun `custom seed generates both schemes`() {
        val light = SchemeGenerator.schemeFor(PalettePreset.CUSTOM_ID, 0xFF123456, dark = false)
        val dark = SchemeGenerator.schemeFor(PalettePreset.CUSTOM_ID, 0xFF123456, dark = true)
        assertTrue(luminance(light.surface) > luminance(dark.surface))
    }
}
