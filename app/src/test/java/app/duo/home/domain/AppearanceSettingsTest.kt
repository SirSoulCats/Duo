package app.duo.home.domain

import app.duo.home.data.settings.AppearanceSettings
import app.duo.home.domain.model.DuoAppIcon
import app.duo.home.domain.model.DuoThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** Иконка на рабочем столе обязана соответствовать теме — иначе «светлая тема, тёмная иконка». */
class AppearanceSettingsTest {

    @Test
    fun `тёмная тема включает тёмную иконку`() {
        val settings = AppearanceSettings(themeMode = DuoThemeMode.DARK, appIcon = DuoAppIcon.AUTO)
        assertEquals(DuoAppIcon.DARK, settings.resolvedIcon(isSystemDark = false))
    }

    @Test
    fun `светлая тема включает светлую иконку даже ночью`() {
        val settings = AppearanceSettings(themeMode = DuoThemeMode.LIGHT, appIcon = DuoAppIcon.AUTO)
        assertEquals(DuoAppIcon.LIGHT, settings.resolvedIcon(isSystemDark = true))
    }

    @Test
    fun `nothing режим главнее системной темы`() {
        val settings = AppearanceSettings(
            themeMode = DuoThemeMode.LIGHT,
            nothingMode = true,
            appIcon = DuoAppIcon.AUTO,
        )
        assertEquals(DuoAppIcon.NOTHING, settings.resolvedIcon(isSystemDark = false))
    }

    @Test
    fun `ручной выбор иконки не перебивается темой`() {
        val settings = AppearanceSettings(
            themeMode = DuoThemeMode.AMOLED,
            nothingMode = true,
            appIcon = DuoAppIcon.COAZY,
        )
        assertEquals(DuoAppIcon.COAZY, settings.resolvedIcon(isSystemDark = true))
    }

    @Test
    fun `системная тема следует за ночным режимом`() {
        val settings = AppearanceSettings(themeMode = DuoThemeMode.SYSTEM, appIcon = DuoAppIcon.AUTO)
        assertEquals(DuoAppIcon.DARK, settings.resolvedIcon(isSystemDark = true))
        assertEquals(DuoAppIcon.LIGHT, settings.resolvedIcon(isSystemDark = false))
    }

    @Test
    fun `прозрачность узора ограничена двадцатью процентами`() {
        val tooMuch = AppearanceSettings(patternOpacity = 60)
        assertEquals(0.20f, tooMuch.effectivePatternAlpha(isDark = false), 0.0001f)
        val disabled = AppearanceSettings(patternEnabled = false, patternOpacity = 10)
        assertEquals(0f, disabled.effectivePatternAlpha(isDark = true), 0.0001f)
    }
}
