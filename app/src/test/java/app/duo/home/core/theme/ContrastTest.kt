package app.duo.home.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** P3-15: уровни контраста Material You пост-обработкой (Contrast.kt). */
class ContrastTest {

    private fun delta(s: ColorScheme): Float = abs(s.background.luminance() - s.onBackground.luminance())

    @Test
    fun `level 0 returns the scheme unchanged`() {
        val base = lightColorScheme()
        val out = base.withContrastLevel(0f)
        assertEquals(base.background, out.background)
        assertEquals(base.onBackground, out.onBackground)
        assertEquals(base.surfaceContainer, out.surfaceContainer)
    }

    @Test
    fun `high contrast increases light background delta`() {
        val base = lightColorScheme()
        assertTrue(delta(base.withContrastLevel(1f)) > delta(base))
    }

    @Test
    fun `high contrast increases dark background delta`() {
        val base = darkColorScheme()
        assertTrue(delta(base.withContrastLevel(1f)) > delta(base))
    }

    @Test
    fun `negative level keeps the scheme unchanged`() {
        val base = lightColorScheme()
        val out = base.withContrastLevel(-1f)
        assertEquals(base.background, out.background)
        assertEquals(base.onBackground, out.onBackground)
    }

    @Test
    fun `level above 1 behaves like high`() {
        val base = lightColorScheme()
        assertEquals(base.withContrastLevel(1f).background, base.withContrastLevel(5f).background)
    }
}
