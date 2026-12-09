package app.duo.home.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Набор тональных цветов, из которого собирается и светлая, и тёмная схема.
 * Держим их отдельно от Compose, чтобы можно было проверять контраст в unit-тестах.
 */
data class DuoTones(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val surfaceDim: Int,
    val surfaceBright: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val inverseSurface: Int,
    val inverseOnSurface: Int,
    val inversePrimary: Int
)

/**
 * Генератор Material 3 схем из «семечка».
 *
 * Логика: берём оттенок (hue) семечка как основу, а светлоту (lightness) задаём
 * вручную по тональной шкале Material 3 — так схема остаётся читаемой при любом
 * выбранном цвете. Нейтральные поверхности получают 8–12 % насыщенности, чтобы
 * приложение выглядело тёплым, а не стерильно-серым.
 */
object DuoColorSchemeFactory {

    /** ARGB 0xFFFFFFFF */
    private const val WHITE: Int = -1

    /** ARGB 0xFF000000 */
    private const val BLACK: Int = -16777216

    fun tones(seedArgb: Int, dark: Boolean, amoled: Boolean = false): DuoTones {
        val hsl = ColorMath.argbToHsl(seedArgb)
        val hue = hsl[0]
        val sat = hsl[1].coerceIn(0.25f, 0.85f)

        fun tone(h: Float = hue, s: Float = sat, l: Float): Int = ColorMath.hslToArgb(h, s, l)

        return if (dark) {
            val surfaceBase = if (amoled) 0f else 0.06f
            DuoTones(
                primary = tone(s = sat * 0.72f, l = 0.78f),
                onPrimary = tone(s = sat * 0.55f, l = 0.14f),
                primaryContainer = tone(s = sat * 0.62f, l = 0.27f),
                onPrimaryContainer = tone(s = sat * 0.35f, l = 0.93f),
                secondary = tone(h = hue + 14f, s = sat * 0.42f, l = 0.76f),
                onSecondary = tone(s = sat * 0.5f, l = 0.16f),
                secondaryContainer = tone(h = hue + 14f, s = sat * 0.40f, l = 0.24f),
                onSecondaryContainer = tone(h = hue + 14f, s = sat * 0.28f, l = 0.92f),
                tertiary = tone(h = hue + 46f, s = sat * 0.55f, l = 0.74f),
                onTertiary = tone(h = hue + 46f, s = sat * 0.5f, l = 0.15f),
                tertiaryContainer = tone(h = hue + 46f, s = sat * 0.45f, l = 0.25f),
                onTertiaryContainer = tone(h = hue + 46f, s = sat * 0.3f, l = 0.92f),
                background = ColorMath.hslToArgb(hue, 0.10f, surfaceBase),
                onBackground = tone(s = 0.10f, l = 0.93f),
                surface = ColorMath.hslToArgb(hue, 0.10f, surfaceBase),
                onSurface = tone(s = 0.10f, l = 0.93f),
                surfaceVariant = ColorMath.hslToArgb(hue, 0.12f, surfaceBase + 0.10f),
                onSurfaceVariant = tone(s = 0.09f, l = 0.74f),
                surfaceDim = ColorMath.hslToArgb(hue, 0.10f, surfaceBase + 0.02f),
                surfaceBright = ColorMath.hslToArgb(hue, 0.10f, if (amoled) 0.16f else 0.24f),
                surfaceContainerLowest = ColorMath.hslToArgb(hue, 0.10f, surfaceBase),
                surfaceContainerLow = ColorMath.hslToArgb(hue, 0.10f, surfaceBase + 0.04f),
                surfaceContainer = ColorMath.hslToArgb(hue, 0.11f, surfaceBase + 0.07f),
                surfaceContainerHigh = ColorMath.hslToArgb(hue, 0.11f, surfaceBase + 0.10f),
                surfaceContainerHighest = ColorMath.hslToArgb(hue, 0.12f, surfaceBase + 0.14f),
                outline = tone(s = 0.08f, l = 0.48f),
                outlineVariant = ColorMath.hslToArgb(hue, 0.10f, surfaceBase + 0.18f),
                error = 0xFFFFB4AB.toInt(),
                onError = 0xFF690005.toInt(),
                errorContainer = 0xFF93000A.toInt(),
                onErrorContainer = 0xFFFFDAD6.toInt(),
                inverseSurface = tone(s = 0.10f, l = 0.92f),
                inverseOnSurface = ColorMath.hslToArgb(hue, 0.12f, if (amoled) 0.06f else 0.14f),
                inversePrimary = tone(s = sat * 0.85f, l = 0.40f)
            )
        } else {
            DuoTones(
                primary = tone(s = sat * 0.82f, l = 0.38f),
                onPrimary = WHITE,
                primaryContainer = tone(s = sat * 0.55f, l = 0.90f),
                onPrimaryContainer = tone(s = sat * 0.70f, l = 0.18f),
                secondary = tone(h = hue + 14f, s = sat * 0.45f, l = 0.42f),
                onSecondary = WHITE,
                secondaryContainer = tone(h = hue + 14f, s = sat * 0.38f, l = 0.92f),
                onSecondaryContainer = tone(h = hue + 14f, s = sat * 0.55f, l = 0.20f),
                tertiary = tone(h = hue + 46f, s = sat * 0.52f, l = 0.40f),
                onTertiary = WHITE,
                tertiaryContainer = tone(h = hue + 46f, s = sat * 0.42f, l = 0.91f),
                onTertiaryContainer = tone(h = hue + 46f, s = sat * 0.55f, l = 0.19f),
                background = ColorMath.hslToArgb(hue, 0.42f, 0.985f),
                onBackground = ColorMath.hslToArgb(hue, 0.18f, 0.13f),
                surface = ColorMath.hslToArgb(hue, 0.42f, 0.985f),
                onSurface = ColorMath.hslToArgb(hue, 0.18f, 0.13f),
                surfaceVariant = ColorMath.hslToArgb(hue, 0.30f, 0.93f),
                onSurfaceVariant = ColorMath.hslToArgb(hue, 0.12f, 0.38f),
                surfaceDim = ColorMath.hslToArgb(hue, 0.28f, 0.90f),
                surfaceBright = ColorMath.hslToArgb(hue, 0.42f, 0.99f),
                surfaceContainerLowest = WHITE,
                surfaceContainerLow = ColorMath.hslToArgb(hue, 0.40f, 0.985f),
                surfaceContainer = ColorMath.hslToArgb(hue, 0.34f, 0.965f),
                surfaceContainerHigh = ColorMath.hslToArgb(hue, 0.30f, 0.945f),
                surfaceContainerHighest = ColorMath.hslToArgb(hue, 0.26f, 0.925f),
                outline = ColorMath.hslToArgb(hue, 0.14f, 0.62f),
                outlineVariant = ColorMath.hslToArgb(hue, 0.20f, 0.84f),
                error = 0xFFBA1A1A.toInt(),
                onError = WHITE,
                errorContainer = 0xFFFFDAD6.toInt(),
                onErrorContainer = 0xFF410002.toInt(),
                inverseSurface = ColorMath.hslToArgb(hue, 0.14f, 0.20f),
                inverseOnSurface = ColorMath.hslToArgb(hue, 0.30f, 0.95f),
                inversePrimary = tone(s = sat * 0.70f, l = 0.80f)
            )
        }
    }

