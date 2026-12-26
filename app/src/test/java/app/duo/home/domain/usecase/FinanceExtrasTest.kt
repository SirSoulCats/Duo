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
        assertNull(PaceMath.pace(spentKopecks = 100_000, budgetKopecks = 0, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12)))
    }

    @Test
    fun `pace is null outside current month`() {
        assertNull(PaceMath.pace(spentKopecks = 100_000, budgetKopecks = 3_000_000, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 11)))
    }

    @Test
    fun `pace mid month computes expected forecast and over-pace flag`() {
        // 15 декабря из 31 → доля 15/31; бюджет 31000 ₽ (3 100 000 коп.) → expected = 1 500 000 коп. ровно.
        val p = PaceMath.pace(spentKopecks = 1_600_000, budgetKopecks = 3_100_000, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12))!!
        assertEquals(1_500_000L, p.expectedByNow)
        assertEquals(3_306_667L, p.forecast)
        assertTrue(p.overPace)
    }

    @Test
    fun `pace under expected is not over pace`() {
        val p = PaceMath.pace(spentKopecks = 1_000_000, budgetKopecks = 3_100_000, today = LocalDate.of(2026, 12, 15), month = YearMonth.of(2026, 12))!!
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
