package app.duo.home.domain.usecase

import app.duo.home.data.model.Expense
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PR-6: темп месяца и CSV-экспорт — чистая логика. */
class FinanceExtrasTest {

    private fun millis(d: LocalDate): Long = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ------------------------------------------------------------------ PaceMath

    @Test
    fun `pace is null without budget`() {
        assertNull(PaceMath.pace(spent = 1000.0, budget = 0.0, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12)))
    }

    @Test
    fun `pace is null outside current month`() {
        assertNull(PaceMath.pace(spent = 1000.0, budget = 30000.0, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 11)))
    }

    @Test
    fun `pace mid month computes expected forecast and over-pace flag`() {
        // 15 декабря из 31 → доля 15/31; бюджет 31000 → expected = 15000 ровно.
        val p = PaceMath.pace(spent = 16000.0, budget = 31000.0, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12))!!
        assertEquals(15000.0, p.expectedByNow, 0.01)
        assertEquals(16000.0 / (15.0 / 31.0), p.forecast, 0.01)
        assertTrue(p.overPace)
    }

    @Test
    fun `pace under expected is not over pace`() {
        val p = PaceMath.pace(spent = 10000.0, budget = 31000.0, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12))!!
        assertFalse(p.overPace)
    }

    // ---------------------------------------------------------------- CsvExport

    @Test
    fun `csv starts with bom header and semicolons`() {
        val csv = CsvExport.expenses(emptyList()) { "Я" }
        assertTrue(csv.startsWith("\uFEFFДата;Название;Категория;Сумма;Кто платил;Заметка"))
    }

    @Test
    fun `csv formats amount with comma`() {
        val e = Expense(title = "Кофе", amount = 1234.5, date = millis(LocalDate.of(2026, 12, 15)))
        val csv = CsvExport.expenses(listOf(e)) { "Я" }
        assertTrue(csv.contains("1234,50"))
        assertTrue(csv.contains("\"2026-12-15\""))
    }

    @Test
    fun `csv escapes quotes in fields`() {
        val e = Expense(title = "Кофе \"двойной\"", amount = 100.0, date = millis(LocalDate.of(2026, 12, 15)))
        val csv = CsvExport.expenses(listOf(e)) { "Я" }
        assertTrue(csv.contains("\"Кофе \"\"двойной\"\"\""))
    }
}
