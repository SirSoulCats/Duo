package app.duo.home.core.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.ThemeMode

/** Всё, что нужно компонентам, чтобы подстроиться под выбранный мир. */
@Immutable
data class DuoStyle(
    val isNothing: Boolean,
    val dimens: DuoDimens,
    val appearance: AppearanceSettings,
    val isDark: Boolean
)

val LocalDuoStyle = staticCompositionLocalOf {
    DuoStyle(
        isNothing = false,
        dimens = DuoDimens.Cozy,
        appearance = AppearanceSettings(),
        isDark = false
    )
}

/** Короткие точки доступа: DuoTheme.dimens, DuoTheme.isNothing. */
object DuoTheme {
    val style: DuoStyle
        @Composable get() = LocalDuoStyle.current

    val dimens: DuoDimens
        @Composable get() = LocalDuoStyle.current.dimens

    val isNothing: Boolean
        @Composable get() = LocalDuoStyle.current.isNothing
}

@Composable
fun DuoTheme(
    appearance: AppearanceSettings,
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val isDark = when (appearance.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }
    val context = LocalContext.current
    val colorScheme = remember(appearance, isDark, context) {
        resolveColorScheme(context, appearance, isDark)
    }
    val dimens = if (appearance.nothingMode) DuoDimens.Nothing else DuoDimens.Cozy
    val typography = if (appearance.nothingMode) DuoTypography.nothing else DuoTypography.cozy

    DuoSystemBars(darkIcons = !isDark)

    CompositionLocalProvider(
        LocalDuoStyle provides DuoStyle(
            isNothing = appearance.nothingMode,
            dimens = dimens,
            appearance = appearance,
            isDark = isDark
        )
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = dimens.shapes(),
            content = content
        )
    }
}

private fun resolveColorScheme(
    context: Context,
    appearance: AppearanceSettings,
    isDark: Boolean
): ColorScheme {
    if (appearance.nothingMode) return DuoColorSchemeFactory.nothing()

    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.dynamicColor
    if (dynamicAvailable) {
        return if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }

    val seed = DuoPalettes.seedOf(appearance.paletteId, appearance.customSeedArgb)
    return DuoColorSchemeFactory.forSeed(
        seedArgb = seed,
        dark = isDark,
        amoled = appearance.themeMode == ThemeMode.AMOLED
    )
}

/** Цвет иконок в системных полосах должен совпадать с нашей темой, а не с системной. */
@Composable
private fun DuoSystemBars(darkIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.findActivity()?.window ?: return
    SideEffect {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
