package app.duo.home.core.parcel

import app.duo.home.core.util.TextLimits
import java.time.LocalDate
import java.time.ZoneId

/**
 * Код выдачи и срок хранения, «прочитанные» цифрами со скриншота.
 *
 * ML Kit Text Recognition v2 on-device понимает только Latin/Chinese/Japanese/Korean/
 * Devanagari — кириллицы нет (google.com/ml-kit/vision/text-recognition/v2, issue
 * googlesamples/mlkit#801), поэтому адрес по-русски со скрина не извлечь (он приходит
 * из СМС/уведомлений), а цифры — можно: коды и даты набраны цифрами.
 */
data class ScreenDigits(
    val code: String = "",
    val deadline: Long? = null,
)

object ParcelScreenDigits {

    private val dateToken = Regex("""\b(\d{1,2})[./](\d{1,2})(?:[./](\d{2,4}))?\b""")
    private val codeToken = Regex("""\b(\d{4,8})\b""")

    /** `null` — на экране ничего похожего на код или срок посылки. */
    fun extract(text: String, today: LocalDate = LocalDate.now()): ScreenDigits? {
        // B4: OCR-текст может быть длинным — режем до единого INPUT_MAX, как прочие парсеры.
        val text = text.take(TextLimits.INPUT_MAX)
        if (text.isBlank()) return null

        val dates = dateToken.findAll(text).mapNotNull { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val month = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val yearRaw = m.groupValues[3].toIntOrNull()
            resolveDate(day, month, yearRaw, today)?.let { it to m.range }
        }.toList()

        // Срок: предпочитаем ближайшую будущую дату; если все прошедшие — самую позднюю
        // (просроченный срок хранения в ПВЗ — тоже сигнал).
        val deadlineDate = dates.map { it.first }.filter { !it.isBefore(today) }.minOrNull()
            ?: dates.map { it.first }.maxOrNull()
        val deadline = deadlineDate?.atTime(23, 59)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()

        val dateRanges = dates.map { it.second }
        val code = codeToken.findAll(text)
            .filter { m -> dateRanges.none { r -> m.range.first in r } } // не часть даты («2026»)
            .firstOrNull { m -> !isPriceLike(text, m.range) }
            ?.value

        if (code == null && deadline == null) return null
        return ScreenDigits(code = code.orEmpty(), deadline = deadline)
    }

    /** «12999 ₽» — цена, а не код: рядом знак рубля. */
    private fun isPriceLike(text: String, range: IntRange): Boolean {
        val after = text.substring(range.last + 1, minOf(range.last + 3, text.length))
        val before = text.substring(maxOf(range.first - 2, 0), range.first)
        return "₽" in after || "₽" in before
    }

    /** Без года — текущий (сроки хранения короткие, СМС приходит в год отправления); с годом — как есть, прошлое допустимо. */
    private fun resolveDate(day: Int, month: Int, yearRaw: Int?, today: LocalDate): LocalDate? {
        val year = yearRaw?.let { if (it < 100) 2000 + it else it } ?: today.year
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }
}
