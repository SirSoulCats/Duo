package app.duo.home

import app.duo.home.core.common.AppIconManager
import app.duo.home.core.datastore.AppIconChoice
import app.duo.home.core.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** Логика авто-выбора иконки на рабочем столе. */
class AppIconResolutionTest {

    @Test
    fun `nothing mode always picks nothing icon in auto`() {
        assertEquals(
            AppIconManager.ALIAS_NOTHING,
            AppIconManager.resolveAlias(
                choice = AppIconChoice.AUTO,
                themeMode = ThemeMode.LIGHT,
                nothingMode = true,
                systemDark = false
            )
        )
    }

    @Test
    fun `auto follows theme mode`() {
        assertEquals(
            AppIconManager.ALIAS_LIGHT,
            AppIconManager.resolveAlias(AppIconChoice.AUTO, ThemeMode.LIGHT, false, systemDark = true)
        )
        assertEquals(
            AppIconManager.ALIAS_DARK,
            AppIconManager.resolveAlias(AppIconChoice.AUTO, ThemeMode.DARK, false, systemDark = false)
        )
        assertEquals(
            AppIconManager.ALIAS_DARK,
            AppIconManager.resolveAlias(AppIconChoice.AUTO, ThemeMode.AMOLED, false, systemDark = false)
        )
    }

    @Test
    fun `auto in system mode follows system theme`() {
        assertEquals(
            AppIconManager.ALIAS_DARK,
            AppIconManager.resolveAlias(AppIconChoice.AUTO, ThemeMode.SYSTEM, false, systemDark = true)
        )
        assertEquals(
            AppIconManager.ALIAS_LIGHT,
            AppIconManager.resolveAlias(AppIconChoice.AUTO, ThemeMode.SYSTEM, false, systemDark = false)
        )
    }

    @Test
    fun `manual choice wins over theme`() {
        assertEquals(
            AppIconManager.ALIAS_COZY,
            AppIconManager.resolveAlias(AppIconChoice.COZY, ThemeMode.AMOLED, true, systemDark = true)
        )
        assertEquals(
            AppIconManager.ALIAS_LIGHT,
            AppIconManager.resolveAlias(AppIconChoice.LIGHT, ThemeMode.DARK, false, systemDark = true)
        )
    }
}
