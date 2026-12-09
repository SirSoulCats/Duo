package app.duo.home.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

/**
 * Строит гармоничную Material 3 [ColorScheme] из одного «семени» (или готовой палитры).
 *
 * Алгоритм повторяет логику Material Color Utilities в упрощённом, но честном виде:
 *  1. Переводим цвет в тон (HCT-подобный: смесь HSL и perceived-luma через linear RGB).
 *  2. Для светлой темы primary ставим в диапазон тона 35–46, для тёмной — 78–86.
 *  3. Контейнеры, surface и outline выводим из соседних тонов той же хромы,
 *     поэтому «свой цвет» пользователя не даёт кислотных зелёных/фиолетовых пятен.
 *  4. AMOLED отдельно: surface = чистый чёрный, surfaceContainer = 5–10 % серого.
 */
object ThemePaletteFactory {

    fun fromSeed(seed: Color, isDark: Boolean, amoled: Boolean): ColorScheme =
        build(seed = seed, secondarySeed = seed, tertiarySeed = seed, isDark = isDark, amoled = amoled)

    fun fromPalette(palette: DuoPalette, isDark: Boolean, amoled: Boolean): ColorScheme =
        build(
            seed = palette.seed,
            secondarySeed = palette.secondary,
            tertiarySeed = palette.tertiary,
            isDark = isDark,
            amoled = amoled,
        )