    fun forSeed(seedArgb: Int, dark: Boolean, amoled: Boolean): ColorScheme {
        val t = tones(seedArgb, dark, amoled)
        return if (dark) {
            darkColorScheme(
                primary = Color(t.primary), onPrimary = Color(t.onPrimary),
                primaryContainer = Color(t.primaryContainer), onPrimaryContainer = Color(t.onPrimaryContainer),
                secondary = Color(t.secondary), onSecondary = Color(t.onSecondary),
                secondaryContainer = Color(t.secondaryContainer), onSecondaryContainer = Color(t.onSecondaryContainer),
                tertiary = Color(t.tertiary), onTertiary = Color(t.onTertiary),
                tertiaryContainer = Color(t.tertiaryContainer), onTertiaryContainer = Color(t.onTertiaryContainer),
                background = Color(t.background), onBackground = Color(t.onBackground),
                surface = Color(t.surface), onSurface = Color(t.onSurface),
                surfaceVariant = Color(t.surfaceVariant), onSurfaceVariant = Color(t.onSurfaceVariant),
                surfaceDim = Color(t.surfaceDim), surfaceBright = Color(t.surfaceBright),
                surfaceContainerLowest = Color(t.surfaceContainerLowest),
                surfaceContainerLow = Color(t.surfaceContainerLow),
                surfaceContainer = Color(t.surfaceContainer),
                surfaceContainerHigh = Color(t.surfaceContainerHigh),
                surfaceContainerHighest = Color(t.surfaceContainerHighest),
                outline = Color(t.outline), outlineVariant = Color(t.outlineVariant),
                error = Color(t.error), onError = Color(t.onError),
                errorContainer = Color(t.errorContainer), onErrorContainer = Color(t.onErrorContainer),
                inverseSurface = Color(t.inverseSurface),
                inverseOnSurface = Color(t.inverseOnSurface),
                inversePrimary = Color(t.inversePrimary),
                scrim = Color(BLACK)
            )
        } else {
            lightColorScheme(
                primary = Color(t.primary), onPrimary = Color(t.onPrimary),
                primaryContainer = Color(t.primaryContainer), onPrimaryContainer = Color(t.onPrimaryContainer),
                secondary = Color(t.secondary), onSecondary = Color(t.onSecondary),
                secondaryContainer = Color(t.secondaryContainer), onSecondaryContainer = Color(t.onSecondaryContainer),
                tertiary = Color(t.tertiary), onTertiary = Color(t.onTertiary),
                tertiaryContainer = Color(t.tertiaryContainer), onTertiaryContainer = Color(t.onTertiaryContainer),
                background = Color(t.background), onBackground = Color(t.onBackground),
                surface = Color(t.surface), onSurface = Color(t.onSurface),
                surfaceVariant = Color(t.surfaceVariant), onSurfaceVariant = Color(t.onSurfaceVariant),
                surfaceDim = Color(t.surfaceDim), surfaceBright = Color(t.surfaceBright),
                surfaceContainerLowest = Color(t.surfaceContainerLowest),
                surfaceContainerLow = Color(t.surfaceContainerLow),
                surfaceContainer = Color(t.surfaceContainer),
                surfaceContainerHigh = Color(t.surfaceContainerHigh),
                surfaceContainerHighest = Color(t.surfaceContainerHighest),
                outline = Color(t.outline), outlineVariant = Color(t.outlineVariant),
                error = Color(t.error), onError = Color(t.onError),
                errorContainer = Color(t.errorContainer), onErrorContainer = Color(t.onErrorContainer),
                inverseSurface = Color(t.inverseSurface),
                inverseOnSurface = Color(t.inverseOnSurface),
                inversePrimary = Color(t.inversePrimary),
                scrim = Color(BLACK)
            )
        }
    }

