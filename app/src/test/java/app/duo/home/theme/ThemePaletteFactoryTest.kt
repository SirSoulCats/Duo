package app.duo.home.theme

import androidx.compose.ui.graphics.Color
import app.duo.home.ui.theme.DuoPalette
import app.duo.home.ui.theme.ThemePaletteFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Схема должна быть контрастной и «не кислотной» при любом семени:
 * тема строится из одного цвета, и пользователь может выбрать вообще любой.
 */
class ThemePaletteFactoryTest {

    @Test
    fun `каждый пресет даёт контрастный текст на поверхности`() {
        DuoPalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val scheme = ThemePaletteFactory.fromPalette(palette, isDark = dark, amoled = false)
                val contrast = contrastRatio(scheme.onSurface, scheme.surface)
                assertTrue(
                    "Контраст ${palette.name} (dark=$dark) = $contrast, должен быть ≥ 4.5",
                    contrast >= 4.5,
                )
                val primaryContrast = contrastRatio(scheme.onPrimary, scheme.primary)
                assertTrue(
                    "Контраст текста на primary ${palette.name} (dark=$dark) = $primaryContrast",
                    primaryContrast >= 4.5,
                )
            }
        }
    }

    @Test
    fun `AMOLED делает surface абсолютно чёрным`() {
        val scheme = ThemePaletteFactory.fromPalette(DuoPalette.WARM_LATTE, isDark = true, amoled = true)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color.Black, scheme.background)
        assertNotEquals(Color.Black, scheme.surfaceContainer)
    }

    @Test
    fun `светлая и тёмная схемы различаются по светлоте`() {
        val light = ThemePaletteFactory.fromSeed(Color(0xFF2F6E7E), isDark = false, amoled = false)
        val dark = ThemePaletteFactory.fromSeed(Color(0xFF2F6E7E), isDark = true, amoled = false)
        assertTrue(luminance(light.surface) > luminance(dark.surface))
        assertTrue(luminance(light.primary) < luminance(dark.primary))
    }

    // ---------------------------------------------------------------- WCAG
    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(v: Float): Double {
            val c = v.toDouble()
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
