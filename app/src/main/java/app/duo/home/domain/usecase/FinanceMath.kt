package app.duo.home.domain.usecase

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Expense
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.MeterType
import app.duo.home.data.model.RecurringPayment
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Сумма по подкатегории внутри родителя за месяц (Ф2), в копейках; [share] — доля от итога родителя. */
data class CategorySubTotal(val subcategory: String, val total: Long, val share: Double)

/** Сумма по категории за месяц (копейки). [subs] (Ф2) — разбивка по подкатегориям; сумма subs = [total]. */
data class CategoryTotal(
    val category: String,
    val total: Long,
    val share: Double,
    val subs: List<CategorySubTotal> = emptyList(),
)

/** Сводка по месяцу; суммы — в копейках. */
data class MonthSummary(
    val month: YearMonth,
    val total: Long,
    /** Кто сколько заплатил — просто статистика, без долгов. */
    val paidByMe: Long,
    val paidByPartner: Long,
    val byCategory: List<CategoryTotal>,
    val count: Int,
)

/** Состояние регулярного платежа в текущем месяце. */
data class RecurringStatus(
    val payment: RecurringPayment,
    val period: String,
    val dueDate: LocalDate,
    val paid: Boolean,
    /** Дней до срока (отрицательно — просрочен). */
    val daysLeft: Int,
) {
    val overdue: Boolean get() = !paid && daysLeft < 0
    val soon: Boolean get() = !paid && daysLeft in 0..3
}

/** Строка истории показаний с расходом относительно предыдущего; [cost] — в копейках. */
data class MeterRow(val reading: MeterReading, val delta: Double?, val cost: Long?)

object FinanceMath {
    private val periodFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    private val monthTitle: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", Locale("ru"))

    fun period(month: YearMonth): String = month.format(periodFormatter)
    fun period(date: LocalDate): String = period(YearMonth.from(date))
    fun monthOf(millis: Long): YearMonth = YearMonth.from(Dates.epochMillisToLocalDate(millis))
    fun monthTitle(month: YearMonth): String = month.format(monthTitle).replaceFirstChar { it.uppercase() }

    /** У2: переход к произвольному периоду из шапки — не дальше текущего месяца (будущее не смотрим). */
    fun boundMonth(target: YearMonth, current: YearMonth): YearMonth = minOf(target, current)

    /** Копейки → целые рубли с группировкой («1 234 ₽»). */
    fun moneyK(kopecks: Long): String = app.duo.home.core.util.Money.formatKopecks(kopecks)

    /** Копейки → с копейками, если они есть («1 234,56 ₽»). */
    fun moneyExactK(kopecks: Long): String = app.duo.home.core.util.Money.formatKopecksExact(kopecks)

    fun money(v: Double): String {
        val r = abs(v).roundToInt()
        val grouped = r.toString().reversed().chunked(3).joinToString(" ").reversed()
        return (if (v < 0) "−" else "") + grouped + " ₽"
    }

    /** Деньги с копейками, если они есть: 1 234,50 ₽. */
    fun moneyExact(v: Double): String {
        val kop = (abs(v) * 100).roundToLong() % 100
        if (kop == 0L) return money(v)
        val whole = money(abs(v).toLong().toDouble()).removeSuffix(" ₽")
        return (if (v < 0) "−" else "") + whole + "," + "%02d".format(kop) + " ₽"
    }

    /** Траты месяца (устаревшие «переводы» не считаются). */
    fun inMonth(expenses: List<Expense>, month: YearMonth): List<Expense> = expenses.filter { !it.isSettle && it.date > 0 && monthOf(it.date) == month }

    /**
     * У3: фильтр списка по категории и плательщику — точное совпадение, null — без фильтра (можно оба сразу).
     * Ф2: [subcategory] дополнительно сужает до пары (категория, подкатегория); null — любая подкатегория.
     */
    fun applyFilters(list: List<Expense>, category: String?, payer: String?, subcategory: String? = null): List<Expense> = list
        .let { l -> if (category == null) l else l.filter { (it.category.ifBlank { "Другое" }) == category } }
        .let { l -> if (subcategory == null) l else l.filter { it.subcategory == subcategory } }
        .let { l -> if (payer == null) l else l.filter { it.paidByUid == payer } }