    /**
     * Стиль Nothing OS: матовый чёрный, белая типографика, акцент #FF0000.
     * Используется и на Nothing Phone, и по тумблеру «Перейти на её дизайн».
     */
    fun nothing(): ColorScheme = darkColorScheme(
        primary = Color(0xFFFF0000),
        onPrimary = Color(WHITE),
        primaryContainer = Color(0xFF3A0000),
        onPrimaryContainer = Color(0xFFFFDAD6),
        secondary = Color(0xFFEDEDED),
        onSecondary = Color(BLACK),
        secondaryContainer = Color(0xFF1C1C1C),
        onSecondaryContainer = Color(0xFFF5F5F5),
        tertiary = Color(0xFF9A9A9A),
        onTertiary = Color(BLACK),
        tertiaryContainer = Color(0xFF202020),
        onTertiaryContainer = Color(0xFFE6E6E6),
        background = Color(BLACK),
        onBackground = Color(0xFFF2F2F2),
        surface = Color(BLACK),
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF141414),
        onSurfaceVariant = Color(0xFFB3B3B3),
        surfaceDim = Color(BLACK),
        surfaceBright = Color(0xFF242424),
        surfaceContainerLowest = Color(BLACK),
        surfaceContainerLow = Color(0xFF0A0A0A),
        surfaceContainer = Color(0xFF111111),
        surfaceContainerHigh = Color(0xFF171717),
        surfaceContainerHighest = Color(0xFF1F1F1F),
        outline = Color(0xFF3D3D3D),
        outlineVariant = Color(0xFF242424),
        error = Color(0xFFFF0000),
        onError = Color(WHITE),
        errorContainer = Color(0xFF3A0000),
        onErrorContainer = Color(0xFFFFDAD6),
        inverseSurface = Color(0xFFF2F2F2),
        inverseOnSurface = Color(BLACK),
        inversePrimary = Color(0xFF9E0000),
        scrim = Color(BLACK)
    )
}
