package app.duo.home.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Утилиты дат: ISO-строки в Firestore, человекочитаемый вывод на русском. */
object Dates {
    private val ru = Locale("ru", "RU")
    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val humanFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(ru)

    fun now(): Long = System.currentTimeMillis()

    fun toIso(date: LocalDate): String = date.format(isoFormatter)

    fun fromIso(iso: String?): LocalDate? = iso?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it, isoFormatter) }.getOrNull() }

    fun human(iso: String?): String = fromIso(iso)?.format(humanFormatter) ?: "не указана"

    fun epochMillisToLocalDate(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    /**
     * Миллисекунды для Material DatePicker: Material ТРЕБУЕТ UTC (полночь UTC).
     * Обычный [epochMillisToLocalDate] (systemDefault) здесь использовать нельзя —
     * в поясах UTC− дата уедет на день назад. Парная обратная — [dateFromPickerMillis].
     */
    fun pickerMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()

    /** Дата из миллисекунд DatePicker (UTC) — обратная к [pickerMillis], без сдвига в любом поясе. */
    fun dateFromPickerMillis(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()

    /** «Вместе уже N дней» */
    fun daysTogether(startIso: String?): Long? = fromIso(startIso)?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }?.takeIf { it >= 0 }

    fun pluralDays(n: Long): String {
        val mod10 = n % 10
        val mod100 = n % 100
        val word = when {
            mod100 in 11L..14L -> "дней"
            mod10 == 1L -> "день"
            mod10 in 2L..4L -> "дня"
            else -> "дней"
        }
        return "$n $word"
    }
}
