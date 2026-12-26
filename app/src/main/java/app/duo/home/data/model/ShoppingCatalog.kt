package app.duo.home.data.model

/**
 * Отделы магазина в порядке «маршрута» по типичному супермаркету и базовый каталог продуктов,
 * чтобы новая позиция сама попадала в нужный отдел, а срок годности в холодильнике подставлялся по умолчанию.
 */
object ShoppingCatalog {
    data class Department(
        val name: String,
        val emoji: String,
        /** срок годности по умолчанию в днях для «Продуктов»; null — без срока */
        val defaultExpiryDays: Int?,
        /** Куда уходит купленное: Продукты / Бытовая химия / Аптечка. */
        val stock: StockKind = StockKind.FOOD,
    )

    val departments: List<Department> get() = ShoppingCatalogData.departments
    const val OTHER = "Прочее"

    fun department(name: String): Department = departments.firstOrNull { it.name == name } ?: departments.last()
    fun order(name: String): Int = departments.indexOfFirst { it.name == name }.let { if (it < 0) departments.size else it }

    /** В какой раздел запасов попадает купленный товар этого отдела. */
    fun stockFor(category: String): StockKind = department(category).stock

    /** Отделы с едой (всё, что уходит в «Продукты»). */
    val foodDepartments: List<Department> get() = departments.filter { it.stock == StockKind.FOOD && it.name != OTHER }

    val units: List<String> get() = ShoppingCatalogData.units

    // Данные каталога — в ShoppingCatalogData (C4).
    private val catalog: Map<String, List<String>> get() = ShoppingCatalogData.catalog

    /** Все товары каталога в порядке отделов. */
    val allProducts: List<Pair<String, String>> by lazy {
        buildList { catalog.forEach { (dep, items) -> items.forEach { add(it to dep) } } }
    }

    /** Товары отдела для листания в «Каталоге». */
    fun products(department: String): List<String> = catalog[department].orEmpty()

    private val keywords: List<Pair<String, String>> get() = ShoppingCatalogData.keywords

    private val lookup: List<Pair<String, String>> by lazy {
        val explicit = keywords.map { (k, d) -> k.lowercase().replace('ё', 'е') to d }
        val full = allProducts.map { (n, d) -> n.lowercase().replace('ё', 'е') to d }
        // Длинные ключи первыми; при равной длине — явные основы важнее полных названий.
        (explicit + full).distinctBy { it.first }.sortedByDescending { it.first.length }
    }

    /** Ключ-основа должен начинать слово: «ром» не найдётся в «хром», а «нут» — в «минутке». */
    private fun matchesWordStart(text: String, key: String): Boolean {
        var from = 0
        while (true) {
            val i = text.indexOf(key, from)
            if (i < 0) return false
            if (i == 0 || !text[i - 1].isLetterOrDigit()) return true
            from = i + 1
        }
    }

    /** Угадать отдел по названию. */
    fun guessDepartment(name: String): String {
        val n = name.trim().lowercase().replace('ё', 'е')
        if (n.isBlank()) return OTHER
        return lookup.firstOrNull { (k, _) -> matchesWordStart(n, k) }?.second ?: OTHER
    }

    /** Срок годности по умолчанию для купленного продукта (дней) — null, если в холодильник класть не нужно. */
    fun defaultExpiryDays(category: String): Int? = department(category).defaultExpiryDays

    /** Популярные продукты для быстрых чипов, когда истории покупок ещё нет. */
    val starterSuggestions: List<String> = listOf(
        "Молоко", "Хлеб белый", "Яйца куриные", "Сыр", "Масло сливочное", "Куриное филе", "Фарш домашний", "Картошка", "Лук репчатый", "Морковь", "Помидоры", "Огурцы",
        "Яблоки", "Бананы", "Макароны", "Рис", "Гречка", "Сахар", "Соль", "Кофе молотый", "Чай чёрный", "Вода", "Йогурт натуральный", "Творог", "Сметана", "Кефир",
        "Туалетная бумага", "Средство для посуды", "Корм для кота", "Бумажные полотенца", "Стиральный порошок",
    )

    /** Нормализованная форма для поиска: нижний регистр, «е» вместо «ё». */
    fun norm(s: String): String = s.trim().lowercase().replace('ё', 'е')

    /** Индекс товара в памяти: нормализованное название и его слова — строится один раз. */
    class Indexed(val name: String, val department: String, val norm: String, val words: List<String>)

    /** Поисковый индекс всего каталога (строится лениво при первом поиске). */
    val index: List<Indexed> by lazy {
        allProducts.map { (name, dep) -> val n = norm(name); Indexed(name, dep, n, n.split(' ', '-').filter { it.isNotBlank() }) }
    }

