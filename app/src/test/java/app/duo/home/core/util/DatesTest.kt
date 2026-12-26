package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class DatesTest {

    @Test
    fun `iso round trip`() {
        val date = LocalDate.of(2024, 2, 29)
        assertEquals("2024-02-29", Dates.toIso(date))
        assertEquals(date, Dates.fromIso("2024-02-29"))
    }

    @Test
    fun `invalid iso is null`() {
        assertNull(Dates.fromIso(""))
        assertNull(Dates.fromIso(null))
        assertNull(Dates.fromIso("29.02.2024"))
    }

    @Test
    fun `picker round trip is exact in any default zone`() {
        // C1: DatePicker живёт в UTC; round-trip обязан быть точен и в UTC−, и в UTC+.
        val original = TimeZone.getDefault()
        val dates = listOf(
            LocalDate.of(2024, 2, 29),   // високосный день
            LocalDate.of(2026, 12, 25),
            LocalDate.of(1970, 1, 1),
            LocalDate.of(2038, 1, 19),
        )
        try {
            for (zone in listOf("America/New_York", "Europe/Samara", "Pacific/Kiritimati", "UTC")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                for (d in dates) {
                    assertEquals("$zone $d", d, Dates.dateFromPickerMillis(Dates.pickerMillis(d)))
                }
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `system-default conversion of picker millis shifts west of UTC - documenting the hazard`() {
        // Почему пикеру нужен именно UTC: полночь UTC в Нью-Йорке — прошлый вечер.
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val d = LocalDate.of(2026, 12, 25)
            assertEquals(LocalDate.of(2026, 12, 24), Dates.epochMillisToLocalDate(Dates.pickerMillis(d)))
            assertEquals(d, Dates.dateFromPickerMillis(Dates.pickerMillis(d)))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `russian plural for days`() {
        assertEquals("1 день", Dates.pluralDays(1))
        assertEquals("2 дня", Dates.pluralDays(2))
        assertEquals("5 дней", Dates.pluralDays(5))
        assertEquals("11 дней", Dates.pluralDays(11))
        assertEquals("21 день", Dates.pluralDays(21))
        assertEquals("112 дней", Dates.pluralDays(112))
        assertEquals("1000 дней", Dates.pluralDays(1000))
    }
}
