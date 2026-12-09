package app.duo.home.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSettingsTest {

    @Test
    fun `nothing phone starts with nothing style`() {
        val settings = ThemeSettings.defaultFor("Nothing")
        assertTrue(settings.nothingMode)
        assertEquals(ThemeMode.AMOLED, settings.mode)
        assertEquals(PalettePreset.NOTHING_MONO.id, settings.paletteId)
    }

    @Test
    fun `other phones start with cozy material 3`() {
        val settings = ThemeSettings.defaultFor("Xiaomi")
        assertFalse(settings.nothingMode)
        assertEquals(ThemeMode.SYSTEM, settings.mode)
        assertEquals(PalettePreset.LATTE.id, settings.paletteId)
    }

    @Test
    fun `manufacturer check is case insensitive`() {
        assertTrue(ThemeSettings.defaultFor("NOTHING").nothingMode)
        assertTrue(ThemeSettings.defaultFor("nothing").nothingMode)
    }

    @Test
    fun `custom color wins as seed`() {
        val settings = ThemeSettings(
            paletteId = PalettePreset.CUSTOM_ID,
            customColorArgb = 0xFF112233,
        )
        assertEquals(0xFF112233, settings.seedColorArgb)
    }

    @Test
    fun `preset seed used when no custom color`() {
        val settings = ThemeSettings(paletteId = PalettePreset.SEA.id)
        assertEquals(PalettePreset.SEA.seed, settings.seedColorArgb)
    }

    @Test
    fun `icon aliases point at manifest components`() {
        assertEquals("app.duo.home.DuoIconNothing", IconVariant.NOTHING.alias)
        assertEquals("app.duo.home.DuoIconCozy", IconVariant.COZY.alias)
        assertNull(IconMode.entries.find { it.name == "UNKNOWN" })
    }
}
