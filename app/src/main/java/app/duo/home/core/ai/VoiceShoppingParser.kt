package app.duo.home.core.ai

import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ф11 (23.12): голосовой ввод покупок — по образцу [VoiceExpenseParser].
 * [plain] работает без ключа: диктовка «2 молока, 10 яиц и хлеб» режется через запятые/«и»,
 * каждая часть разбирается [ShoppingInput.parse] («N единиц название»).
 * С ключом Gemini — structured output через function calling ([decl]/[parseArgs],
 * исследование 23.12 §2.1); построчный [parse] оставлен как legacy-путь.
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
        append("Вызови функцию set_shopping_list: по одной позиции на элемент; quantity — число (по умолчанию 1), unit — одна из единиц (${ShoppingCatalog.units.joinToString(", ")}), expiryDays — срок годности в днях от покупки (молочное 3–7, фрукты и овощи 5–7, мясо и рыба 1–2, хлеб 2–3, бакалея и консервы 180–365), если срок неуместен — не передавай.")
    }

    /** Схема function calling: массив позиций, у каждой обязателен title. */
    fun decl(): GeminiClient.FunctionDecl = GeminiClient.FunctionDecl(
        name = "set_shopping_list",
        description = "Оформить список покупок из диктовки: позиции с количеством, единицей и сроком",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put(
                    "items",
                    JSONObject()
                        .put("type", "array")
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("title", JSONObject().put("type", "string").put("description", "Название позиции"))
                                        .put("quantity", JSONObject().put("type", "number").put("description", "Количество, по умолчанию 1"))
                                        .put("unit", JSONObject().put("type", "string").put("description", "Единица из списка"))
                                        .put("expiryDays", JSONObject().put("type", "integer").put("description", "Срок годности в днях от покупки")),
                                )
                                .put("required", JSONArray().put("title")),
                        ),
                ),
            )
            .put("required", JSONArray().put("items")),
    )

    /** Разбор аргументов functionCall; null — ни одной валидной позиции (вызывающий оставляет plain). */
    fun parseArgs(args: JSONObject?): List<Structured>? {
        if (args == null) return null
        val array = args.optJSONArray("items") ?: return null
        val items = (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title").trim().takeIf { it.isNotBlank() }?.take(140) ?: return@mapNotNull null
            val quantity = o.optDouble("quantity", 1.0).takeIf { it > 0 } ?: 1.0
            val unit = o.optString("unit").trim().takeIf { it.isNotBlank() && it != "-" && it in ShoppingCatalog.units } ?: "шт"
            val days = o.optInt("expiryDays", -1).takeIf { it in 1..3650 }
            Structured(title, quantity, unit, days)
        }
        return items.ifEmpty { null }
    }

    /** Разбор построчного ответа модели (legacy); null — ни одной валидной позиции. */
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
