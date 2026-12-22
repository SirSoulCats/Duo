package app.duo.home.core.parcel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ParcelScreenDigitsTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 12)

    @Test
    fun `pickup code digits are extracted`() {
        val r = ParcelScreenDigits.extract("Your pickup code: 4455 — show this screen", today)
        assertNotNull(r)
        assertEquals("4455", r!!.code)
    }

    @Test
    fun `single date becomes storage deadline`() {
        val r = ParcelScreenDigits.extract("Pick up until 25.12.2026", today)
        assertNotNull(r)
        assertNotNull(r!!.deadline)
        val day = java.time.Instant.ofEpochMilli(r.deadline!!).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 25), day)
    }

    @Test
    fun `price with ruble sign is not a code`() {
        val r = ParcelScreenDigits.extract("12999 ₽ · code 7788", today)
        assertNotNull(r)
        assertEquals("7788", r!!.code)
    }

    @Test
    fun `date tokens are not codes`() {
        // «2026» — четырёхзначная часть даты, кодом не считается.
        val r = ParcelScreenDigits.extract("12.07.2026", today)
        assertNotNull(r)
        assertEquals("", r!!.code)
        assertNotNull(r.deadline)
    }

    @Test
    fun `past date still gives deadline — overdue is a signal`() {
        val r = ParcelScreenDigits.extract("01.07.2026", today)
        assertNotNull(r)
        val day = java.time.Instant.ofEpochMilli(r!!.deadline!!).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 7, 1), day)
    }

    @Test
    fun `nearest future date wins among several`() {
        val r = ParcelScreenDigits.extract("25.12.2026 or 01.01.2027", today)
        assertNotNull(r)
        val day = java.time.Instant.ofEpochMilli(r!!.deadline!!).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 25), day)
    }

    @Test
    fun `plain text without signals is null`() {
        assertNull(ParcelScreenDigits.extract("Hello world, nothing here", today))
    }
}