    fun summary(expenses: List<Expense>, month: YearMonth, myUid: String?, partnerUid: String?): MonthSummary {
        val list = inMonth(expenses, month)
        val total = list.sumOf { it.amountK }
        val byCat = list.groupBy { it.category.ifBlank { "Другое" } }.map { (c, l) ->
            val catTotal = l.sumOf { it.amountK }
            // Ф2: разбивка по подкатегориям (пустая — «без подкатегории»); сумма subs = итог родителя.
            val subs = l.groupBy { it.subcategory }.map { (sub, sl) ->
                val subTotal = sl.sumOf { it.amountK }
                CategorySubTotal(sub, subTotal, if (catTotal > 0) subTotal.toDouble() / catTotal else 0.0)
            }.sortedByDescending { it.total }
            CategoryTotal(c, catTotal, if (total > 0) catTotal.toDouble() / total else 0.0, subs)
        }.sortedByDescending { it.total }
        return MonthSummary(
            month = month,
            total = total,
            paidByMe = list.filter { it.paidByUid == myUid }.sumOf { it.amountK },
            paidByPartner = list.filter { partnerUid != null && it.paidByUid == partnerUid }.sumOf { it.amountK },
            byCategory = byCat,
            count = list.size,
        )
    }

    /** Статусы регулярных платежей на месяц [month] (срок — dayOfMonth, с поправкой на короткие месяцы). */
    fun recurringStatuses(payments: List<RecurringPayment>, month: YearMonth, today: LocalDate): List<RecurringStatus> {
        val p = period(month)
        return payments.filter { it.active }.map { r ->
            val due = month.atDay(r.dayOfMonth.coerceIn(1, month.lengthOfMonth()))
            val paid = r.lastPaidPeriod >= p && r.lastPaidPeriod.isNotBlank()
            RecurringStatus(r, p, due, paid, java.time.temporal.ChronoUnit.DAYS.between(today, due).toInt())
        }.sortedWith(compareBy<RecurringStatus> { it.paid }.thenBy { it.dueDate })
    }

    /** За сколько дней до срока напоминаем о регулярном платеже. */
    val REMINDER_DAYS: Set<Int> = setOf(5, 3, 2, 1, 0)

    /** Напоминание о платеже на сегодня: ближайший неоплаченный срок (в этом или следующем месяце), если до него 5/3/2/1/0 дней. */
    data class Reminder(val payment: RecurringPayment, val period: String, val dueDate: LocalDate, val daysLeft: Int) {
        val key: String get() = "${payment.id}:$period:$daysLeft"
    }

    fun remindersFor(payments: List<RecurringPayment>, today: LocalDate): List<Reminder> {
        val months = listOf(YearMonth.from(today), YearMonth.from(today).plusMonths(1))
        return payments.filter { it.active }.mapNotNull { r ->
            months.asSequence()
                .map { m ->
                    val due = m.atDay(r.dayOfMonth.coerceIn(1, m.lengthOfMonth()))
                    val paid = r.lastPaidPeriod.isNotBlank() && r.lastPaidPeriod >= period(m)
                    Reminder(r, period(m), due, java.time.temporal.ChronoUnit.DAYS.between(today, due).toInt()) to paid
                }
                .firstOrNull { (rem, paid) -> !paid && rem.daysLeft >= 0 }
                ?.first
                ?.takeIf { it.daysLeft in REMINDER_DAYS }
        }
    }

    /** Сумма неоплаченных регулярных платежей за месяц (с известной суммой), в копейках. */
    fun unpaidTotal(statuses: List<RecurringStatus>): Long = statuses.filter { !it.paid }.sumOf { it.payment.amountK }

    /** История показаний одного счётчика (новые сверху) с расходом и стоимостью по тарифу. */
    fun meterRows(readings: List<MeterReading>, type: MeterType, tariffKopecks: Long): List<MeterRow> {
        val sorted = readings.filter { it.type == type.id }.sortedBy { it.date }
        val rows = sorted.mapIndexed { i, r ->
            val prev = sorted.getOrNull(i - 1)
            val delta = prev?.let { (r.value - it.value).takeIf { d -> d >= 0 } }
            MeterRow(r, delta, delta?.let { d -> if (tariffKopecks > 0) (d * tariffKopecks).roundToLong() else null })
        }
        return rows.reversed()
    }

    /** Последнее показание каждого счётчика. */
    fun lastReading(readings: List<MeterReading>, type: MeterType): MeterReading? = readings.filter { it.type == type.id }.maxByOrNull { it.date }

    /** Текст для передачи показаний (в УК / госуслуги / мессенджер). */
    fun readingsText(readings: List<MeterReading>, types: List<MeterType>, month: YearMonth): String = buildString {
        append("Показания за ").append(monthTitle(month).lowercase()).append(":\n")
        types.forEach { t ->
            val last = lastReading(readings, t) ?: return@forEach
            append(t.emoji).append(' ').append(t.title).append(": ").append(formatReading(last.value)).append(' ').append(t.unit).append('\n')
        }
    }.trimEnd()

