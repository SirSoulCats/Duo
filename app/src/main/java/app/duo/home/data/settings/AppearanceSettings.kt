package app.duo.home.data.settings

import androidx.compose.ui.graphics.Color
import app.duo.home.domain.model.DuoAppIcon
import app.duo.home.domain.model.DuoThemeMode
import app.duo.home.ui.theme.DuoPalette

/**
 * Все настройки внешнего вида Duo. Живут локально в DataStore (offline-first),
 * синхронизируются между устройствами одного пользователя через Firestore-документ профиля.
 */
data class AppearanceSettings(
    val themeMode: DuoThemeMode = DuoThemeMode.SYSTEM,
    val palette: DuoPalette? = DuoPalette.WARM_LATTE,
    val useDynamicColor: Boolean = false,
    /** Свой цвет из Color Picker; приоритетнее [palette], если задан. */
    val customSeed: Color? = null,
    val nothingMode: Boolean = false,
    val appIcon: DuoAppIcon = DuoAppIcon.AUTO,
    val patternEnabled: Boolean = true,
    /** Прозрачность узора, 0…20 %. */
    val patternOpacity: Int = 8,
    /** Первый запуск: определить мир по Build.MANUFACTURER. */
    val firstRunDone: Boolean = false,
) {
    /** Иконка, которую нужно показать при текущих настройках. */
    fun resolvedIcon(isSystemDark: Boolean): DuoAppIcon = when {
        appIcon != DuoAppIcon.AUTO -> appIcon
        nothingMode -> DuoAppIcon.NOTHING
        themeMode == DuoThemeMode.DARK || themeMode == DuoThemeMode.AMOLED -> DuoAppIcon.DARK
        themeMode == DuoThemeMode.LIGHT -> DuoAppIcon.LIGHT
        isSystemDark -> DuoAppIcon.DARK
        else -> DuoAppIcon.LIGHT
    }

    /** Эффективная прозрачность узора: в тёмной теме чуть деликатнее (5–8 % против 6–10 %). */
    fun effectivePatternAlpha(isDark: Boolean): Float {
        if (!patternEnabled) return 0f
        val base = patternOpacity.coerceIn(0, 20) / 100f
        return base
    }

    companion object {
        val Default = AppearanceSettings()

        /** Значения «как на первом запуске Nothing Phone»: без уютных палитр. */
        val NothingDefault = AppearanceSettings(
            themeMode = DuoThemeMode.AMOLED,
            palette = DuoPalette.NOTHING_MONO,
            nothingMode = true,
            appIcon = DuoAppIcon.NOTHING,
            patternOpacity = 6,
        )
    }
}
