package app.duo.home.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Генерация гармоничной Material 3 ColorScheme из одного seed-цвета.
 *
 * Используется упрощённая модель тональных палитр (HSL-тона вместо HCT), которой достаточно
 * для уютных пресетов и пользовательского Color Picker без внешних зависимостей.
 */
object SchemeGenerator {

    /** Тональная палитра: цвет заданного тона 0..100 при фиксированных оттенке и насыщенности. */
    class TonalPalette(private val hue: Float, private val saturation: Float) {
        fun tone(t: Int): Color = hslToColor(hue, saturation, t / 100f)
    }

    data class CorePalettes(
        val primary: TonalPalette,
        val secondary: TonalPalette,
        val tertiary: TonalPalette,
        val neutral: TonalPalette,
        val neutralVariant: TonalPalette,
    )

    fun corePalettes(seed: Color, mono: Boolean = false): CorePalettes {
        val (h, s, _) = colorToHsl(seed)
        val primarySat = if (mono) s.coerceAtLeast(0.6f) else s.coerceIn(0.32f, 0.78f)
        return CorePalettes(
            primary = TonalPalette(h, primarySat),
            secondary = TonalPalette(h, if (mono) 0f else primarySat * 0.36f),
            tertiary = TonalPalette((h + 60f) % 360f, if (mono) 0f else primarySat * 0.6f),
            neutral = TonalPalette(h, if (mono) 0f else 0.06f),
            neutralVariant = TonalPalette(h, if (mono) 0.02f else 0.14f),
        )
    }

    fun fromSeed(seed: Color, dark: Boolean, amoled: Boolean, mono: Boolean = false): ColorScheme {
        val p = corePalettes(seed, mono)
        return if (dark) darkScheme(p, amoled) else lightScheme(p)
    }

    private fun lightScheme(p: CorePalettes): ColorScheme = lightColorScheme(
        primary = p.primary.tone(40),
        onPrimary = p.primary.tone(100),
        primaryContainer = p.primary.tone(90),
        onPrimaryContainer = p.primary.tone(10),
        inversePrimary = p.primary.tone(80),
        secondary = p.secondary.tone(40),
        onSecondary = p.secondary.tone(100),
        secondaryContainer = p.secondary.tone(90),
        onSecondaryContainer = p.secondary.tone(10),
        tertiary = p.tertiary.tone(40),
        onTertiary = p.tertiary.tone(100),
        tertiaryContainer = p.tertiary.tone(90),
        onTertiaryContainer = p.tertiary.tone(10),
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        background = p.neutral.tone(98),
        onBackground = p.neutral.tone(10),
        surface = p.neutral.tone(98),
        onSurface = p.neutral.tone(10),
        surfaceVariant = p.neutralVariant.tone(90),
        onSurfaceVariant = p.neutralVariant.tone(30),
        surfaceTint = p.primary.tone(40),
        inverseSurface = p.neutral.tone(20),
        inverseOnSurface = p.neutral.tone(95),
        outline = p.neutralVariant.tone(50),
        outlineVariant = p.neutralVariant.tone(80),
        scrim = Color.Black,
        surfaceBright = p.neutral.tone(98),
        surfaceDim = p.neutral.tone(87),
        surfaceContainer = p.neutral.tone(94),
        surfaceContainerHigh = p.neutral.tone(92),
        surfaceContainerHighest = p.neutral.tone(90),
        surfaceContainerLow = p.neutral.tone(96),
        surfaceContainerLowest = p.neutral.tone(100),
    )

    private fun darkScheme(p: CorePalettes, amoled: Boolean): ColorScheme {
        val base = darkColorScheme(
            primary = p.primary.tone(80),
            onPrimary = p.primary.tone(20),
            primaryContainer = p.primary.tone(30),
            onPrimaryContainer = p.primary.tone(90),
            inversePrimary = p.primary.tone(40),
            secondary = p.secondary.tone(80),
            onSecondary = p.secondary.tone(20),
            secondaryContainer = p.secondary.tone(30),
            onSecondaryContainer = p.secondary.tone(90),
            tertiary = p.tertiary.tone(80),
            onTertiary = p.tertiary.tone(20),
            tertiaryContainer = p.tertiary.tone(30),
            onTertiaryContainer = p.tertiary.tone(90),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            background = p.neutral.tone(6),
            onBackground = p.neutral.tone(90),
            surface = p.neutral.tone(6),
            onSurface = p.neutral.tone(90),
            surfaceVariant = p.neutralVariant.tone(30),
            onSurfaceVariant = p.neutralVariant.tone(80),
            surfaceTint = p.primary.tone(80),
            inverseSurface = p.neutral.tone(90),
            inverseOnSurface = p.neutral.tone(20),
            outline = p.neutralVariant.tone(60),
            outlineVariant = p.neutralVariant.tone(30),
            scrim = Color.Black,
            surfaceBright = p.neutral.tone(24),
            surfaceDim = p.neutral.tone(6),
            surfaceContainer = p.neutral.tone(12),
            surfaceContainerHigh = p.neutral.tone(17),
            surfaceContainerHighest = p.neutral.tone(22),
            surfaceContainerLow = p.neutral.tone(10),
            surfaceContainerLowest = p.neutral.tone(4),
        )
        return if (amoled) base.withAmoledSurfaces(p.neutral) else base
    }

