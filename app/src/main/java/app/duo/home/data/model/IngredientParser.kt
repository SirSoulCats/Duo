package app.duo.home.data.model

/**
 * Разбор строки ингредиента из импорта или ручного ввода:
 * «200 г муки», «Мука — 200 г», «Яйца 2 шт», «2 стакана молока», «Соль — по вкусу», «1/2 ч.л. соды», «1,5 л воды».
 */
object IngredientParser {
    private val unitMap: List<Pair<Regex, String>> = listOf(
        Regex("""^(кг|килограмм(?:а|ов)?)$""") to "кг",
        Regex("""^(г|гр|грамм(?:а|ов)?)$""") to "г",
        Regex("""^(л|литр(?:а|ов)?)$""") to "л",
        Regex("""^(мл|миллилитр(?:а|ов)?)$""") to "мл",
        Regex("""^(шт|штук[аи]?)$""") to "шт",
        Regex("""^(ст\.?\s?л\.?|ст\.?\s?ложк[аи]|столов(?:ая|ые|ых)\s+ложк[аи]?)$""") to "ст. л.",
        Regex("""^(ч\.?\s?л\.?|ч\.?\s?ложк[аи]|чайн(?:ая|ые|ых)\s+ложк[аи]?)$""") to "ч. л.",
        Regex("""^(стакан(?:а|ов)?|ст\.?)$""") to "стакан",
        Regex("""^(щепотк[аи]|щепоток)$""") to "щепотка",
        Regex("""^(зубчик(?:а|ов)?|зуб\.?)$""") to "зубчик",
        Regex("""^(пучок|пучк[аов]+)$""") to "пучок",
        Regex("""^(банк[аи]|банок)$""") to "банка",
        Regex("""^(упаковк[аи]|уп\.?|пачк[аи])$""") to "уп",
        Regex("""^(ломтик(?:а|ов)?)$""") to "ломтик",
        Regex("""^(долька|дольк[иа]|долек)$""") to "долька",
        Regex("""^(кусок|куск[аов]+|кусочек|кусочк[аов]+)$""") to "кусок",
        Regex("""^(веточк[аи]|веточек)$""") to "веточка",
        Regex("""^(лист(?:а|ов|ьев)?|листик(?:а|ов)?)$""") to "лист",
        Regex("""^(горст[ьи]|горстей)$""") to "горсть",
        Regex("""^(стебел[ьяей]+)$""") to "стебель",
        Regex("""^(головк[аи])$""") to "головка",
        Regex("""^(cup|cups)$""") to "стакан",
        Regex("""^(tbsp|tablespoons?)$""") to "ст. л.",
        Regex("""^(tsp|teaspoons?)$""") to "ч. л.",
        Regex("""^(oz)$""") to "унция",
        Regex("""^(lb|lbs)$""") to "фунт",
        Regex("""^(ml)$""") to "мл",
        Regex("""^(g)$""") to "г",
        Regex("""^(kg)$""") to "кг",
        Regex("""^(pcs?|pieces?)$""") to "шт",
    )

    private val tasteWords = listOf("по вкусу", "по желанию", "для подачи", "для смазывания", "для жарки", "опционально", "to taste", "optional")
    private val number = Regex("""(\d+\s+\d+/\d+|\d+\s*/\s*\d+|\d+(?:[.,]\d+)?(?:\s*[-–]\s*\d+(?:[.,]\d+)?)?|[½¼¾⅓⅔])""")

