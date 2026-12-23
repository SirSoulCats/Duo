package app.duo.home.core.ai

import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput

/**
 * Ф11 (23.12): голосовой ввод покупок — по образцу [VoiceExpenseParser].
 * [plain] работает без ключа: диктовка «2 молока, 10 яиц и хлеб» режется через запятые/«и»,
 * каждая часть разбирается [ShoppingInput.parse] («N единиц название»).
 * [prompt]/[parse] с ключом Gemini приводят диктовку к списку позиций со сроком годности.
 */
object VoiceShoppingParser {

    /** Одна позиция списка: название, количество, единица и срок в днях (null — срок не назван). */
    data class Structured(
        val title: String,
        val quantity: Double = 1.0,
        val unit: String = "шт",
        val expiryDays: Int? = null,
    )

    fun prompt(dictation: String): String = buildString {
        appendLine("Ты помогаешь оформить список покупок в приложении для пары Duo (русский язык).")
        appendLine("Диктовка: «$dictation»")
        appendLine("Верни по одной строке на позицию, строго в формате:")
        appendLine("ITEM: название | количество | единица | срок в днях")
        appendLine("Единицы: ${ShoppingCatalog.units.joinToString(", ")}.")
        appendLine("Срок — целое число дней от покупки (молочное 3–7, фрукты и овощи 5–7, мясо и рыба 1–2, хлеб 2–3, бакалея и консервы 180–365); если срок неуместен — ровно прочерк -.")
        appendLine("Без пояснений, нумерации и лишних строк.")
    }

    /** Разбор ответа модели; null — ни одной валидной позиции (вызывающий оставляет plain-разбор). */
    fun parse(output: String?): List<Structured>? {
        if (output.isNullOrBlank()) return null
        val items = output.lineSequence().mapNotNull { line ->
            val t = line.trim()
            if (!t.startsWith("ITEM:", ignoreCase = true)) return@mapNotNull null
            val parts = t.substringAfter(':').split('|').map { it.trim() }
            val title = parts.getOrNull(0)?.takeIf { it.isNotBlank() && it != "-" }?.take(140) ?: return@mapNotNull null
            val quantity = parts.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
            val unitRaw = parts.getOrNull(2).orEmpty()
            val unit = unitRaw.takeIf { it.isNotBlank() && it != "-" && it in ShoppingCatalog.units } ?: "шт"
            val days = parts.getOrNull(3)
                ?.takeIf { it.isNotBlank() && it != "-" }
                ?.toIntOrNull()
                ?.takeIf { it in 1..3650 }
            Structured(title, quantity, unit, days)
        }.toList()
        return items.ifEmpty { null }
    }

    /**
     * Разбор без ключа: диктовка на запятые/«и» → позиции, каждая через [ShoppingInput.parse]
     * («N единиц название»). Мгновенно, без сети; Gemini при наличии ключа перезаполняет список умнее.
     */
    fun plain(dictation: String): List<Structured> {
        val raw = dictation.trim()
        if (raw.isEmpty()) return emptyList()
        return raw.split(Regex("""\s*(?:[,;]|\s+и\s+)\s*"""))
            .map { it.trim().trim(',', '.', '.') }
            .filter { it.isNotBlank() }
            .map { piece ->
                val parsed = ShoppingInput.parse(piece)
                if (parsed.name.isNotBlank()) {
                    Structured(title = parsed.name, quantity = parsed.quantity, unit = parsed.unit)
                } else {
                    Structured(title = piece)
                }
            }
    }
}
