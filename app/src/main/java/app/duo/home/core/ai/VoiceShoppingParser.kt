package app.duo.home.core.ai

import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput

/**
 * Голосовой ввод покупок: локальные правила разбивают диктовку на позиции.
 * Разбор выполняется на устройстве, без сети и API-ключа.
 */
object VoiceShoppingParser {

    /** Одна позиция списка: название, количество, единица и срок в днях (null — срок не назван). */
    data class Structured(
        val title: String,
        val quantity: Double = 1.0,
        val unit: String = "шт",
        val expiryDays: Int? = null,
    )

    /** Разбор локального текстового формата ITEM: название | количество | единица | срок. */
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

    /** Локальный разбор: диктовка на запятые/«и» → позиции через [ShoppingInput.parse]. */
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
