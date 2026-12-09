package app.duo.home

import app.duo.home.core.theme.CozyPreset
import app.duo.home.core.theme.contrastRatio
import app.duo.home.core.theme.hslToRgb
import app.duo.home.core.theme.rgbToHsl
import app.duo.home.core.theme.schemeTokensFromSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Уютный генератор палитры: для всех 8 пресетов проверяем читаемость
 * (WCAG AA: основной текст ≥ 7:1, акцентный ≥ 4.5:1) и поведение AMOLED.
 */
class ColorSchemeFromSeedTest {

    private val presets = CozyPreset.entries

    @Test
    fun `dark schemes keep primary and text readable`() {
        presets.forEach { preset ->
            val tokens = schemeTokensFromSeed(preset.seedRgb, dark = true)
            val primaryRatio = contrastRatio(tokens.primary, tokens.background)
            val textRatio = contrastRatio(tokens.onBackground, tokens.background)
            assertTrue(
                "${preset.label}: акцент на фоне = $primaryRatio < 4.5",
                primaryRatio >= 4.5f
            )
            assertTrue(
                "${preset.label}: текст на фоне = $textRatio < 7",
                textRatio >= 7f
            )
        }
    }

    @Test
    fun `light schemes keep primary and text readable`() {
        presets.forEach { preset ->
            val tokens = schemeTokensFromSeed(preset.seedRgb, dark = false)
            val primaryRatio = contrastRatio(tokens.primary, tokens.background)
            val textRatio = contrastRatio(tokens.onBackground, tokens.background)
            assertTrue(
                "${preset.label}: акцент на фоне = $primaryRatio < 4.5",
                primaryRatio >= 4.5f
            )
            assertTrue(
                "${preset.label}: текст на фоне = $textRatio < 7",
                textRatio >= 7f
            )
        }
    }

    @Test
    fun `amoled scheme uses pure black`() {
        val tokens = schemeTokensFromSeed(CozyPreset.SAGE_FOREST.seedRgb, dark = true, amoled = true)
        assertEquals(0xFF000000.toInt(), tokens.background)
        assertEquals(0xFF000000.toInt(), tokens.surface)
    }

    @Test
    fun `every preset produces a distinct accent`() {
        val accents = presets.map { schemeTokensFromSeed(it.seedRgb, dark = false).primary }
        assertEquals("Акценты пресетов должны различаться", presets.size, accents.distinct().size)
    }

    @Test
    fun `hsl roundtrip is stable`() {
        presets.forEach { preset ->
            val hsl = rgbToHsl(preset.seedRgb)
            val again = hslToRgb(hsl.hue, hsl.saturation, hsl.lightness)
            fun channel(rgb: Int, shift: Int) = (rgb shr shift) and 0xFF
            assertTrue(
                "${preset.label}: red ${channel(preset.seedRgb, 16)} vs ${channel(again, 16)}",
                kotlin.math.abs(channel(preset.seedRgb, 16) - channel(again, 16)) <= 2
            )
            assertTrue(
                "${preset.label}: green ${channel(preset.seedRgb, 8)} vs ${channel(again, 8)}",
                kotlin.math.abs(channel(preset.seedRgb, 8) - channel(again, 8)) <= 2
            )
            assertTrue(
                "${preset.label}: blue ${channel(preset.seedRgb, 0)} vs ${channel(again, 0)}",
                kotlin.math.abs(channel(preset.seedRgb, 0) - channel(again, 0)) <= 2
            )
        }
    }
}
