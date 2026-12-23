package app.duo.home.domain.usecase

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Expense
import java.time.LocalDate
import java.time.YearMonth

/**
 * PR-6 (идеи Cashew, только свои идеи): темп месяца, тепловая карта и CSV-экспорт.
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

/** Тепловая карта месяца: по ячейке на день, интенсивность — сумма трат дня. */
object HeatmapMath {
    data class Cell(val date: LocalDate, val total: Double)

    /** Все дни месяца с суммами трат («переводы» settle не считаем). */
    fun cells(month: YearMonth, expenses: List<Expense>): List<Cell> {
        val totals = mutableMapOf<LocalDate, Double>()
        for (e in expenses) {
            if (e.isSettle || e.date <= 0) continue
            val d = Dates.epochMillisToLocalDate(e.date)
            if (YearMonth.from(d) != month) continue
            totals[d] = (totals[d] ?: 0.0) + e.amount
        }
        return (1..month.lengthOfMonth()).map { day ->
            val date = month.atDay(day)
            Cell(date, totals[date] ?: 0.0)
        }
    }

    /** Прозрачность ячейки: 0 — пустой день, иначе 0.12…0.85 по отношению к максимуму месяца. */
    fun alpha(total: Double, max: Double): Float {
        if (total <= 0 || max <= 0) return 0f
        return (0.12 + 0.73 * (total / max)).toFloat().coerceIn(0.12f, 0.85f)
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
