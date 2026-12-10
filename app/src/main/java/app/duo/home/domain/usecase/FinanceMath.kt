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

/** Сумма по категории за месяц. */
data class CategoryTotal(val category: String, val total: Double, val share: Double)

/** Сводка по месяцу. */
data class MonthSummary(
    val month: YearMonth,
    val total: Double,
    val paidByMe: Double,
    val paidByPartner: Double,
    /** Моя доля (сколько «съел» я по правилам деления). */
    val myShare: Double,
    val partnerShare: Double,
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

/** Строка истории показаний с расходом относительно предыдущего. */
data class MeterRow(val reading: MeterReading, val delta: Double?, val cost: Double?)

object FinanceMath {
    private val periodFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    private val monthTitle: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", Locale("ru"))

    fun period(month: YearMonth): String = month.format(periodFormatter)
    fun period(date: LocalDate): String = period(YearMonth.from(date))
    fun monthOf(millis: Long): YearMonth = YearMonth.from(Dates.epochMillisToLocalDate(millis))
    fun monthTitle(month: YearMonth): String = month.format(monthTitle).replaceFirstChar { it.uppercase() }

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

    /** Сколько партнёр должен плательщику за эту трату. */
    fun otherShare(e: Expense): Double = e.amount * (1.0 - e.splitRatio.coerceIn(0.0, 1.0))

    /** Баланс за всё время: > 0 — партнёр должен мне, < 0 — я должен партнёру. Переводы «рассчитаться» учитываются как splitRatio = 0. */
    fun balance(expenses: List<Expense>, myUid: String?, partnerUid: String?): Double {
        if (myUid == null) return 0.0
        var b = 0.0
        expenses.forEach { e ->
            val share = otherShare(e)
            when (e.paidByUid) {
                myUid -> b += share
                partnerUid -> b -= share
            }
        }
        return b
    }

    fun inMonth(expenses: List<Expense>, month: YearMonth): List<Expense> = expenses.filter { it.date > 0 && monthOf(it.date) == month }

    fun summary(expenses: List<Expense>, month: YearMonth, myUid: String?, partnerUid: String?): MonthSummary {
        val list = inMonth(expenses, month).filter { !it.isSettle }
        val total = list.sumOf { it.amount }
        val byCat = list.groupBy { it.category.ifBlank { "Другое" } }.map { (c, l) -> CategoryTotal(c, l.sumOf { it.amount }, if (total > 0) l.sumOf { it.amount } / total else 0.0) }
            .sortedByDescending { it.total }
        var my = 0.0
        var partner = 0.0
        list.forEach { e ->
            val payerShare = e.amount * e.splitRatio.coerceIn(0.0, 1.0)
            val other = e.amount - payerShare
            when (e.paidByUid) {
                myUid -> { my += payerShare; partner += other }
                partnerUid -> { partner += payerShare; my += other }
                else -> { my += e.amount / 2; partner += e.amount / 2 }
            }
        }
        return MonthSummary(
            month = month,
            total = total,
            paidByMe = list.filter { it.paidByUid == myUid }.sumOf { it.amount },
            paidByPartner = list.filter { it.paidByUid == partnerUid }.sumOf { it.amount },
            myShare = my,
            partnerShare = partner,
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

    /** Сумма неоплаченных регулярных платежей за месяц (с известной суммой). */
    fun unpaidTotal(statuses: List<RecurringStatus>): Double = statuses.filter { !it.paid }.sumOf { it.payment.amount }

    /** История показаний одного счётчика (новые сверху) с расходом и стоимостью по тарифу. */
    fun meterRows(readings: List<MeterReading>, type: MeterType, tariff: Double): List<MeterRow> {
        val sorted = readings.filter { it.type == type.id }.sortedBy { it.date }
        val rows = sorted.mapIndexed { i, r ->
            val prev = sorted.getOrNull(i - 1)
            val delta = prev?.let { (r.value - it.value).takeIf { d -> d >= 0 } }
            MeterRow(r, delta, delta?.let { d -> if (tariff > 0) d * tariff else null })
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

    fun startOfDayMillis(date: LocalDate): Long = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
