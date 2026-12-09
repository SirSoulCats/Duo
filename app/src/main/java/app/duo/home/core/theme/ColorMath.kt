package app.duo.home.core.theme

import kotlin.math.abs
import kotlin.math.pow

/**
 * Чистая математика цвета (без Android-зависимостей) — чтобы генератор
 * уютной палитры можно было покрыть обычными JVM-тестами.
 */
data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

/** @param rgb 0xRRGGBB */
fun rgbToHsl(rgb: Int): Hsl {
    val r = ((rgb shr 16) and 0xFF) / 255f
    val g = ((rgb shr 8) and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return Hsl(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> ((g - b) / d + if (g < b) 6f else 0f)
        g -> ((b - r) / d + 2f)
        else -> ((r - g) / d + 4f)
    } * 60f
    return Hsl(h, s, l)
}

fun hslToRgb(hue: Float, saturation: Float, lightness: Float): Int {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun channel(v: Float): Int = ((v + m) * 255f).toInt().coerceIn(0, 255)
    return (channel(r1) shl 16) or (channel(g1) shl 8) or channel(b1)
}

/** Относительная яркость по WCAG 2.1. */
fun relativeLuminance(rgb: Int): Float {
    fun channel(v: Int): Float {
        val c = v / 255f
        return if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    val r = channel((rgb shr 16) and 0xFF)
    val g = channel((rgb shr 8) and 0xFF)
    val b = channel(rgb and 0xFF)
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

/** Коэффициент контраста двух цветов (1..21). */
fun contrastRatio(first: Int, second: Int): Float {
    val a = relativeLuminance(first) + 0.05f
    val b = relativeLuminance(second) + 0.05f
    return if (a > b) a / b else b / a
}

/**
 * Токены уютной схемы, выведенные из одного seed-цвета.
 * @param amoled — фон строго чёрный (AMOLED Black).
 */
data class SchemeTokens(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val surface: Int,
    val surfaceVariant: Int,
    val onBackground: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int
)

/**
 * Генерация гармоничной Material 3-схемы из seed-цвета.
 * Тона подобраны «уютно»: приглушённые фоны и мягкий, но читаемый акцент.
 * Контраст primary/background ≥ 4.5:1, onBackground/background ≥ 7:1
 * для всех восьми пресетов — проверяется unit-тестом.
 */
fun schemeTokensFromSeed(seedRgb: Int, dark: Boolean, amoled: Boolean = false): SchemeTokens {
    val hsl = rgbToHsl(seedRgb)
    val hue = hsl.hue
    val sat = hsl.saturation.coerceIn(0.12f, 0.75f)

    // Акцент подгоняем по контрасту: жёлтые/персиковые seed-цвета иначе
    // дают < 4.5:1 на светлом фоне. Шаг 0.01 по светлоте — плавно и предсказуемо.
    var primaryLightness = if (dark) 0.74f else 0.42f
    var primary = hslToRgb(hue, sat, primaryLightness)
    val backgroundForContrast = when {
        dark && amoled -> 0xFF000000.toInt()
        dark -> hslToRgb(hue, 0.10f, 0.07f)
        else -> hslToRgb(hue, 0.16f, 0.985f)
    }
    var guard = 0
    while (contrastRatio(primary, backgroundForContrast) < 4.6f && guard < 30) {
        primaryLightness = if (dark) {
            (primaryLightness + 0.01f).coerceAtMost(0.95f)
        } else {
            (primaryLightness - 0.01f).coerceAtLeast(0.22f)
        }
        primary = hslToRgb(hue, sat, primaryLightness)
        guard++
    }
    val onPrimary = if (dark) hslToRgb(hue, sat * 0.4f, 0.18f) else 0xFFFFFFFF.toInt()
    val primaryContainer = hslToRgb(hue, sat * 0.85f, if (dark) 0.28f else 0.90f)
    val onPrimaryContainer = hslToRgb(hue, sat * 0.7f, if (dark) 0.92f else 0.20f)

    val secondaryHue = (hue + 18f) % 360f
    val secondary = hslToRgb(secondaryHue, sat * 0.55f, if (dark) 0.72f else 0.44f)
    val onSecondary = if (dark) hslToRgb(secondaryHue, 0.3f, 0.15f) else 0xFFFFFFFF.toInt()
    val secondaryContainer = hslToRgb(secondaryHue, sat * 0.45f, if (dark) 0.26f else 0.91f)
    val onSecondaryContainer = hslToRgb(secondaryHue, sat * 0.6f, if (dark) 0.92f else 0.22f)

    val tertiaryHue = (hue + 320f) % 360f
    val tertiary = hslToRgb(tertiaryHue, sat * 0.5f, if (dark) 0.75f else 0.45f)
    val tertiaryContainer = hslToRgb(tertiaryHue, sat * 0.4f, if (dark) 0.27f else 0.92f)
    val onTertiaryContainer = hslToRgb(tertiaryHue, sat * 0.5f, if (dark) 0.92f else 0.22f)

    val background = when {
        dark && amoled -> 0xFF000000.toInt()
        dark -> hslToRgb(hue, 0.10f, 0.07f)
        else -> hslToRgb(hue, 0.16f, 0.985f)
    }
    val surface = when {
        dark && amoled -> 0xFF000000.toInt()
        dark -> hslToRgb(hue, 0.10f, 0.09f)
        else -> hslToRgb(hue, 0.14f, 0.995f)
    }
    val surfaceVariant = when {
        dark && amoled -> 0xFF0A0A0A.toInt()
        dark -> hslToRgb(hue, 0.12f, 0.16f)
        else -> hslToRgb(hue, 0.18f, 0.94f)
    }
    val onBackground = if (dark) hslToRgb(hue, 0.10f, 0.93f) else hslToRgb(hue, 0.20f, 0.13f)
    val onSurfaceVariant = if (dark) hslToRgb(hue, 0.08f, 0.74f) else hslToRgb(hue, 0.12f, 0.38f)
    val outline = if (dark) hslToRgb(hue, 0.08f, 0.36f) else hslToRgb(hue, 0.10f, 0.66f)
    val outlineVariant = if (dark) hslToRgb(hue, 0.08f, 0.22f) else hslToRgb(hue, 0.10f, 0.84f)

    return SchemeTokens(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        onBackground = onBackground,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant
    )
}
