package app.duo.home.core.ai

import app.duo.home.data.model.ExpenseCategories
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/**
 * Умный голосовой ввод траты (PR-6, диктовка): диктовка → название, сумма, категория, дата.
 * [plain] работает без ключа (число из текста → сумма, остаток → название); с ключом Gemini
 * structured output через function calling ([decl]/[parseArgs], исследование 23.12 §2.1) —
 * построчный [parse] оставлен как legacy-путь.
 */
object VoiceExpenseParser {

    /** Результат структурирования. [amount]=0 — суммы в диктовке не было; [category]/[dateIso]=null — не распознаны. */
    data class Structured(
        val title: String,
        val amount: Double,
        val category: String? = null,
        val dateIso: String? = null,
    )

    fun prompt(dictation: String, categories: List<String>): String = buildString {
        appendLine("Ты помогаешь оформить трату в приложении для пары Duo (русский язык).")
        appendLine("Диктовка: «$dictation»")
        appendLine("Категории: ${categories.joinToString(", ")}")
        append("Вызови функцию set_expense: title — короткое название (магазин или что купили), с большой буквы, без смайликов; amount — сумма в рублях числом (без единиц), если суммы нет — поле не передавай; category — только из списка, если явно названа или однозначно понятна; date — YYYY-MM-DD только если назван конкретный день (сегодня, вчера, завтра, 15 декабря).")
    }

    /** Схема function calling: title обязателен; amount/category/date опциональны (нет суммы → plain). */
    fun decl(): GeminiClient.FunctionDecl = GeminiClient.FunctionDecl(
        name = "set_expense",
        description = "Оформить трату из диктовки: название, сумма, категория и дата",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("title", JSONObject().put("type", "string").put("description", "Короткое название траты, с большой буквы"))
                    .put("amount", JSONObject().put("type", "number").put("description", "Сумма в рублях, число без единиц"))
                    .put("category", JSONObject().put("type", "string").put("description", "Одна из названных категорий, если понятна"))
                    .put("date", JSONObject().put("type", "string").put("description", "Дата YYYY-MM-DD, если назван конкретный день")),
            )
            .put("required", JSONArray().put("title")),
    )

    /** Разбор аргументов functionCall; null — нет title или суммы (вызывающий оставляет plain). */
    fun parseArgs(args: JSONObject?): Structured? {
        if (args == null) return null
        val title = args.optString("title").trim().takeIf { it.isNotBlank() }?.take(140) ?: return null
        val amount = args.optDouble("amount", -1.0).takeIf { it > 0 } ?: return null
        val category = args.optString("category").trim().takeIf { it.isNotBlank() && it != "-" }
        val dateIso = args.optString("date").trim().takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }?.let { iso ->
            runCatching { java.time.LocalDate.parse(iso) }.getOrNull()?.let { iso }
        }
        return Structured(title, amount, category, dateIso)
    }

    /** Разбор построчного ответа модели (legacy); null — нет TITLE или AMOUNT (вызывающий оставляет plain-разбор). */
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
     * Разбор без ключа: название, сумма, категория и дата — правилами, офлайн.
     *  - сумма: у валюты («350 руб», «50₽», «500 р.»), иначе первое число (запятая = десятичная);
     *  - дата: через [DatePhraseParser] (фраза вырезается, чтобы не попасть в сумму/название);
     *  - категория: [ExpenseCategories.guess] по ключевым словам (магазин/сервис);
     *  - название: убираем сумму, валюту и вводные глаголы («купил», «потратил»…).
     * Gemini при наличии ключа перезаполняет умнее, но этот путь уже закрывает базовый
     * голосовой ввод трат без ключа.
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
                """^(купил[аи]?|куплю|потратил[аи]?|заплатил[аи]?|оплатил[аи]?|стоит|цена|стоимость|не забыть|надо|нужно|запланировал|заказал|заказать|оплатить|приобрёл|приобрела|взял[аи]?)\b[\s,:.!?\-–—]*""",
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
