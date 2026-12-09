package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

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
