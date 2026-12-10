package app.duo.home.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class NotificationSettingsTest {

    private val overnight = NotificationSettings(quietEnabled = true, quietFromMinutes = 23 * 60, quietToMinutes = 8 * 60)

    @Test
    fun `тихие часы через полночь`() {
        assertTrue(overnight.isQuietNow(LocalTime.of(23, 0)))
        assertTrue(overnight.isQuietNow(LocalTime.of(2, 30)))
        assertTrue(overnight.isQuietNow(LocalTime.of(7, 59)))
        assertFalse(overnight.isQuietNow(LocalTime.of(8, 0)))
        assertFalse(overnight.isQuietNow(LocalTime.of(12, 0)))
        assertFalse(overnight.isQuietNow(LocalTime.of(22, 59)))
    }

    @Test
    fun `тихие часы внутри дня`() {
        val nap = NotificationSettings(quietFromMinutes = 13 * 60, quietToMinutes = 15 * 60)
        assertTrue(nap.isQuietNow(LocalTime.of(14, 0)))
        assertFalse(nap.isQuietNow(LocalTime.of(15, 0)))
        assertFalse(nap.isQuietNow(LocalTime.of(1, 0)))
    }

    @Test
    fun `выключенные тихие часы никогда не тихие`() {
        assertFalse(overnight.copy(quietEnabled = false).isQuietNow(LocalTime.of(3, 0)))
    }

    @Test
    fun `подпись времени`() {
        assertEquals("08:00", NotificationSettings.label(8 * 60))
        assertEquals("23:30", NotificationSettings.label(23 * 60 + 30))
        assertEquals("00:00", NotificationSettings.label(0))
    }
}
