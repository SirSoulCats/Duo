package app.duo.home.data.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Категории трат с эмодзи. Пользовательские категории тоже работают — просто без своей иконки. */
object ExpenseCategories {
    data class Category(val name: String, val emoji: String, val keywords: List<String> = emptyList())

    val ALL: List<Category> = listOf(
        Category("Продукты", "🛒", listOf("пятёрочка", "пятерочка", "магнит", "перекрёсток", "перекресток", "лента", "ашан", "вкусвилл", "дикси", "метро", "окей", "продукт", "еда")),
        Category("Кафе", "☕", listOf("кафе", "ресторан", "кофе", "доставка", "яндекс еда", "delivery", "суши", "пицц", "бургер", "шаурм", "столов")),
        Category("Дом", "🏠", listOf("икеа", "ikea", "леруа", "hoff", "fix price", "мебел", "посуд", "ремонт", "хозтовар")),
        Category("ЖКХ", "💡", listOf("жкх", "квартплат", "коммунал", "электро", "вода", "газ", "отоплен", "капремонт", "домофон", "тсж", "ук ")),
        Category("Связь", "📶", listOf("мтс", "билайн", "мегафон", "теле2", "tele2", "yota", "интернет", "ростелеком", "связь", "телефон")),
        Category("Подписки", "🔁", listOf("подписк", "яндекс плюс", "кинопоиск", "spotify", "netflix", "youtube", "ivi", "okko", "вк музык", "apple", "google")),
        Category("Транспорт", "🚌", listOf("такси", "метро", "автобус", "бензин", "азс", "заправк", "лукойл", "роснефть", "газпром", "парков", "каршеринг", "самокат", "проезд", "ржд", "авиа")),
        Category("Здоровье", "💊", listOf("аптек", "врач", "клиник", "стоматолог", "анализ", "лекарств", "медицин", "больниц")),
        Category("Красота", "💅", listOf("парикмахер", "маникюр", "салон", "косметик", "золотое яблоко", "летуаль", "барбершоп")),
        Category("Одежда", "👕", listOf("одежд", "обув", "zara", "h&m", "ламода", "lamoda", "wildberries", "wb", "ozon", "спортмастер", "кроссовк")),
        Category("Развлечения", "🎬", listOf("кино", "театр", "концерт", "игр", "steam", "боулинг", "квест", "музей", "парк", "развлеч")),
        Category("Подарки", "🎁", listOf("подар", "цвет", "букет", "сюрприз")),
        Category("Питомцы", "🐾", listOf("корм", "ветеринар", "зоомагазин", "четыре лапы", "наполнител", "кот", "собак")),
        Category("Путешествия", "✈️", listOf("отель", "гостиниц", "билет", "авиасейлс", "booking", "островок", "тур", "поездк")),
        Category("Образование", "📚", listOf("курс", "книг", "обучен", "учёб", "учеб", "репетитор")),
        Category("Техника", "📱", listOf("днс", "dns", "мвидео", "м.видео", "эльдорадо", "ситилинк", "техник", "ноутбук", "телефон", "наушник")),
        Category("Другое", "💸"),
    )

    val names: List<String> = ALL.map { it.name }

    fun emojiFor(name: String): String = ALL.firstOrNull { it.name.equals(name, true) }?.emoji ?: "💸"

    /** Угадать категорию по названию/магазину. */
    fun guess(title: String): String {
        val t = title.lowercase()
        if (t.isBlank()) return "Другое"
        return ALL.firstOrNull { c -> c.keywords.any { k -> t.contains(k) } }?.name ?: "Другое"
    }

    /** Пользовательская категория семьи: имя + эмодзи (хранится в financeSettings/main). */
    data class CustomCategory(val name: String = "", val emoji: String = "💸")

    /**
     * У4 (фидбек 24.12): встроенные категории для списка/чипов — без убранных
     * ([FinanceSettings.hiddenCategories]) и с правками эмодзи ([FinanceSettings.builtinEmoji]).
     */
    fun visibleBuiltins(settings: FinanceSettings): List<Category> = ALL
        .filterNot { b -> settings.hiddenCategories.any { it.equals(b.name, true) } }
        .map { b ->
            settings.builtinEmoji.entries.firstOrNull { it.key.equals(b.name, true) }?.value
                ?.let { b.copy(emoji = it) } ?: b
        }

