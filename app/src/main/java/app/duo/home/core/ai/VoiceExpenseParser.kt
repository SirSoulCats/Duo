package app.duo.home.core.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Умный голосовой ввод траты (PR-6, диктовка): диктовка → название, сумма, категория, дата.
 * [plain] работает без ключа (число из текста → сумма, остаток → название); с ключом Gemini
 * structured output через function calling ([decl]/[parseArgs], исследование 23.12 §2.1) —
 * построчный [parse] оставлен как legacy-путь.
 */
object VoiceExpenseParser {

    /** Результат структурирования. [amountKopecks]=0 — суммы в диктовке не было; [category]/[dateIso]=null — не распознаны. */
    data class Structured(
        val title: String,
        val amountKopecks: Long,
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
        // Сумма ИИ приходит JSON-числом: переводим в копейки из строкового вида (без Double-арифметики денег).
        val amountRaw = args.opt("amount")?.toString() ?: return null
        val amountKopecks = app.duo.home.core.util.Money.parseRublesToKopecks(amountRaw)?.takeIf { it > 0 } ?: return null
        val category = args.optString("category").trim().takeIf { it.isNotBlank() && it != "-" }
        val dateIso = args.optString("date").trim().takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }?.let { iso ->
            runCatching { java.time.LocalDate.parse(iso) }.getOrNull()?.let { iso }
        }
        return Structured(title, amountKopecks, category, dateIso)
    }

    /** Разбор построчного ответа модели (legacy); null — нет TITLE или AMOUNT (вызывающий оставляет plain-разбор). */
    fun parse(output: String?): Structured? {
        if (output.isNullOrBlank()) return null
        var title: String? = null
        var amountKopecks: Long? = null
        var category: String? = null
        var dateIso: String? = null
        output.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("TITLE:", ignoreCase = true) -> title = t.substringAfter(':').trim()
                t.startsWith("AMOUNT:", ignoreCase = true) -> {
                    val raw = t.substringAfter(':').trim().replace(',', '.')
                    amountKopecks = raw.takeIf { it != "-" }?.let { app.duo.home.core.util.Money.parseRublesToKopecks(it) }?.takeIf { it > 0 }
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
        val cleanAmount = amountKopecks ?: return null
        return Structured(cleanTitle, cleanAmount, category, dateIso)
    }

    /**
     * Разбор без ключа: первое число в тексте → сумма (запятая = десятичная), остаток → название.
     * Работает мгновенно, Gemini при наличии ключа перезаполняет поля умнее.
     */
    fun plain(dictation: String): Structured {
        val raw = dictation.trim()
        val amountMatch = Regex("""(\d+(?:[.,]\d+)?)""").find(raw)
        val amountKopecks = amountMatch?.groupValues?.get(1)?.let { app.duo.home.core.util.Money.parseRublesToKopecks(it) } ?: 0L
        val title = raw.replace(Regex("""\d+(?:[.,]\d+)?"""), "")
            .trim(' ', ',', '.', '-', ':', '«', '»')
            .replace(Regex("""\s{2,}"""), " ")
        return Structured(
            title = title.ifBlank { raw },
            amountKopecks = amountKopecks,
        )
    }
}
