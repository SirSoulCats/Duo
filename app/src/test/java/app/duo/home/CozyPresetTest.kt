package app.duo.home

import app.duo.home.core.theme.CozyPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CozyPresetTest {

    @Test
    fun `eight cozy presets are available`() {
        assertEquals(8, CozyPreset.entries.size)
    }

    @Test
    fun `all presets have russian labels`() {
        CozyPreset.entries.forEach { preset ->
            assertTrue("У пресета пустая подпись", preset.label.isNotBlank())
        }
    }

    @Test
    fun `nothing mono preset exists`() {
        assertTrue(CozyPreset.entries.any { it.label.contains("Nothing") })
    }
}
