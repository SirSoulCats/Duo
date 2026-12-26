package app.duo.home.data.model

/** Разбор строки быстрого ввода: «молоко 2», «яйца 10 шт», «2 кг картошки», «сыр 300г». */
object ShoppingInput {
    private val trailing = Regex("""^(.*?)[\s,]+(\d+(?:[.,]\d+)?)\s*([а-яa-z.]*)$""", RegexOption.IGNORE_CASE)
    private val leading = Regex("""^(\d+(?:[.,]\d+)?)\s*([а-яa-z.]*)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val glued = Regex("""^(.*?\S)\s*(\d+(?:[.,]\d+)?)(кг|г|л|мл|шт|уп)$""", RegexOption.IGNORE_CASE)

    data class Parsed(val name: String, val quantity: Double, val unit: String)

    private fun normalizeUnit(raw: String): String? {
        val u = raw.trim().trimEnd('.').lowercase()
        return when (u) {
            "" -> null
            "шт", "штук", "штуки", "штука" -> "шт"
            "кг", "кило", "килограмм" -> "кг"
            "г", "гр", "грамм" -> "г"
            "л", "литр", "литра", "литров" -> "л"
            "мл" -> "мл"
            "уп", "упак", "упаковка", "упаковки" -> "уп"
            "пач", "пачка", "пачки" -> "пач"
            "бут", "бутылка", "бутылки" -> "бут"
            "банка", "банки", "б" -> "банка"
            "пучок", "пучка" -> "пучок"
            else -> null
        }
    }

    fun parse(text: String): Parsed {
        val t = text.trim().replace(Regex("\\s+"), " ")
        if (t.isBlank()) return Parsed("", 1.0, "шт")
        glued.matchEntire(t)?.let { m ->
            val unit = normalizeUnit(m.groupValues[3])
            if (unit != null) return Parsed(cap(m.groupValues[1]), m.groupValues[2].replace(',', '.').toDouble(), unit)
        }
        trailing.matchEntire(t)?.let { m ->
            val unitRaw = m.groupValues[3]
            val unit = normalizeUnit(unitRaw)
            if (unitRaw.isBlank() || unit != null) {
                val name = m.groupValues[1].trim()
                if (name.isNotBlank()) return Parsed(cap(name), m.groupValues[2].replace(',', '.').toDouble(), unit ?: "шт")
            }
        }
        leading.matchEntire(t)?.let { m ->
            val unitRaw = m.groupValues[2]
            val unit = normalizeUnit(unitRaw)
            if (unitRaw.isBlank() || unit != null) return Parsed(cap(m.groupValues[3]), m.groupValues[1].replace(',', '.').toDouble(), unit ?: "шт")
        }
        return Parsed(cap(t), 1.0, "шт")
    }

    private val qtyOnly = Regex("""^(\d+(?:[.,]\d+)?)\s*([а-яa-z.]*)$""", RegexOption.IGNORE_CASE)

    /** «400 г», «2», «1,5 кг» → количество и единица (единица по умолчанию — [defaultUnit]); null, если это не количество. */
    fun parseQuantity(text: String, defaultUnit: String = "шт"): Pair<Double, String>? {
        val m = qtyOnly.matchEntire(text.trim()) ?: return null
        val qty = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (qty <= 0) return null
        val unitRaw = m.groupValues[2]
        val unit = if (unitRaw.isBlank()) defaultUnit else normalizeUnit(unitRaw) ?: return null
        return qty to unit
    }

    /** Шаг «+/−» в каталоге: граммы и миллилитры — по 100, остальное — по 1. */
    fun step(unit: String): Double = if (unit == "г" || unit == "мл") 100.0 else 1.0

    /** У10: решение степпера запасов при «−». */
    sealed interface StepDown {
        /** Уменьшить на шаг — после уменьшения остаёмся выше нуля. */
        object Decrease : StepDown
        /** Количество уйдёт в ноль (или меньше), товара нет в Закупках — спросить «Съели/Кончилось». */
        object AskRemove : StepDown
        /** Товар в Закупках — не уменьшаем, сначала уберите оттуда. */
        object Blocked : StepDown
    }

    /** У10: что делать при «−» на строке запасов (шаг — [step]). */
    fun pantryStepDown(quantity: Double, unit: String, inShopping: Boolean): StepDown = when {
        quantity - step(unit) > 0 -> StepDown.Decrease
        inShopping -> StepDown.Blocked
        else -> StepDown.AskRemove
    }

    /** У12 фаза 1: разбор поля «Кол-во» редактора — то же правило, что и при сохранении (пусто/0/не число → 1). */
    fun editorQuantity(text: String): Double = text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0

    /**
     * У12 фаза 1: есть ли несохранённые правки у позиции закупки (редактор собрал [edited] так же,
     * как для сохранения; [initial] — с эффективной категорией). Количество сравниваем с допуском:
     * поле показывает округлённое значение.
     */
    fun shoppingDirty(initial: ShoppingItem, edited: ShoppingItem): Boolean =
        edited.name != initial.name ||
            kotlin.math.abs(edited.quantity - initial.quantity) > 0.001 ||
            edited.unit != initial.unit ||
            edited.category != initial.category ||
            edited.note != initial.note

    /** У12 фаза 1: есть ли несохранённые правки у позиции запасов (см. [shoppingDirty]). */
    fun pantryDirty(initial: PantryItem, edited: PantryItem): Boolean =
        edited.name != initial.name ||
            kotlin.math.abs(edited.quantity - initial.quantity) > 0.001 ||
            edited.unit != initial.unit ||
            edited.category != initial.category ||
            edited.expiresAt != initial.expiresAt ||
            edited.note != initial.note ||
            edited.purpose != initial.purpose

    private fun cap(s: String): String = s.trim().replaceFirstChar { it.uppercase() }
}