    /** Чистый чёрный для AMOLED: фон и нижний слой — #000, карточки чуть светлее. */
    fun ColorScheme.withAmoledSurfaces(neutral: TonalPalette? = null): ColorScheme = copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = neutral?.tone(5) ?: Color(0xFF0D0D0D),
        surfaceContainer = neutral?.tone(8) ?: Color(0xFF141414),
        surfaceContainerHigh = neutral?.tone(12) ?: Color(0xFF1E1E1E),
        surfaceContainerHighest = neutral?.tone(16) ?: Color(0xFF282828),
    )

    // ---- Nothing OS Style ----------------------------------------------------

    /**
     * Схема «Nothing OS»: моно + красный #FF0000.
     * Тёмная — матовый чёрный, светлая — чистый белый.
     */
    /**
     * Nothing OS: графитовая тёмная тема (не чистый AMOLED-чёрный — глубокий тёплый графит, как на самом Nothing Phone),
     * белый текст, красный акцент; светлая — бумажно-белая.
     */
    fun nothing(dark: Boolean): ColorScheme {
        // Красный — только как сигнал (error). Tertiary в Nothing тоже ахроматический, чтобы компоненты M3 не «краснели».
        val red = Color(0xFFD71921)
        return if (dark) {
            darkColorScheme(
                primary = Color.White,
                onPrimary = Color(0xFF151515),
                primaryContainer = Color(0xFF2E2E2E),
                onPrimaryContainer = Color.White,
                inversePrimary = Color(0xFF151515),
                secondary = Color(0xFFBDBDBD),
                onSecondary = Color(0xFF151515),
                secondaryContainer = Color(0xFF333333),
                onSecondaryContainer = Color(0xFFEDEDED),
                tertiary = Color(0xFFD6D6D6),
                onTertiary = Color(0xFF151515),
                tertiaryContainer = Color(0xFF3A3A3A),
                onTertiaryContainer = Color(0xFFEDEDED),
                error = red,
                onError = Color.White,
                errorContainer = Color(0xFF4A1010),
                onErrorContainer = Color(0xFFFFB4AB),
                background = Color(0xFF171717),
                onBackground = Color(0xFFF2F2F2),
                surface = Color(0xFF171717),
                onSurface = Color(0xFFF2F2F2),
                surfaceVariant = Color(0xFF2C2C2C),
                onSurfaceVariant = Color(0xFFBDBDBD),
                surfaceTint = Color.White,
                inverseSurface = Color(0xFFF2F2F2),
                inverseOnSurface = Color(0xFF171717),
                outline = Color(0xFF5C5C5C),
                outlineVariant = Color(0xFF363636),
                scrim = Color.Black,
                surfaceBright = Color(0xFF3B3B3B),
                surfaceDim = Color(0xFF121212),
                surfaceContainerLowest = Color(0xFF101010),
                surfaceContainerLow = Color(0xFF1E1E1E),
                surfaceContainer = Color(0xFF242424),
                surfaceContainerHigh = Color(0xFF2B2B2B),
                surfaceContainerHighest = Color(0xFF343434),
            )
        } else {
            lightColorScheme(
                primary = Color.Black,
                onPrimary = Color.White,
                primaryContainer = Color(0xFFEDEDED),
                onPrimaryContainer = Color.Black,
                inversePrimary = Color.White,
                secondary = Color(0xFF4D4D4D),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFE3E3E3),
                onSecondaryContainer = Color(0xFF1A1A1A),
                tertiary = Color(0xFF3A3A3A),
                onTertiary = Color.White,
                tertiaryContainer = Color(0xFFE3E3E3),
                onTertiaryContainer = Color(0xFF1A1A1A),
                error = red,
                onError = Color.White,
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF410002),
                background = Color.White,
                onBackground = Color.Black,
                surface = Color.White,
                onSurface = Color.Black,
                surfaceVariant = Color(0xFFEBEBEB),
                onSurfaceVariant = Color(0xFF4D4D4D),
                surfaceTint = Color.Black,
                inverseSurface = Color.Black,
                inverseOnSurface = Color.White,
                outline = Color(0xFF8C8C8C),
                outlineVariant = Color(0xFFD6D6D6),
                scrim = Color.Black,
                surfaceBright = Color.White,
                surfaceDim = Color(0xFFDDDDDD),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFF5F5F5),
                surfaceContainer = Color(0xFFEFEFEF),
                surfaceContainerHigh = Color(0xFFE8E8E8),
                surfaceContainerHighest = Color(0xFFE0E0E0),
            )
        }
    }

    // ---- HSL helpers ------------------------------------------------------------

    /** @return Triple(hue 0..360, saturation 0..1, lightness 0..1) */
    fun colorToHsl(c: Color): Triple<Float, Float, Float> {
        val r = c.red
        val g = c.green
        val b = c.blue
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val l = (mx + mn) / 2f
        if (mx == mn) return Triple(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        var h = when (mx) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h *= 60f
        return Triple(h, s, l)
    }

    fun hslToColor(h: Float, s: Float, l: Float): Color {
        val hh = ((h % 360f) + 360f) % 360f
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
        )
    }

    fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val hh = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
    }

    /** @return Triple(hue, saturation, value) */
    fun colorToHsv(c: Color): Triple<Float, Float, Float> {
        val r = c.red
        val g = c.green
        val b = c.blue
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { ((it % 360f) + 360f) % 360f }
        val s = if (mx == 0f) 0f else d / mx
        return Triple(h, s, mx)
    }
}
