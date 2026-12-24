package app.duo.home.domain.usecase

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Expense
import java.time.LocalDate
import java.time.YearMonth

/**
 * PR-6 (идеи Cashew, только свои идеи): темп месяца и CSV-экспорт.
 * Чистая логика без Android — покрывается юнит-тестами.
 */
object PaceMath {
    /**
     * Темп расходов относительно месячного бюджета:
     * [expectedByNow] — сколько «по плану» потрачено к сегодняшнему дню,
     * [forecast] — прогноз суммы к концу месяца при текущем темпе.
     */
    data class Pace(val expectedByNow: Double, val forecast: Double, val overPace: Boolean)

    /** null, если бюджет не задан или месяц не текущий (для прошлых месяцев темп бессмыслен). */
    fun pace(spent: Double, budget: Double, today: LocalDate, month: YearMonth): Pace? {
        if (budget <= 0 || month != YearMonth.from(today)) return null
        val frac = today.dayOfMonth.toDouble() / month.lengthOfMonth()
        val expected = budget * frac
        val forecast = if (frac > 0) spent / frac else spent
        return Pace(expected, forecast, spent > expected)
    }
}

/** Экспорт трат в CSV: разделитель `;`, BOM UTF-8, числа с запятой — открывается в Excel RU. */
object CsvExport {
    fun expenses(rows: List<Expense>, nameOf: (String) -> String): String {
        val sb = StringBuilder("\uFEFFДата;Название;Категория;Сумма;Кто платил;Заметка\n")
        rows.sortedBy { it.date }.forEach { e ->
            val amount = String.format(java.util.Locale.US, "%.2f", e.amount).replace('.', ',')
            sb.append(
                listOf(
                    esc(if (e.date > 0) Dates.toIso(Dates.epochMillisToLocalDate(e.date)) else ""),
                    esc(e.title),
                    esc(e.category),
                    amount,
                    esc(nameOf(e.paidByUid)),
                    esc(e.note),
                ).joinToString(";"),
            ).append('\n')
        }
        return sb.toString()
    }

    private fun esc(v: String): String = "\"" + v.replace("\"", "\"\"") + "\""
}
