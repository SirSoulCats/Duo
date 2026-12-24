package app.duo.home.core.ai

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Локальный разбор даты из русской речи → LocalDate / YYYY-MM-DD.
 * Без сети, без ключа, офлайн. Единый источник для задач ([VoiceTaskParser.plain])
 * и трат ([VoiceExpenseParser.plain]).
 *
 * Понимaет:
 *  - «сегодня» / «завтра» / «послезавтра» / «вчера»;
 *  - дни недели: «в пятницу», «по пятницам», «среду», «воскресенье» → ближайший такой день
 *    (если сказано про сегодняшний — берётся следующая неделя);
 *  - «25 декабря», «25 декабря 2026», «25.12.2026»;
 *  - «25.12» — только если однозначно день.месяц (день>12 или месяц>12), иначе не трогаем,
 *    чтобы не принять цену вроде «3.5» за дату;
 *  - «через 3 дня / недели / месяца / суток».
 *
 * Возвращает [Match] с диапазоном символов — вызывающий вырезает эту фразу из текста,
 * чтобы она не попала в заголовок. Если ничего не найдено — null (текст остаётся как есть).
 */
object DatePhraseParser {

    data class Match(val date: LocalDate, val range: IntRange) {
        val iso: String get() = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private val RU = Locale("ru", "RU")

    private val MONTHS = listOf(
        "январ" to 1, "феврал" to 2, "март" to 3, "апрел" to 4, "ма" to 5,
        "июн" to 6, "июл" to 7, "август" to 8, "сентябр" to 9, "октябр" to 10,
        "ноябр" to 11, "декабр" to 12,
    )

    private val DOW_ROOTS = listOf(
        "понедель" to DayOfWeek.MONDAY,
        "вторник" to DayOfWeek.TUESDAY,
        "сред" to DayOfWeek.WEDNESDAY,
        "четверг" to DayOfWeek.THURSDAY,
        "пятниц" to DayOfWeek.FRIDAY,
        "суббот" to DayOfWeek.SATURDAY,
        "воскресень" to DayOfWeek.SUNDAY,
    )

    private val RELATIVE = listOf(
        "послезавтра" to 2L,
        "завтра" to 1L,
        "сегодня" to 0L,
        "вчера" to -1L,
    )

    private val DOW = Regex(
        "(?:в|по|на)?\\s*(понедельник[ауем]*|вторник[ауем]*|сред[ауе]|четверг[ауем]*|пятниц[ауем]+|суббот[ауем]+|воскресень[еяюм]+)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val MONTHNAME = Regex(
        "\\b(\\d{1,2})\\s+(январ[ья]|феврал[ья]|март[ае]|апрел[ья]|ма[йя]|июн[ья]|июл[ья]|август[ае]|сентябр[ья]|октябр[ья]|ноябр[ья]|декабр[ья])(?:\\s+(\\d{4}|\\d{2}))?(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val NUMERIC = Regex("\\b(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{2,4}))?\\b")

    private val THROUGH = Regex(
        "через\\s+(\\d+)\\s*(день|дня|дней|сутк[аи]|недел[юиь]|месяц[аев]?)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    /** Найти первую дату в тексте. [now] — «сегодня» (по умолчанию реальное). */
    fun find(text: String, now: LocalDate = LocalDate.now()): Match? {
        val t = text.lowercase(RU)

        for ((word, delta) in RELATIVE) {
            val i = t.indexOf(word)
            if (i >= 0) return Match(now.plusDays(delta), i..(i + word.length - 1))
        }

        DOW.find(t)?.let { m ->
            val root = DOW_ROOTS.firstOrNull { m.groupValues[1].lowercase(RU).contains(it.first) }?.second
                ?: return null
            var days = ((root.value - now.dayOfWeek.value + 7) % 7).toLong()
            if (days == 0L) days = 7
            return Match(now.plusDays(days), m.range)
        }

        MONTHNAME.find(t)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return null
            if (day !in 1..31) return null
            val month = MONTHS.firstOrNull { m.groupValues[2].lowercase(RU).contains(it.first) }?.second
                ?: return null
            val year = resolveYear(m.groupValues[3], now) ?: return null
            return Match(coerceFuture(LocalDate.of(year, month, day), now), m.range)
        }

        NUMERIC.find(t)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            if (day !in 1..31 || month !in 1..12) return null
            val yearText = m.groupValues[3]
            val year = if (yearText.isBlank()) {
                // без года принимаем только однозначный d.m (день>12 или месяц>12),
                // иначе это может быть цена вроде «3.5» — не трогаем
                if (day > 12 || month > 12) now.year else return null
            } else {
                resolveYear(yearText, now) ?: return null
            }
            val date = LocalDate.of(year, month, day)
            return Match(if (yearText.isBlank()) coerceFuture(date, now) else date, m.range)
        }

        THROUGH.find(t)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2].lowercase(RU)
            val date = when {
                unit.startsWith("недел") -> now.plusDays(n * 7L)
                unit.startsWith("месяц") -> now.plusMonths(n.toLong())
                else -> now.plusDays(n.toLong())
            }
            return Match(date, m.range)
        }

        return null
    }

    /** Удобная обёртка: дата как YYYY-MM-DD или null. */
    fun parseIso(text: String, now: LocalDate = LocalDate.now()): String? = find(text, now)?.iso

    private fun resolveYear(yearStr: String, now: LocalDate): Int? {
        if (yearStr.isBlank()) return now.year
        val y = yearStr.toIntOrNull() ?: return null
        return if (y < 100) 2000 + y else y
    }

    /** Дата в прошлом считается следующим таким же числом (актуально для сроков). */
    private fun coerceFuture(date: LocalDate, now: LocalDate): LocalDate =
        if (date < now) date.plusYears(1) else date
}
