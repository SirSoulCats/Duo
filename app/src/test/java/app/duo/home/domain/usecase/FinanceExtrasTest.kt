package app.duo.home.domain.usecase

import app.duo.home.data.model.Expense
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PR-6: темп месяца, тепловая карта и CSV-экспорт — чистая логика. */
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

    // -------------------------------------------------------------- HeatmapMath

    @Test
    fun `cells cover every day of month`() {
        val cells = HeatmapMath.cells(YearMonth.of(2026, 12), emptyList())
        assertEquals(31, cells.size)
        assertEquals(LocalDate.of(2026, 12, 1), cells.first().date)
        assertEquals(LocalDate.of(2026, 12, 31), cells.last().date)
        assertTrue(cells.all { it.total == 0.0 })
    }

    @Test
    fun `cells sum expenses of that month only`() {
        val dec15 = millis(LocalDate.of(2026, 12, 15))
        val nov20 = millis(LocalDate.of(2026, 11, 20))
        val expenses = listOf(
            Expense(amount = 300.0, date = dec15),
            Expense(amount = 500.0, date = dec15),
            Expense(amount = 999.0, date = nov20),
            Expense(amount = 777.0, date = 0L),
        )
        val cells = HeatmapMath.cells(YearMonth.of(2026, 12), expenses)
        assertEquals(800.0, cells.first { it.date.dayOfMonth == 15 }.total, 0.01)
        assertEquals(0.0, cells.sumOf { it.total } - 800.0, 0.01)
    }

    @Test
    fun `settle rows are not counted`() {
        val dec15 = millis(LocalDate.of(2026, 12, 15))
        val cells = HeatmapMath.cells(YearMonth.of(2026, 12), listOf(Expense(amount = 500.0, date = dec15, kind = Expense.KIND_SETTLE)))
        assertEquals(0.0, cells.first { it.date.dayOfMonth == 15 }.total, 0.01)
    }

    @Test
    fun `alpha is zero for empty day and scales up to cap`() {
        assertEquals(0f, HeatmapMath.alpha(0.0, 1000.0), 0.001f)
        assertEquals(0f, HeatmapMath.alpha(100.0, 0.0), 0.001f)
        assertTrue(HeatmapMath.alpha(100.0, 1000.0) > HeatmapMath.alpha(50.0, 1000.0))
        assertEquals(0.85f, HeatmapMath.alpha(1000.0, 1000.0), 0.001f)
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
