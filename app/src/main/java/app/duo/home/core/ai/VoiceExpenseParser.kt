package app.duo.home.core.ai

/**
 * Умный голосовой ввод траты (PR-6, диктовка): диктовка → название, сумма, категория, дата.
 * [plain] работает без ключа (число из текста → сумма, остаток → название); [prompt]/[parse]
 * с ключом Gemini приводят диктовку к структуре. Формат ответа — построчно, как в VoiceTaskParser.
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
        appendLine("Ответь строго четырьмя строками:")
        appendLine("TITLE: короткое название траты (магазин или что купили), с большой буквы, без смайликов и вводных слов")
        appendLine("AMOUNT: сумма в рублях — только число с точкой (350 или 1250.5); если суммы нет — ровно AMOUNT: -")
        appendLine("CATEGORY: одна из категорий списка, если она явно названа или однозначно понятна; иначе ровно CATEGORY: -")
        append("DATE: дата YYYY-MM-DD, если назван конкретный день (сегодня, вчера, завтра, 15 декабря); иначе ровно DATE: -")
    }

    /** Разбор ответа модели; null — нет TITLE или AMOUNT (вызывающий оставляет plain-разбор). */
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
     * Разбор без ключа: первое число в тексте → сумма (запятая = десятичная), остаток → название.
     * Работает мгновенно, Gemini при наличии ключа перезаполняет поля умнее.
     */
    fun plain(dictation: String): Structured {
        val raw = dictation.trim()
        val amountMatch = Regex("""(\d+(?:[.,]\d+)?)""").find(raw)
        val amount = amountMatch?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        val title = raw.replace(Regex("""\d+(?:[.,]\d+)?"""), "")
            .trim(' ', ',', '.', '-', ':', '«', '»')
            .replace(Regex("""\s{2,}"""), " ")
        return Structured(
            title = title.ifBlank { raw },
            amount = amount,
        )
    }
}