    // ------------------------------------------------------------------ ядро
    private fun build(
        seed: Color,
        secondarySeed: Color,
        tertiarySeed: Color,
        isDark: Boolean,
        amoled: Boolean,
    ): ColorScheme {
        val h = hsl(seed)
        val s = hsl(secondarySeed)
        val t = hsl(tertiarySeed)

        return if (isDark) {
            val primary = tone(h.hue, h.sat.coerceAtMost(0.62f), 80f)
            val primaryContainer = tone(h.hue, h.sat.coerceAtMost(0.45f), 30f)
            val secondary = tone(s.hue, s.sat.coerceAtMost(0.35f), 78f)
            val secondaryContainer = tone(s.hue, s.sat.coerceAtMost(0.30f), 28f)
            val tertiary = tone(t.hue, t.sat.coerceAtMost(0.40f), 80f)
            val tertiaryContainer = tone(t.hue, t.sat.coerceAtMost(0.32f), 30f)

            val surface = if (amoled) Color(0xFF000000) else tone(h.hue, 0.10f, 9f)
            val surfaceContainerLowest = if (amoled) Color(0xFF000000) else tone(h.hue, 0.10f, 6f)
            val surfaceContainerLow = if (amoled) Color(0xFF0A0A0A) else tone(h.hue, 0.10f, 12f)
            val surfaceContainer = if (amoled) Color(0xFF101010) else tone(h.hue, 0.10f, 15f)
            val surfaceContainerHigh = if (amoled) Color(0xFF161616) else tone(h.hue, 0.09f, 19f)
            val surfaceContainerHighest = if (amoled) Color(0xFF1D1D1D) else tone(h.hue, 0.09f, 23f)

            darkColorScheme(
                primary = primary,
                onPrimary = tone(h.hue, 0.55f, 18f),
                primaryContainer = primaryContainer,
                onPrimaryContainer = tone(h.hue, 0.80f, 92f),
                inversePrimary = tone(h.hue, 0.55f, 40f),
                secondary = secondary,
                onSecondary = tone(s.hue, 0.30f, 18f),
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = tone(s.hue, 0.55f, 92f),
                tertiary = tertiary,
                onTertiary = tone(t.hue, 0.35f, 18f),
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = tone(t.hue, 0.55f, 92f),
                background = surface,
                onBackground = tone(h.hue, 0.08f, 92f),
                surface = surface,
                onSurface = tone(h.hue, 0.06f, 92f),
                surfaceVariant = surfaceContainerHigh,
                onSurfaceVariant = tone(h.hue, 0.10f, 72f),
                surfaceTint = primary,
                surfaceBright = surfaceContainerHigh,
                surfaceDim = surface,
                surfaceContainerLowest = surfaceContainerLowest,
                surfaceContainerLow = surfaceContainerLow,
                surfaceContainer = surfaceContainer,
                surfaceContainerHigh = surfaceContainerHigh,
                surfaceContainerHighest = surfaceContainerHighest,
                inverseSurface = tone(h.hue, 0.06f, 92f),
                inverseOnSurface = tone(h.hue, 0.10f, 18f),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005),
                errorContainer = Color(0xFF93000A),
                onErrorContainer = Color(0xFFFFDAD6),
                outline = tone(h.hue, 0.08f, 38f),
                outlineVariant = tone(h.hue, 0.08f, 26f),
                scrim = Color(0xFF000000),
            )
        } else {
            val primary = tone(h.hue, h.sat.coerceAtMost(0.65f), 38f)
            val primaryContainer = tone(h.hue, h.sat.coerceAtMost(0.55f), 90f)
            val secondary = tone(s.hue, s.sat.coerceAtMost(0.40f), 42f)
            val secondaryContainer = tone(s.hue, s.sat.coerceAtMost(0.40f), 92f)
            val tertiary = tone(t.hue, t.sat.coerceAtMost(0.45f), 42f)
            val tertiaryContainer = tone(t.hue, t.sat.coerceAtMost(0.40f), 91f)
            val surface = tintedPaper(h.hue, 98.2f)
            lightColorScheme(
                primary = primary,
                onPrimary = Color.White,
                primaryContainer = primaryContainer,
                onPrimaryContainer = tone(h.hue, 0.62f, 22f),
                inversePrimary = tone(h.hue, 0.55f, 80f),
                secondary = secondary,
                onSecondary = Color.White,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = tone(s.hue, 0.45f, 24f),
                tertiary = tertiary,
                onTertiary = Color.White,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = tone(t.hue, 0.45f, 24f),
                background = surface,
                onBackground = tone(h.hue, 0.18f, 16f),
                surface = surface,
                onSurface = tone(h.hue, 0.16f, 16f),
                surfaceVariant = tintedPaper(h.hue, 93f),
                onSurfaceVariant = tone(h.hue, 0.10f, 38f),
                surfaceTint = primary,
                surfaceBright = tintedPaper(h.hue, 99f),
                surfaceDim = tintedPaper(h.hue, 90f),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = tintedPaper(h.hue, 97f),
                surfaceContainer = tintedPaper(h.hue, 95.5f),
                surfaceContainerHigh = tintedPaper(h.hue, 93.5f),
                surfaceContainerHighest = tintedPaper(h.hue, 91f),
                inverseSurface = tone(h.hue, 0.12f, 22f),
                inverseOnSurface = tintedPaper(h.hue, 95f),
                error = Color(0xFFB3261E),
                onError = Color.White,
                errorContainer = Color(0xFFF9DEDC),
                onErrorContainer = Color(0xFF410E0B),
                outline = tone(h.hue, 0.08f, 52f),
                outlineVariant = tintedPaper(h.hue, 84f),
                scrim = Color(0xFF000000),
            )
        }
    }

    // --------------------------------------------------------------- механика
    private data class Hsl(val hue: Float, val sat: Float, val lum: Float)

    private fun hsl(color: Color): Hsl {
        val argb = color.toArgb()
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        if (max == min) return Hsl(0f, 0f, l)
        val d = max - min
        val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        val hue = when (max) {
            r -> ((g - b) / d + if (g < b) 6f else 0f)
            g -> ((b - r) / d + 2f)
            else -> ((r - g) / d + 4f)
        } * 60f
        return Hsl(hue, s, l)
    }

    /** Цвет с заданным тоном (hue), насыщенностью и «перцептивной» светлотой 0–100. */
    private fun tone(hue: Float, saturation: Float, lightness: Float): Color {
        val h = ((hue % 360f) + 360f) % 360f / 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = (lightness / 100f).coerceIn(0f, 1f)
        if (s == 0f) return Color(l, l, l)
        val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        fun channel(t0: Float): Float {
            var t = t0
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p + (q - p) * 6f * t
                t < 1f / 2f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                else -> p
            }
        }
        return Color(channel(h + 1f / 3f), channel(h), channel(h - 1f / 3f))
    }

    /** «Бумага» с еле заметным тёплым оттенком палитры — вместо стерильного белого. */
    private fun tintedPaper(hue: Float, lightness: Float): Color {
        val paper = tone(hue, 0.30f, lightness)
        val white = Color(0xFFFFFDFB)
        return lerp(white, paper, 0.20f)
    }
}
