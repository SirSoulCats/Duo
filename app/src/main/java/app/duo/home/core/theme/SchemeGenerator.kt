package app.duo.home.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.duo.home.domain.model.PalettePreset
import kotlin.math.PI

/**
 * Генератор гармоничных Material 3 схем из одного seed-цвета
 * (своё «Material You» без облака: OKLab + полярные координаты).
 */
object SchemeGenerator {

    fun schemeFor(paletteId: String, customColorArgb: Long?, dark: Boolean): ColorScheme {
        val preset = PalettePreset.byId(paletteId)
        val seed = if (paletteId == PalettePreset.CUSTOM_ID && customColorArgb != null) {
            customColorArgb
        } else {
            preset?.seed ?: PalettePreset.LATTE.seed
        }
        return scheme(seed, dark, preset?.mono == true)
    }

    fun scheme(seedArgb: Long, dark: Boolean, mono: Boolean): ColorScheme {
        val hue = ColorMath.hueOf(seedArgb)
        val base = ColorMath.labOf(seedArgb)
        val chroma = if (mono) 0.145 else base.chroma.coerceIn(0.075, 0.175)

        // Роли: (светлота, хроматичность, поворот тона в радианах)
        fun c(l: Double, ch: Double, hueShiftDeg: Double = 0.0): Color {
            val rgb = ColorMath.polar(l, ch, hue + hueShiftDeg * PI / 180.0)
            return Color(rgb[0], rgb[1], rgb[2])
        }

        fun neutral(l: Double): Color {
            val ch = if (mono) 0.0 else 0.012
            return c(l, ch, 20.0)
        }

        return if (!dark) {
            lightColorScheme(
                primary = c(0.52, chroma),
                onPrimary = Color.White,
                primaryContainer = c(0.90, chroma * 0.42),
                onPrimaryContainer = c(0.24, chroma * 0.95),
                secondary = c(0.55, chroma * 0.55, 38.0),
                onSecondary = Color.White,
                secondaryContainer = c(0.91, chroma * 0.35, 38.0),
                onSecondaryContainer = c(0.27, chroma * 0.55, 38.0),
                tertiary = c(0.55, chroma * 0.72, 82.0),
                onTertiary = Color.White,
                tertiaryContainer = c(0.91, chroma * 0.42, 82.0),
                onTertiaryContainer = c(0.27, chroma * 0.7, 82.0),
                error = Color(0xFFBA1A1A),
                onError = Color.White,
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF410002),
                background = neutral(0.975),
                onBackground = neutral(0.21),
                surface = neutral(0.975),
                onSurface = neutral(0.21),
                surfaceVariant = neutral(0.915),
                onSurfaceVariant = neutral(0.38),
                surfaceContainerLowest = neutral(0.995),
                surfaceContainerLow = neutral(0.965),
                surfaceContainer = neutral(0.945),
                surfaceContainerHigh = neutral(0.925),
                surfaceContainerHighest = neutral(0.905),
                outline = neutral(0.52),
                outlineVariant = neutral(0.82),
                inverseSurface = neutral(0.26),
                inverseOnSurface = neutral(0.96),
                inversePrimary = c(0.80, chroma * 0.8),
                surfaceTint = c(0.52, chroma),
                scrim = Color.Black,
            )
        } else {
            darkColorScheme(
                primary = c(0.74, chroma * 0.85),
                onPrimary = c(0.18, chroma * 0.9),
                primaryContainer = c(0.30, chroma * 0.9),
                onPrimaryContainer = c(0.88, chroma * 0.5),
                secondary = c(0.76, chroma * 0.5, 38.0),
                onSecondary = c(0.20, chroma * 0.5, 38.0),
                secondaryContainer = c(0.31, chroma * 0.55, 38.0),
                onSecondaryContainer = c(0.89, chroma * 0.35, 38.0),
                tertiary = c(0.76, chroma * 0.62, 82.0),
                onTertiary = c(0.20, chroma * 0.6, 82.0),
                tertiaryContainer = c(0.31, chroma * 0.7, 82.0),
                onTertiaryContainer = c(0.89, chroma * 0.4, 82.0),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005),
                errorContainer = Color(0xFF93000A),
                onErrorContainer = Color(0xFFFFDAD6),
                background = neutral(0.115),
                onBackground = neutral(0.90),
                surface = neutral(0.115),
                onSurface = neutral(0.90),
                surfaceVariant = neutral(0.185),
                onSurfaceVariant = neutral(0.78),
                surfaceContainerLowest = neutral(0.075),
                surfaceContainerLow = neutral(0.125),
                surfaceContainer = neutral(0.155),
                surfaceContainerHigh = neutral(0.185),
                surfaceContainerHighest = neutral(0.22),
                outline = neutral(0.58),
                outlineVariant = neutral(0.30),
                inverseSurface = neutral(0.88),
                inverseOnSurface = neutral(0.16),
                inversePrimary = c(0.50, chroma),
                surfaceTint = c(0.74, chroma * 0.85),
                scrim = Color.Black,
            )
        }
    }

    /** AMOLED: глубокие нейтральные поверхности заменяем чистым чёрным. */
    fun toAmoled(scheme: ColorScheme): ColorScheme = scheme.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF080808),
        surfaceContainer = Color(0xFF0D0D0D),
        surfaceContainerHigh = Color(0xFF121212),
        surfaceContainerHighest = Color(0xFF171717),
        surfaceVariant = Color(0xFF141414),
    )
}
