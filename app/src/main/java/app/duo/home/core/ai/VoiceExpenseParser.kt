package app.duo.home.core.ai

import app.duo.home.data.model.ExpenseCategories
import java.time.LocalDate

/**
 * Голосовой ввод траты: локальные правила достают название, сумму, категорию и дату.
 * Разбор выполняется на устройстве, без сети и API-ключа.
 */
object VoiceExpenseParser {

    /** Результат структурирования. [amount]=0 — суммы в диктовке не было; [category]/[dateIso]=null — не распознаны. */
    data class Structured(
        val title: String,
        val amount: Double,
        val category: String? = null,
        val dateIso: String? = null,
    )

    /** Разбор локального текстового формата TITLE/AMOUNT/CATEGORY/DATE. */
    fun parse(output: String?): Structured? {
        if (output.isNullOrBlank()) return null
        var title: String? = null
        var amount: Double? = null
        var category: String? = null
        var dateIso: String? = null
        output.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("TITLE:", ignoreCase = true) -> title = t.substringAfter(':').trim()
                t.startsWith("AMOUNT:", ignoreCase = true) -> {
                    val raw = t.substringAfter(':').trim().replace(',', '.')
                    amount = raw.takeIf { it != "-" }?.toDoubleOrNull()?.takeIf { it > 0 }
                }
                t.startsWith("CATEGORY:", ignoreCase = true) ->
                    t.substringAfter(':').trim().takeIf { it.isNotBlank() && it != "-" }?.let { category = it }
                t.startsWith("DATE:", ignoreCase = true) -> {
                    val raw = t.substringAfter(':').trim()
                    if (raw.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
                        runCatching { java.time.LocalDate.parse(raw) }.getOrNull()?.let { dateIso = raw }
                    }
                }
            }
        }
        val cleanTitle = title?.takeIf { it.isNotBlank() }?.take(140) ?: return null
        val cleanAmount = amount ?: return null
        return Structured(cleanTitle, cleanAmount, category, dateIso)
    }

    /**
     * Локальный разбор диктовки без сети:
     *  - сумма: у валюты («350 руб», «50₽», «500 р.»), иначе первое число (запятая = десятичная);
     *  - дата: через [DatePhraseParser] (фраза вырезается, чтобы не попасть в сумму/название);
     *  - категория: [ExpenseCategories.guess] по ключевым словам (магазин/сервис);
     *  - название: убираем сумму, валюту и вводные глаголы («купил», «потратил»…).
     */
    fun plain(dictation: String, now: LocalDate = LocalDate.now()): Structured {
        val raw = dictation.trim()
        val dateMatch = DatePhraseParser.find(raw, now)
        val withoutDate = if (dateMatch != null) raw.removeRange(dateMatch.range) else raw

        val currency = Regex("""(\d+(?:[.,]\d+)?)\s*(?:рублями|рублях|рублей|рубля|руб|r\.?|₽|rub)""", RegexOption.IGNORE_CASE)
        val plainNumber = Regex("""(\d+(?:[.,]\d+)?)""")
        val amountMatch = currency.find(withoutDate) ?: plainNumber.find(withoutDate)
        val amount = amountMatch?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0

        var title = withoutDate
        amountMatch?.range?.let { title = title.removeRange(it) }
        title = title.replace(
            Regex(
                """^(купил[аи]?|куплю|потратил[аи]?|заплатил[аи]?|оплатил[аи]?|стоит|цена|стоимость|не забыть|надо|нужно|запланировал|заказал|заказать|оплатить|приобрёл|приобрела|взял[аи]?)(?![\p{L}\p{N}])[\s,:.!?\-–—]*""",
                RegexOption.IGNORE_CASE,
            ),
            " ",
        )
        title = title.replace(Regex("""\s{2,}"""), " ")
            .trim(' ', ',', '.', '-', ':', '«', '»')
        val cleanTitle = if (title.isBlank()) raw else title

        val category = if (cleanTitle.isNotBlank()) ExpenseCategories.guess(cleanTitle).takeIf { it != "Другое" } else null
        return Structured(title = cleanTitle, amount = amount, category = category, dateIso = dateMatch?.iso)
    }
}
