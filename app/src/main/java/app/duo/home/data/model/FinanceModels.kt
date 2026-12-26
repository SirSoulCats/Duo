package app.duo.home.data.model
import com.google.firebase.firestore.Exclude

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

    // ---- Ф2 «Подкатегории финансовых категорий»: встроенные подкатегории «из коробки» (редактируются в Управлении) ----

    /** Встроенная подкатегория: имя + ключевые слова для угадывания по названию траты. */
    data class Sub(val name: String, val keywords: List<String> = emptyList())

    /** Подкатегория после наложения правок семьи (эффективная для UI/выбора). */
    data class Subcategory(
        val name: String,
        val keywords: List<String> = emptyList(),
        val builtin: Boolean = false,
        /** Исходное имя встроенной подкатегории (для переименований/скрытия); у своих = [name]. */
        val originName: String = name,
    )

    /** Встроенные подкатегории по имени родителя (ключи — как в [ALL]). */
    val SUBS: Map<String, List<Sub>> = mapOf(
        "Продукты" to listOf(
            Sub("Супермаркет", listOf("пятёрочка", "пятерочка", "магнит", "перекрёсток", "перекресток", "лента", "ашан", "дикси", "окей", "спар", "супермаркет")),
            Sub("Рынок и ярмарка", listOf("рынок", "ярмарк", "фермер")),
            Sub("Доставка продуктов", listOf("вкусвилл", "самокат", "купер", "sbermarket", "сбермаркет")),
            Sub("Пекарня", listOf("булочн", "пекар", "выпечк")),
        ),
        "Кафе" to listOf(
            Sub("Кофейни", listOf("кофе", "кофейн", "starbucks")),
            Sub("Рестораны", listOf("ресторан", "стейк", "грузинск", "итальянск", "японск")),
            Sub("Доставка еды", listOf("яндекс еда", "delivery", "суши", "пицц", "бургер", "доставка")),
            Sub("Столовые и фастфуд", listOf("столов", "фастфуд", "макдоналд", "kfc", "вкусно и точка", "шаурм")),
        ),
        "Дом" to listOf(
            Sub("Мебель", listOf("мебел", "икеа", "ikea", "hoff")),
            Sub("Ремонт и стройка", listOf("леруа", "ремонт", "стройматериал", "обои", "краск")),
            Sub("Хозтовары", listOf("fix price", "хозтовар", "посуд", "губк", "мешки")),
            Sub("Декор и текстиль", listOf("декор", "текстиль", "шторы", "свеч", "ваза", "подушк")),
        ),
        "ЖКХ" to listOf(
            Sub("Коммунальные услуги", listOf("жкх", "коммунал", "квартплат", "тсж", "ук ")),
            Sub("Электроэнергия", listOf("электро", "свет", "энергосбыт")),
            Sub("Вода и тепло", listOf("вода", "отоплен", "горяч")),
            Sub("Взносы и домофон", listOf("капремонт", "домофон")),
        ),
        "Связь" to listOf(
            Sub("Мобильная связь", listOf("мтс", "билайн", "мегафон", "теле2", "tele2", "yota")),
            Sub("Интернет", listOf("интернет", "ростелеком", "провайдер", "wi-fi", "wifi")),
        ),
        "Подписки" to listOf(
            Sub("Музыка", listOf("spotify", "музык", "вк музык", "vk музык")),
            Sub("Кино и видео", listOf("кинопоиск", "netflix", "ivi", "okko", "youtube", "видео")),
            Sub("Сервисы и прочее", listOf("яндекс плюс", "подписк", "apple", "google", "премиум")),
        ),
        "Транспорт" to listOf(
            Sub("Такси и каршеринг", listOf("такси", "каршеринг", "ситимобил", "яндекс go", "indrive")),
            Sub("Топливо", listOf("бензин", "азс", "заправк", "лукойл", "роснефть", "газпром", "топливо")),
            Sub("Общественный транспорт", listOf("проезд", "тройк", "метро")),
            Sub("Парковка", listOf("парков")),
            Sub("Поездки и билеты", listOf("ржд", "авиа", "билет", "поезд")),
        ),
        "Здоровье" to listOf(
            Sub("Аптека", listOf("аптек", "лекарств")),
            Sub("Врачи и клиники", listOf("врач", "клиник", "стоматолог", "больниц", "доктор")),
            Sub("Анализы и обследования", listOf("анализ", "мрт", "узи", "обследован")),
        ),
        "Красота" to listOf(
            Sub("Парикмахерская", listOf("парикмахер", "барбершоп", "стрижк")),
            Sub("Маникюр и педикюр", listOf("маникюр", "педикюр")),
            Sub("Косметика", listOf("косметик", "золотое яблоко", "летуаль", "рив гош")),
            Sub("Салоны красоты", listOf("салон")),
        ),
        "Одежда" to listOf(
            Sub("Одежда", listOf("одежд", "zara", "h&m", "lamoda", "wildberries", "wb", "ozon")),
            Sub("Обувь", listOf("обув", "кроссовк", "ботинк")),
            Sub("Спорттовары", listOf("спортмастер", "спортив")),
        ),
        "Развлечения" to listOf(
            Sub("Кино и театр", listOf("кино", "театр", "спектакль")),
            Sub("Игры", listOf("steam", "игр", "playstation", "xbox")),
            Sub("События и досуг", listOf("концерт", "музей", "боулинг", "квест", "развлеч")),
        ),
        "Подарки" to listOf(
            Sub("Цветы", listOf("цвет", "букет")),
            Sub("Подарки", listOf("подар", "сюрприз")),
        ),
        "Питомцы" to listOf(
            Sub("Корм", listOf("корм")),
            Sub("Ветеринар", listOf("ветеринар", "ветклиник")),
            Sub("Аксессуары и уход", listOf("зоомагазин", "четыре лапы", "наполнител", "когтеточк", "ошейник")),
        ),
        "Путешествия" to listOf(
            Sub("Проживание", listOf("отель", "гостиниц", "booking", "островок", "апартам")),
            Sub("Билеты", listOf("билет", "авиасейлс")),
            Sub("Туры и путёвки", listOf("тур", "путёвк", "путевк")),
            Sub("Поездки", listOf("поездк")),
        ),
        "Образование" to listOf(
            Sub("Курсы", listOf("курс")),
            Sub("Книги", listOf("книг")),
            Sub("Репетиторы и учёба", listOf("репетитор", "учеб", "обучен")),
        ),
        "Техника" to listOf(
            Sub("Телефоны и компьютеры", listOf("телефон", "ноутбук", "днс", "dns", "компьютер", "планшет")),
            Sub("Электроника", listOf("наушник", "мвидео", "м.видео", "эльдорадо", "ситилинк", "техник", "телевизор")),
            Sub("Периферия и аксессуары", listOf("клавиатур", "мышь", "кабель", "зарядк", "чехол")),
        ),
        "Другое" to listOf(Sub("Прочее")),
    )

    /** Встроенные подкатегории родителя (без учёта регистра имени); у своих категорий — пусто. */
    fun builtinSubs(parent: String): List<Sub> =
        SUBS.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()

    /** Эффективные подкатегории родителя: встроенные (без скрытых, с переименованиями) + свои семьи. */
    fun subcategoriesOf(parent: String, settings: FinanceSettings): List<Subcategory> {
        val hidden = settings.hiddenSubcategories.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()
        val renames = settings.renamedSubcategories.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()
        val builtins = builtinSubs(parent)
            .filterNot { b -> hidden.any { it.equals(b.name, true) } }
            .map { b ->
                val newName = renames.entries.firstOrNull { it.key.equals(b.name, true) }?.value
                Subcategory(name = newName ?: b.name, keywords = b.keywords, builtin = true, originName = b.name)
            }
        val custom = settings.customSubcategories.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()
            .filter { it.isNotBlank() }
            .map { Subcategory(name = it, builtin = false, originName = it) }
        return (builtins + custom).distinctBy { it.name.lowercase() }
    }

    /** Скрытые встроенные подкатегории родителя (для восстановления в Управлении). */
    fun hiddenSubcategoriesOf(parent: String, settings: FinanceSettings): List<Subcategory> {
        val hidden = settings.hiddenSubcategories.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()
        if (hidden.isEmpty()) return emptyList()
        val renames = settings.renamedSubcategories.entries.firstOrNull { it.key.equals(parent, true) }?.value.orEmpty()
        return builtinSubs(parent)
            .filter { b -> hidden.any { it.equals(b.name, true) } }
            .map { b ->
                val newName = renames.entries.firstOrNull { it.key.equals(b.name, true) }?.value
                Subcategory(name = newName ?: b.name, keywords = b.keywords, builtin = true, originName = b.name)
            }
    }

    /** Допустимое имя подкатегории: без «/» и «›» (ключ лимита — «Родитель/Подкатегория»). */
    fun isValidSubName(name: String): Boolean {
        val clean = name.trim()
        return clean.isNotEmpty() && '/' !in clean && '›' !in clean
    }

    /** Ключ лимита подкатегории в [FinanceSettings.subcategoryLimits]. */
    fun subLimitKey(parent: String, subcategory: String): String = "$parent/$subcategory"

    /**
     * Ф2: угадать пару (родитель, подкатегория) по названию траты.
     * Родитель — как [guess]; подкатегория — первая эффективная подкатегория
     * родителя, чьи keywords встретились в названии ("" — не угадана).
     */
    fun guessPair(title: String, settings: FinanceSettings): Pair<String, String> {
        val parent = guess(title)
        val t = title.lowercase()
        if (t.isBlank()) return parent to ""
        val sub = subcategoriesOf(parent, settings)
            .firstOrNull { s -> s.keywords.any { k -> t.contains(k) } }
        return parent to (sub?.name.orEmpty())
    }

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
    /** Легаси-сумма в рублях — см. Expense.amount. */
    val amount: Double = 0.0,
    /** Сумма в копейках; null — старый документ настроек. */
    val amountKopecks: Long? = null,
    val category: String = "",
    /** Ф2: подкатегория внутри [category] (имя); пустая — у категории нет подкатегорий. */
    val subcategory: String = "",
) {
    /** Сумма в копейках: приоритет новому полю, fallback — легаси-рубли. */
    @get:Exclude
    val amountK: Long get() = amountKopecks ?: app.duo.home.core.util.Money.rublesToKopecks(amount)
}