    /** Все категории для чипов редактора: видимые встроенные + пользовательские (без дублей по имени). */
    fun allWith(settings: FinanceSettings): List<Category> {
        val builtins = visibleBuiltins(settings)
        return builtins + settings.customCategories
            .filter { c -> builtins.none { it.name.equals(c.name, true) } }
            .map { Category(it.name, it.emoji) }
    }

    /** Эмодзи категории: правка встроенной → встроенное → пользовательское, иначе 💸. */
    fun emojiFor(name: String, settings: FinanceSettings): String =
        settings.builtinEmoji.entries.firstOrNull { it.key.equals(name, true) }?.value
            ?: ALL.firstOrNull { it.name.equals(name, true) }?.emoji
            ?: settings.customCategories.firstOrNull { it.name.equals(name, true) }?.emoji
            ?: "💸"
}

/**
 * Закреплённая быстрая трата (PR-6, Cashew-pinned): тап в списке трат сразу записывает трату.
 * Хранится в `financeSettings/main.pinned`.
 */
data class PinnedExpense(
    val title: String = "",
    val amount: Double = 0.0,
    val category: String = "",
)

/** Типы счётчиков. */
enum class MeterType(val id: String, val title: String, val short: String, val emoji: String, val unit: String, val defaultTariff: Double) {
    COLD("cold", "Холодная вода", "ХВС", "🚰", "м³", 50.0),
    HOT("hot", "Горячая вода", "ГВС", "♨️", "м³", 250.0),
    ELECTRIC("electric", "Электричество", "Свет", "💡", "кВт·ч", 6.0),
    ELECTRIC_NIGHT("electric_night", "Электричество (ночь)", "Свет ночь", "🌙", "кВт·ч", 3.0),
    GAS("gas", "Газ", "Газ", "🔥", "м³", 8.0),
    HEAT("heat", "Отопление", "Тепло", "🌡️", "Гкал", 2500.0);

    companion object {
        val DEFAULT: List<MeterType> = listOf(COLD, HOT, ELECTRIC)
        fun of(id: String): MeterType? = entries.firstOrNull { it.id == id }
    }
}

/**
 * QR-код кассового чека ФНС: `t=20231209T1230&s=1234.56&fn=9960440300123456&i=12345&fp=1234567890&n=1`.
 * Из него достаём сумму и дату; позиции чека в QR не кодируются.
 */
data class FnsReceipt(
    val dateTime: LocalDateTime?,
    val sum: Double,
    val fn: String,
    val fd: String,
    val fp: String,
    val n: Int,
    val raw: String,
) {
    val dateMillis: Long? get() = dateTime?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()

    companion object {
        private val formats = listOf("yyyyMMdd'T'HHmmss", "yyyyMMdd'T'HHmm", "yyyyMMdd'T'HH:mm", "yyyyMMdd")

        /** Разбор строки QR (или URL с такими же параметрами). null — это не чек. */
        fun parse(rawInput: String): FnsReceipt? {
            val raw = rawInput.trim()
            if (raw.isBlank()) return null
            val query = raw.substringAfter('?', raw)
            val params = query.split('&').mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim()
            }.toMap()
            val sumStr = params["s"] ?: return null
            val sum = sumStr.replace(',', '.').toDoubleOrNull() ?: return null
            if (sum <= 0) return null
            val fn = params["fn"].orEmpty()
            if (fn.isBlank() && params["t"].isNullOrBlank()) return null
            val t = params["t"].orEmpty()
            val dt = formats.firstNotNullOfOrNull { f ->
                runCatching {
                    if (f == "yyyyMMdd") LocalDate.parse(t, DateTimeFormatter.ofPattern(f)).atStartOfDay()
                    else LocalDateTime.parse(t, DateTimeFormatter.ofPattern(f))
                }.getOrNull()
            }
            return FnsReceipt(
                dateTime = dt,
                sum = sum,
                fn = fn,
                fd = params["i"].orEmpty(),
                fp = params["fp"].orEmpty(),
                n = params["n"]?.toIntOrNull() ?: 1,
                raw = raw,
            )
        }
    }
}
