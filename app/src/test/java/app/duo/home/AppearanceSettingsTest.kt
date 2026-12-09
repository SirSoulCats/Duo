package app.duo.home

import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.IconPreference
import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun `nothing mode always wins over manual icon`() {
        val settings = AppearanceSettings(
            nothingMode = true,
            iconPreference = IconPreference.MANUAL,
            manualIcon = AppIconVariant.COZY
        )
        assertEquals(AppIconVariant.NOTHING, settings.resolveIcon(isSystemDark = false))
    }

    @Test
    fun `auto mode follows system darkness`() {
        val settings = AppearanceSettings(iconPreference = IconPreference.AUTO)
        assertEquals(AppIconVariant.LIGHT, settings.resolveIcon(isSystemDark = false))
        assertEquals(AppIconVariant.DARK, settings.resolveIcon(isSystemDark = true))
    }

    @Test
    fun `manual mode keeps the chosen icon`() {
        val settings = AppearanceSettings(
            iconPreference = IconPreference.MANUAL,
            manualIcon = AppIconVariant.COZY
        )
        assertEquals(AppIconVariant.COZY, settings.resolveIcon(isSystemDark = true))
    }
}