    fun formatReading(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    /** Разбор суммы из поля ввода: «1 234,50» → 1234.5. */
    fun parseAmount(s: String): Double? = s.replace(" ", "").replace("\u00a0", "").replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }

    /**
     * Арифметическое выражение для калькулятора: «150+30×2» → 210 (знаки ×, ÷, − принимаются).
     * Поддерживает + − * /, скобки, запятую как десятичный разделитель.
     * null — пусто, мусор, незакрытая скобка или нечисловой результат (деление на 0).
     */
    fun evalExpression(input: String): Double? {
        val src = input.replace('−', '-').replace('×', '*').replace('÷', '/')
            .replace('\u00a0', ' ').replace(',', '.').filter { !it.isWhitespace() }
        if (src.isEmpty()) return null
        val pos = IntArray(1)
        val value = parseTerm(src, pos) ?: return null
        if (pos[0] != src.length) return null
        return value.takeIf { it.isFinite() }
    }

    private fun parseTerm(s: String, pos: IntArray): Double? {
        var v = parseFactor(s, pos) ?: return null
        while (pos[0] < s.length && (s[pos[0]] == '+' || s[pos[0]] == '-')) {
            val op = s[pos[0]++]
            val r = parseFactor(s, pos) ?: return null
            v = if (op == '+') v + r else v - r
        }
        return v
    }

    private fun parseFactor(s: String, pos: IntArray): Double? {
        var v = parseUnary(s, pos) ?: return null
        while (pos[0] < s.length && (s[pos[0]] == '*' || s[pos[0]] == '/')) {
            val op = s[pos[0]++]
            val r = parseUnary(s, pos) ?: return null
            v = if (op == '*') v * r else v / r
        }
        return v
    }

    private fun parseUnary(s: String, pos: IntArray): Double? {
        if (pos[0] < s.length && (s[pos[0]] == '-' || s[pos[0]] == '+')) {
            val neg = s[pos[0]] == '-'
            pos[0]++
            val v = parseUnary(s, pos) ?: return null
            return if (neg) -v else v
        }
        return parsePrimary(s, pos)
    }

    private fun parsePrimary(s: String, pos: IntArray): Double? {
        if (pos[0] < s.length && s[pos[0]] == '(') {
            pos[0]++
            val v = parseTerm(s, pos) ?: return null
            if (pos[0] >= s.length || s[pos[0]] != ')') return null
            pos[0]++
            return v
        }
        val start = pos[0]
        while (pos[0] < s.length && (s[pos[0]].isDigit() || s[pos[0]] == '.')) pos[0]++
        if (start == pos[0]) return null
        return s.substring(start, pos[0]).toDoubleOrNull()
    }

    fun startOfDayMillis(date: LocalDate): Long = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** У12 фаза 3: есть ли несохранённые правки траты (редактор собрал [edited] так же, как для сохранения). */
    fun expenseDirty(initial: Expense, edited: Expense): Boolean =
        edited.title != initial.title ||
            abs(edited.amount - initial.amount) > 0.001 ||
            edited.category != initial.category ||
            edited.subcategory != initial.subcategory ||
            edited.paidByUid != initial.paidByUid ||
            edited.date != initial.date ||
            edited.note != initial.note

    /** У12 фаза 3: есть ли несохранённые правки регулярного платежа. */
    fun recurringDirty(initial: RecurringPayment, edited: RecurringPayment): Boolean =
        edited.title != initial.title ||
            abs(edited.amount - initial.amount) > 0.001 ||
            edited.dayOfMonth != initial.dayOfMonth ||
            edited.category != initial.category ||
            edited.active != initial.active ||
            edited.note != initial.note

    /**
     * Ф1 «Разделить чек»: по итогу чека и введённым суммам частей — полный список сумм,
     * где последняя часть получает остаток. Считаем в копейках, чтобы сумма сходилась точно.
     * null — если частей нет, какая-то сумма ≤ 0 или введенные уже ≥ итога (остаток не положителен).
     */
    fun splitAmounts(total: Double, entered: List<Double>): List<Double>? {
        if (entered.isEmpty()) return null
        val totalCents = (total * 100).roundToLong()
        if (totalCents <= 0) return null
        val enteredCents = entered.map { (it * 100).roundToLong() }
        if (enteredCents.any { it <= 0 }) return null
        val rest = totalCents - enteredCents.sum()
        if (rest <= 0) return null
        return (enteredCents + rest).map { it / 100.0 }
    }
}
