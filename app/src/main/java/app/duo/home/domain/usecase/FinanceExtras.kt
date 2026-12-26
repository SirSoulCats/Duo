package app.duo.home.domain.usecase

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Expense
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToLong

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
    /** Суммы — в копейках. */
    data class Pace(val expectedByNow: Long, val forecast: Long, val overPace: Boolean)

    /** null, если бюджет не задан или месяц не текущий (для прошлых месяцев темп бессмыслен). */
    fun pace(spentKopecks: Long, budgetKopecks: Long, today: LocalDate, month: YearMonth): Pace? {
        if (budgetKopecks <= 0 || month != YearMonth.from(today)) return null
        val frac = today.dayOfMonth.toDouble() / month.lengthOfMonth()
        val expected = (budgetKopecks * frac).roundToLong()
        val forecast = if (frac > 0) (spentKopecks / frac).roundToLong() else spentKopecks
        return Pace(expected, forecast, spentKopecks > expected)
    }
}

/** Экспорт трат в CSV: разделитель `;`, BOM UTF-8, числа с запятой — открывается в Excel RU. */
object CsvExport {
    fun expenses(rows: List<Expense>, nameOf: (String) -> String): String {
        val sb = StringBuilder("\uFEFFДата;Название;Категория;Сумма;Кто платил;Заметка\n")
        rows.sortedBy { it.date }.forEach { e ->
            val amount = app.duo.home.core.util.Money.csvAmount(e.amountK).replace('.', ',')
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
