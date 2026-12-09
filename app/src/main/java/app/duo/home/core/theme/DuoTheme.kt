package app.duo.home.core.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.model.ThemeSettings

/** Текущие настройки Duo — доступны всем экранам (иконки, фоны, режимы). */
val LocalDuoSettings = staticCompositionLocalOf { ThemeSettings() }

/** Скруглённые, мягкие, «домашние» формы: карточки 16–24dp. */
val DuoShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Единая точка входа темы: Standard Cozy Material 3 (Light/Dark/System/AMOLED,
 * динамические цвета, конструктор палитры) или Nothing OS Mode.
 */
@Composable
fun DuoTheme(
    settings: ThemeSettings,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (settings.mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        settings.nothingMode -> NothingColorScheme

        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        else -> SchemeGenerator.schemeFor(
            paletteId = settings.paletteId,
            customColorArgb = settings.customColorArgb,
            dark = useDark,
        )
    }.let { scheme ->
        if (settings.mode == ThemeMode.AMOLED && !settings.nothingMode) {
            SchemeGenerator.toAmoled(scheme)
        } else {
            scheme
        }
    }

    val typography = if (settings.nothingMode) NothingTypography else CozyTypography

    CompositionLocalProvider(LocalDuoSettings provides settings) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = DuoShapes,
            content = content,
        )
    }
}