/** Типы счётчиков. */
enum class MeterType(val id: String, val title: String, val short: String, val emoji: String, val unit: String, val defaultTariff: Double) {
    COLD("cold", "Холодная вода", "ХВС", "🚰", "м³", 50.0),
    HOT("hot", "Горячая вода", "ГВС", "♨️", "м³", 250.0),
    ELECTRIC("electric", "Электричество", "Свет", "💡", "кВт·ч", 6.0),
    ELECTRIC_NIGHT("electric_night", "Электричество (ночь)", "Свет ночь", "🌙", "кВт·ч", 3.0),
    GAS("gas", "Газ", "Газ", "🔥", "м³", 8.0),
    HEAT("heat", "Отопление", "Тепло", "🌡️", "Гкал", 2500.0);

    /** Дефолтный тариф в копейках за единицу (для новых тарифов-копеек). */
    val defaultTariffKopecks: Long get() = app.duo.home.core.util.Money.rublesToKopecks(defaultTariff)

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
    /** Сумма чека в рублях (Double — только для совместимости/отображения на переходный период). */
    val sum: Double,
    /** Сумма чека в копейках: точный парс строки «s=...» без Double (пакет «Деньги в копейках», M1). */
    val sumKopecks: Long = 0L,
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
            val sumKopecks = app.duo.home.core.util.Money.parseRublesToKopecks(sumStr) ?: return null
            if (sumKopecks <= 0) return null
            val sum = sumStr.replace(',', '.').toDoubleOrNull() ?: return null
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
                sumKopecks = sumKopecks,
                fn = fn,
                fd = params["i"].orEmpty(),
                fp = params["fp"].orEmpty(),
                n = params["n"]?.toIntOrNull() ?: 1,
                raw = raw,
            )
        }
    }
}