    /**
     * Мгновенный поиск по всем отделам: сначала названия, начинающиеся с запроса, потом — где с запроса начинается любое слово,
     * потом — содержащие запрос. Запрос из одной буквы ищем только по началу названия.
     */
    fun search(query: String, limit: Int = 12): List<String> =
        if (norm(query).length < 2) emptyList() else searchIndexed(query, limit).map { it.name }

    fun searchIndexed(query: String, limit: Int = 40): List<Indexed> {
        val q = norm(query)
        if (q.isEmpty()) return emptyList()
        val starts = ArrayList<Indexed>()
        val wordStarts = ArrayList<Indexed>()
        val contains = ArrayList<Indexed>()
        for (p in index) {
            when {
                p.norm.startsWith(q) -> starts += p
                q.length >= 2 && p.words.any { it.startsWith(q) } -> wordStarts += p
                q.length >= 3 && p.norm.contains(q) -> contains += p
            }
        }
        // Короткие названия первыми: «Молоко» выше «Молоко 2,5%».
        return (starts.sortedBy { it.norm.length } + wordStarts + contains).distinctBy { it.norm }.take(limit)
    }

    /** Маленькая иконка товара по ключевому слову (для списков каталога); если не нашли — эмодзи отдела. */
    fun emojiFor(name: String, category: String = ""): String {
        val n = norm(name)
        productEmoji.firstOrNull { (k, _) -> matchesWordStart(n, k) }?.let { return it.second }
        return department(category.ifBlank { guessDepartment(name) }).emoji
    }

