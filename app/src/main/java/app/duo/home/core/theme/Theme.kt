package app.duo.home.core.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val NothingDarkScheme = darkColorScheme(
    primary = NothingRed,
    onPrimary = NothingWhite,
    primaryContainer = Color(0xFF3A0000),
    onPrimaryContainer = NothingWhite,
    secondary = NothingWhite,
    onSecondary = NothingBlack,
    tertiary = NothingWhite,
    background = NothingBlack,
    onBackground = NothingWhite,
    surface = NothingBlack,
    onSurface = NothingWhite,
    surfaceVariant = Color(0xFF161616),
    onSurfaceVariant = Color(0xFFD0D0D0),
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF242424),
    error = NothingRed,
    onError = NothingWhite
)

private val NothingLightScheme = lightColorScheme(
    primary = NothingRed,
    onPrimary = NothingWhite,
    primaryContainer = Color(0xFFFFD9D9),
    onPrimaryContainer = NothingBlack,
    secondary = NothingBlack,
    onSecondary = NothingWhite,
    background = NothingWhite,
    onBackground = NothingBlack,
    surface = NothingWhite,
    onSurface = NothingBlack,
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF4A4A4A),
    outline = Color(0xFFC8C8C8),
    outlineVariant = Color(0xFFE0E0E0),
    error = NothingRed
)

/**
 * Гармоничная Material 3-схема из одного seed-цвета:
 * тонкая настройка токенов живёт в [schemeTokensFromSeed] (чистая математика, покрыта тестами).
 */
fun colorSchemeFromSeed(seed: Color, dark: Boolean, amoled: Boolean = false): ColorScheme {
    val tokens = schemeTokensFromSeed(seed.toArgbInt(), dark, amoled)
    return if (dark) {
        darkColorScheme(
            primary = Color(tokens.primary),
            onPrimary = Color(tokens.onPrimary),
            primaryContainer = Color(tokens.primaryContainer),
            onPrimaryContainer = Color(tokens.onPrimaryContainer),
            secondary = Color(tokens.secondary),
            onSecondary = Color(tokens.onSecondary),
            secondaryContainer = Color(tokens.secondaryContainer),
            onSecondaryContainer = Color(tokens.onSecondaryContainer),
            tertiary = Color(tokens.tertiary),
            tertiaryContainer = Color(tokens.tertiaryContainer),
            onTertiaryContainer = Color(tokens.onTertiaryContainer),
            background = Color(tokens.background),
            onBackground = Color(tokens.onBackground),
            surface = Color(tokens.surface),
            onSurface = Color(tokens.onBackground),
            surfaceVariant = Color(tokens.surfaceVariant),
            onSurfaceVariant = Color(tokens.onSurfaceVariant),
            outline = Color(tokens.outline),
            outlineVariant = Color(tokens.outlineVariant)
        )
    } else {
        lightColorScheme(
            primary = Color(tokens.primary),
            onPrimary = Color(tokens.onPrimary),
            primaryContainer = Color(tokens.primaryContainer),
            onPrimaryContainer = Color(tokens.onPrimaryContainer),
            secondary = Color(tokens.secondary),
            onSecondary = Color(tokens.onSecondary),
            secondaryContainer = Color(tokens.secondaryContainer),
            onSecondaryContainer = Color(tokens.onSecondaryContainer),
            tertiary = Color(tokens.tertiary),
            tertiaryContainer = Color(tokens.tertiaryContainer),
            onTertiaryContainer = Color(tokens.onTertiaryContainer),
            background = Color(tokens.background),
            onBackground = Color(tokens.onBackground),
            surface = Color(tokens.surface),
            onSurface = Color(tokens.onBackground),
            surfaceVariant = Color(tokens.surfaceVariant),
            onSurfaceVariant = Color(tokens.onSurfaceVariant),
            outline = Color(tokens.outline),
            outlineVariant = Color(tokens.outlineVariant)
        )
    }
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(),
    (red * 255).toInt(),
    (green * 255).toInt(),
    (blue * 255).toInt()
)

@Composable
fun DuoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    preset: CozyPreset = CozyPreset.WARM_LATTE,
    customSeed: Color? = null,
    nothingOsMode: Boolean = false,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    val colorScheme = when {
        nothingOsMode -> if (dark) NothingDarkScheme else NothingLightScheme
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> colorSchemeFromSeed(
            seed = customSeed ?: preset.seed,
            dark = dark,
            amoled = themeMode == ThemeMode.AMOLED
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = if (nothingOsMode) NothingTypography else DuoTypography,
        content = content
    )
}