    /** Разбор одной строки. */
    fun parse(raw: String): Ingredient {
        var text = raw.trim().replace(Regex("""\s+"""), " ").trimEnd('.', ';')
        if (text.isBlank()) return Ingredient()
        // «Мука — 200 г», «Соль: по вкусу»
        var note = ""
        tasteWords.firstOrNull { text.lowercase().contains(it) }?.let { w ->
            note = w
            text = text.replace(Regex("(?i)[\\s,:—–-]*" + Regex.escape(w)), "").trim(' ', '—', '–', '-', ':', ',')
        }
        // Пояснение в скобках — в заметку
        Regex("""\(([^)]*)\)""").find(text)?.let { m ->
            note = listOf(note, m.groupValues[1].trim()).filter { it.isNotBlank() }.joinToString(", ")
            text = text.replace(m.value, "").replace(Regex("""\s+"""), " ").trim()
        }
        val parts = text.split(Regex("""\s*[—–:]\s*|\s+-\s+""")).map { it.trim() }.filter { it.isNotBlank() }
        val (namePart, qtyPart) = when {
            parts.size >= 2 && number.containsMatchIn(parts.last()) && !number.containsMatchIn(parts.first()) -> parts.dropLast(1).joinToString(" ") to parts.last()
            parts.size >= 2 && number.containsMatchIn(parts.first()) && !number.containsMatchIn(parts.last()) -> parts.drop(1).joinToString(" ") to parts.first()
            else -> text to text
        }
        val m = number.find(qtyPart)
        if (m == null) return Ingredient(name = cap(cleanName(namePart)), note = note)
        val qty = parseNumber(m.value)
        val after = qtyPart.substring(m.range.last + 1).trim()
        val before = qtyPart.substring(0, m.range.first).trim()
        // единица — первое слово (или два) после числа
        val tokens = after.split(" ").filter { it.isNotBlank() }
        var unit = ""
        var consumed = 0
        if (tokens.isNotEmpty()) {
            val two = tokens.take(2).joinToString(" ")
            val one = tokens.first()
            when {
                normalizeUnit(two) != null -> { unit = normalizeUnit(two)!!; consumed = 2 }
                normalizeUnit(one) != null -> { unit = normalizeUnit(one)!!; consumed = 1 }
            }
        }
        val rest = tokens.drop(consumed).joinToString(" ")
        val name = if (namePart !== qtyPart) namePart else listOf(before, rest).filter { it.isNotBlank() }.joinToString(" ")
        return Ingredient(name = cap(cleanName(name)), qty = qty, unit = unit, note = note)
    }

    fun normalizeUnit(token: String): String? {
        val t = token.lowercase().trim().trimEnd(',')
        return unitMap.firstOrNull { (re, _) -> re.matches(t) }?.second
    }

    private fun parseNumber(s: String): Double {
        val v = s.replace(',', '.').trim()
        return when {
            v == "½" -> 0.5
            v == "¼" -> 0.25
            v == "¾" -> 0.75
            v == "⅓" -> 0.33
            v == "⅔" -> 0.67
            Regex("""\d+\s+\d+/\d+""").matches(v) -> {
                val (whole, frac) = v.split(Regex("""\s+"""))
                whole.toDouble() + frac.split("/").let { it[0].toDouble() / it[1].toDouble() }
            }
            v.contains("/") -> v.split("/").let { it[0].trim().toDouble() / it[1].trim().toDouble() }
            Regex(""".*[-–].*""").matches(v) -> v.split(Regex("""\s*[-–]\s*""")).first().toDouble() // «2-3 шт» → 2
            else -> v.toDoubleOrNull() ?: 0.0
        }
    }

    private fun cleanName(s: String): String = s.trim().trim(',', '-', '—', '–', ':', ' ').replace(Regex("""\s+"""), " ")
    private fun cap(s: String): String = s.replaceFirstChar { it.uppercase() }

    /** Таймеры из текста шага: «варить 10 минут», «на 1,5 часа», «30 сек» → секунды. */
    private val timer = Regex("""(\d+(?:[.,]\d+)?)\s*(?:[-–]\s*\d+(?:[.,]\d+)?\s*)?(час(?:а|ов)?|ч\.?(?!\.?\s?л)|мин(?:ут[ыу]?|\.)?|сек(?:унд[ыу]?|\.)?|с\.(?!\s?л))(?![а-яa-z])""", RegexOption.IGNORE_CASE)

    fun timersIn(step: String): List<Int> = timer.findAll(step).mapNotNull { m ->
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
        val u = m.groupValues[2].lowercase()
        val sec = when {
            u.startsWith("час") || u.startsWith("ч") -> n * 3600
            u.startsWith("мин") -> n * 60
            else -> n
        }.toInt()
        sec.takeIf { it in 5..(12 * 3600) }
    }.distinct().toList()
}