    private val productEmoji: List<Pair<String, String>> = listOf(
        "молок" to "🥛", "кефир" to "🥛", "ряженк" to "🥛", "йогурт" to "🥛", "сливк" to "🥛", "сметан" to "🥛", "творог" to "🥛", "масло слив" to "🧈", "маргарин" to "🧈",
        "сыр" to "🧀", "яйц" to "🥚", "хлеб" to "🍞", "батон" to "🥖", "багет" to "🥖", "булоч" to "🥐", "круассан" to "🥐", "лаваш" to "🫓", "пита" to "🫓", "тортиль" to "🫓",
        "картош" to "🥔", "картоф" to "🥔", "морков" to "🥕", "лук" to "🧅", "чеснок" to "🧄", "помидор" to "🍅", "томат" to "🍅", "огурц" to "🥒", "перец" to "🫑", "капуст" to "🥬",
        "брокколи" to "🥦", "кабач" to "🥒", "баклажан" to "🍆", "тыкв" to "🎃", "кукуруз" to "🌽", "авокадо" to "🥑", "салат" to "🥬", "шпинат" to "🥬", "укроп" to "🌿", "петрушк" to "🌿",
        "кинз" to "🌿", "базилик" to "🌿", "зелен" to "🌿", "гриб" to "🍄", "шампиньон" to "🍄", "яблок" to "🍎", "груш" to "🍐", "банан" to "🍌", "апельсин" to "🍊", "мандарин" to "🍊",
        "лимон" to "🍋", "лайм" to "🍋", "виноград" to "🍇", "клубник" to "🍓", "малин" to "🍓", "черник" to "🫐", "голубик" to "🫐", "вишн" to "🍒", "черешн" to "🍒", "арбуз" to "🍉",
        "дын" to "🍈", "персик" to "🍑", "манго" to "🥭", "ананас" to "🍍", "киви" to "🥝", "кокос" to "🥥", "гранат" to "🍎", "хурм" to "🍊",
        "куриц" to "🍗", "курин" to "🍗", "цыпл" to "🍗", "индейк" to "🍗", "говядин" to "🥩", "свинин" to "🥩", "баранин" to "🥩", "фарш" to "🥩", "стейк" to "🥩", "бекон" to "🥓",
        "колбас" to "🌭", "сосиск" to "🌭", "сардельк" to "🌭", "ветчин" to "🍖", "рыб" to "🐟", "лосос" to "🐟", "форел" to "🐟", "сельд" to "🐟", "тунец" to "🐟", "креветк" to "🦐",
        "кальмар" to "🦑", "мидии" to "🦪", "икр" to "🍣", "крабов" to "🦀",
        "рис" to "🍚", "гречк" to "🌾", "овсян" to "🌾", "крупа" to "🌾", "мука" to "🌾", "макарон" to "🍝", "спагетти" to "🍝", "паста" to "🍝", "лапш" to "🍜", "пельмен" to "🥟", "варени" to "🥟",
        "сахар" to "🍬", "соль" to "🧂", "специ" to "🧂", "перец молот" to "🧂", "масло подсол" to "🫒", "масло олив" to "🫒", "уксус" to "🧴", "мёд" to "🍯", "мед " to "🍯",
        "орех" to "🥜", "арахис" to "🥜", "миндал" to "🥜", "семеч" to "🌻", "фасол" to "🫘", "нут" to "🫘", "чечевиц" to "🫘", "горох" to "🫛",
        "кетчуп" to "🥫", "майонез" to "🥫", "соус" to "🥫", "консерв" to "🥫", "паштет" to "🥫", "горчиц" to "🌭", "оливк" to "🫒", "маслин" to "🫒",
        "шоколад" to "🍫", "конфет" to "🍬", "печень" to "🍪", "вафл" to "🧇", "торт" to "🎂", "пирож" to "🧁", "кекс" to "🧁", "мороженое" to "🍦", "зефир" to "🍡", "мармелад" to "🍬",
        "чипс" to "🍟", "сухарик" to "🍘", "попкорн" to "🍿", "джем" to "🍯", "варень" to "🍯",
        "вода" to "💧", "сок" to "🧃", "морс" to "🧃", "компот" to "🧃", "квас" to "🍺", "лимонад" to "🥤", "кола" to "🥤", "газиров" to "🥤", "энергетик" to "⚡",
        "чай" to "🍵", "кофе" to "☕", "какао" to "☕", "цикорий" to "☕", "пиво" to "🍺", "вино" to "🍷", "шампанск" to "🍾", "просекко" to "🍾", "водк" to "🍸", "виски" to "🥃", "коньяк" to "🥃",
        "подгузник" to "🍼", "памперс" to "🍼", "смесь" to "🍼", "пюре" to "🍼",
        "стиральн" to "🧺", "для стирки" to "🧺", "кондиционер для бел" to "🧺", "пятновыводител" to "🧺", "отбеливател" to "🧺", "для посуд" to "🍽️", "посудомо" to "🍽️", "губк" to "🧽",
        "тряпк" to "🧽", "микрофибр" to "🧽", "перчатк" to "🧤", "для пола" to "🪣", "швабр" to "🧹", "веник" to "🧹", "ведро" to "🪣", "мешки для мусора" to "🗑️", "пакеты для мусора" to "🗑️",
        "туалетн" to "🧻", "бумажные полотен" to "🧻", "салфетк" to "🧻", "плёнк" to "🎞️", "фольг" to "🎞️", "пергамент" to "📜", "рукав" to "📜", "освежител" to "🌸", "средство" to "🧴",
        "антижир" to "🧴", "крот" to "🚿", "для труб" to "🚿", "унитаз" to "🚽", "ванн" to "🛁", "стёкол" to "🪟", "стекол" to "🪟", "батарейк" to "🔋", "лампоч" to "💡",
        "шампун" to "🧴", "бальзам" to "🧴", "гель для душ" to "🧴", "мыло" to "🧼", "зубн" to "🪥", "дезодорант" to "🧴", "бритв" to "🪒", "станк" to "🪒", "прокладк" to "🩸", "тампон" to "🩸",
        "ватн" to "☁️", "вата" to "☁️", "крем" to "🧴", "духи" to "🌸", "парфюм" to "🌸", "тушь" to "💄", "помад" to "💄", "лак" to "💅",
        "корм" to "🐾", "наполнител" to "🐾", "лакомств" to "🦴", "игрушк" to "🧸",
        "таблет" to "💊", "капсул" to "💊", "сироп" to "🧪", "капли" to "💧", "спрей" to "🧴", "мазь" to "🧴", "гель" to "🧴", "пластыр" to "🩹", "бинт" to "🩹", "термометр" to "🌡️",
        "градусник" to "🌡️", "витамин" to "💊", "маск" to "😷", "шприц" to "💉", "антисептик" to "🧴", "перекис" to "🧪", "йод" to "🧪", "зелёнк" to "🧪", "зеленк" to "🧪",
        "свеч" to "🕯️", "скотч" to "📦", "клей" to "🧴", "цвет" to "💐", "букет" to "💐", "полотенц" to "🧻", "постельн" to "🛏️", "подушк" to "🛏️", "сковород" to "🍳", "кастрюл" to "🍲",
        "нож" to "🔪", "тарелк" to "🍽️", "кружк" to "☕", "стакан" to "🥛", "зарядк" to "🔌", "кабел" to "🔌", "удлинител" to "🔌",
    )
}
