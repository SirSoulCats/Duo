package app.duo.home.ui.kitchen

import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockKind
import app.duo.home.data.model.formatQuantity
import app.duo.home.data.repository.ShoppingRepositoryImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class KitchenLogicTest {

    private val today = LocalDate.of(2026, 12, 9)

    // ---------- разбор ввода ----------

    @Test
    fun `parses name quantity and unit in common forms`() {
        assertEquals(ShoppingInput.Parsed("Молоко", 2.0, "шт"), ShoppingInput.parse("молоко 2"))
        assertEquals(ShoppingInput.Parsed("Яйца", 10.0, "шт"), ShoppingInput.parse("яйца 10 шт"))
        assertEquals(ShoppingInput.Parsed("Сыр", 300.0, "г"), ShoppingInput.parse("сыр 300г"))
        assertEquals(ShoppingInput.Parsed("Картошка", 2.0, "кг"), ShoppingInput.parse("2 кг картошка"))
        assertEquals(ShoppingInput.Parsed("Молоко", 1.5, "л"), ShoppingInput.parse("молоко 1,5 л"))
        assertEquals(ShoppingInput.Parsed("Хлеб", 1.0, "шт"), ShoppingInput.parse("  хлеб "))
    }

    @Test
    fun `does not eat digits that are part of the name`() {
        // «кола 0.5» — количество 0.5 без единицы; «Coca-Cola 2л» — 2 л
        assertEquals(ShoppingInput.Parsed("Coca-Cola", 2.0, "л"), ShoppingInput.parse("Coca-Cola 2л"))
        assertEquals("", ShoppingInput.parse("").name)
    }

    @Test
    fun `quantity formatting drops trailing zeros`() {
        assertEquals("2 кг", formatQuantity(2.0, "кг"))
        assertEquals("1,5 л", formatQuantity(1.5, "л"))
        assertEquals("3", formatQuantity(3.0, ""))
    }

    // ---------- каталог ----------

    @Test
    fun `guesses departments and prefers specific keys`() {
        assertEquals("Молочное и яйца", ShoppingCatalog.guessDepartment("Молоко 3,2%"))
        assertEquals("Молочное и яйца", ShoppingCatalog.guessDepartment("Масло сливочное"))
        assertEquals("Бакалея", ShoppingCatalog.guessDepartment("Масло подсолнечное"))
        assertEquals("Овощи и фрукты", ShoppingCatalog.guessDepartment("картофель"))
        assertEquals("Для питомцев", ShoppingCatalog.guessDepartment("Корм для кота"))
        assertEquals("Бытовая химия", ShoppingCatalog.guessDepartment("Туалетная бумага"))
        assertEquals("Мясо, птица, рыба", ShoppingCatalog.guessDepartment("Куриное филе"))
        assertEquals(ShoppingCatalog.OTHER, ShoppingCatalog.guessDepartment("Что-то непонятное"))
        assertEquals(ShoppingCatalog.OTHER, ShoppingCatalog.guessDepartment(""))
        // длинное совпадение важнее короткого
        assertEquals("Мясо, птица, рыба", ShoppingCatalog.guessDepartment("Печень говяжья"))
        assertEquals("Сладкое и снеки", ShoppingCatalog.guessDepartment("Печенье овсяное"))
        assertEquals("Гигиена и красота", ShoppingCatalog.guessDepartment("Зубная паста"))
        assertEquals("Консервы и соусы", ShoppingCatalog.guessDepartment("Томатная паста"))
        assertEquals("Бакалея", ShoppingCatalog.guessDepartment("Паста"))
        assertEquals("Кулинария", ShoppingCatalog.guessDepartment("Салат оливье"))
        assertEquals("Овощи и фрукты", ShoppingCatalog.guessDepartment("Салат айсберг"))
        assertEquals("Алкоголь", ShoppingCatalog.guessDepartment("Пиво светлое"))
        assertEquals("Напитки", ShoppingCatalog.guessDepartment("Безалкогольное пиво"))
        assertEquals("Аптека", ShoppingCatalog.guessDepartment("таблетки от головы"))
        assertEquals("Бытовая химия", ShoppingCatalog.guessDepartment("Таблетки для посудомойки"))
        assertEquals("Для дома", ShoppingCatalog.guessDepartment("Чайник"))
        assertEquals("Чай и кофе", ShoppingCatalog.guessDepartment("Чай зелёный"))
    }

    @Test
    fun `keywords match only at word start`() {
        // «ром» не должен находиться внутри «хром», «нут» — внутри «минутка»
        assertEquals(ShoppingCatalog.OTHER, ShoppingCatalog.guessDepartment("Хром"))
        assertEquals(ShoppingCatalog.OTHER, ShoppingCatalog.guessDepartment("Минутка"))
        assertEquals("Алкоголь", ShoppingCatalog.guessDepartment("Ром"))
        assertEquals("Бакалея", ShoppingCatalog.guessDepartment("Нут"))
        assertEquals("Напитки", ShoppingCatalog.guessDepartment("Крем-сода"))
    }

    @Test
    fun `every catalog product resolves to its own department`() {
        val wrong = ShoppingCatalog.allProducts.filter { (name, dep) -> ShoppingCatalog.guessDepartment(name) != dep }
        assertEquals("Товары попали не в свой отдел: $wrong", emptyList<Pair<String, String>>(), wrong)
        assertTrue(ShoppingCatalog.allProducts.size > 1000)
        assertEquals(ShoppingCatalog.allProducts.size, ShoppingCatalog.allProducts.map { it.first.lowercase() }.distinct().size)
    }

    @Test
    fun `catalog search prefers prefix matches`() {
        val r = ShoppingCatalog.search("моло")
        assertEquals("Молоко", r.first())
        assertTrue(r.all { it.lowercase().contains("моло") })
        assertTrue(ShoppingCatalog.search("м").isEmpty())
        assertTrue(ShoppingCatalog.search("сметан").contains("Сметана"))
        // поиск по началу любого слова: «сливоч» находит «Масло сливочное»
        assertTrue(ShoppingCatalog.search("сливоч").contains("Масло сливочное"))
    }

    @Test
    fun `departments are ordered as a store route and perishables have default expiry`() {
        assertTrue(ShoppingCatalog.order("Овощи и фрукты") < ShoppingCatalog.order("Молочное и яйца"))
        assertTrue(ShoppingCatalog.order("Молочное и яйца") < ShoppingCatalog.order("Бытовая химия"))
        assertEquals(ShoppingCatalog.departments.size, ShoppingCatalog.order("нет такого"))
        assertEquals(7, ShoppingCatalog.defaultExpiryDays("Молочное и яйца"))
        assertNull(ShoppingCatalog.defaultExpiryDays("Бакалея"))
        assertEquals(ShoppingCatalog.departments.size, ShoppingCatalog.departments.map { it.name }.distinct().size)
    }

    // ---------- секции и подсказки ----------

    @Test
    fun `sections follow store route and keep insertion order inside`() {
        val list = listOf(
            ShoppingItem(id = "1", name = "Порошок", category = "Бытовая химия", createdAt = 1),
            ShoppingItem(id = "2", name = "Молоко", category = "Молочное и яйца", createdAt = 2),
            ShoppingItem(id = "3", name = "Яблоки", category = "Овощи и фрукты", createdAt = 3),
            ShoppingItem(id = "4", name = "Кефир", category = "Молочное и яйца", createdAt = 1),
            ShoppingItem(id = "5", name = "Что-то", category = "", createdAt = 1),
        )
        val sections = KitchenViewModel.sections(list)
        assertEquals(listOf("Овощи и фрукты", "Молочное и яйца", "Бытовая химия", "Прочее"), sections.map { it.department.name })
        assertEquals(listOf("Кефир", "Молоко"), sections[1].items.map { it.name })
    }

    @Test
    fun `suggestions prefer history by buy count and exclude items already in list`() {
        val history = listOf(
            PurchaseHistoryItem(name = "Молоко", buyCount = 10),
            PurchaseHistoryItem(name = "Морковь", buyCount = 3),
            PurchaseHistoryItem(name = "Мороженое", buyCount = 7),
        )
        val current = listOf(ShoppingItem(name = "Морковь"))
        val s = KitchenViewModel.suggestions("мо", history, current)
        assertEquals(listOf("Молоко", "Мороженое"), s.take(2))
        assertFalse("Морковь" in s)
        // после истории подтягивается каталог
        assertTrue(s.size > 2 && s.size <= 12)
        // пустой ввод — часто покупаемое первым, потом стартовый каталог
        val empty = KitchenViewModel.suggestions("", history, emptyList())
        assertEquals("Молоко", empty.first())
        assertTrue(empty.size <= 12)
        // уже введённое название не предлагаем
        assertFalse("Молоко" in KitchenViewModel.suggestions("молоко", history, emptyList()))
    }

    // ---------- холодильник ----------

    @Test
    fun `pantry sections split soon fresh and undated`() {
        fun d(x: Long) = KitchenViewModel.dayMillis(today.plusDays(x))
        val items = listOf(
            PantryItem(id = "a", name = "Сметана", expiresAt = d(1)),
            PantryItem(id = "b", name = "Сыр", expiresAt = d(10)),
            PantryItem(id = "c", name = "Йогурт", expiresAt = d(-2)),
            PantryItem(id = "d", name = "Рис"),
            PantryItem(id = "e", name = "Курица", expiresAt = d(3)),
        )
        val sections = KitchenViewModel.pantrySections(items, today)
        assertEquals(listOf("Съешь меня скоро", "Свежее", "Без срока"), sections.map { it.title })
        assertEquals(listOf("Йогурт", "Сметана", "Курица"), sections[0].items.map { it.name })
        assertTrue(sections[0].alert)
    }

    @Test
    fun `pantry sort by name and by department`() {
        val items = listOf(
            PantryItem(id = "a", name = "Сметана", category = "Молочные продукты"),
            PantryItem(id = "b", name = "йогурт", category = "Молочные продукты"),
            PantryItem(id = "c", name = "Хлеб", category = "Хлебобулочные"),
        )
        // По названию — одна секция, алфавит (регистр не важен)
        val byName = KitchenViewModel.pantrySections(items, today, "food", PantrySort.NAME)
        assertEquals(1, byName.size)
        assertEquals(listOf("По алфавиту"), byName.map { it.title })
        assertEquals(listOf("йогурт", "Сметана", "Хлеб"), byName[0].items.map { it.name })
        // По отделу — группировка по категории, внутри алфавит
        val byDep = KitchenViewModel.pantrySections(items, today, "food", PantrySort.DEPARTMENT)
        assertEquals(2, byDep.size)
        assertTrue(byDep[0].title.contains("Молочные продукты"))
        assertEquals(listOf("йогурт", "Сметана"), byDep[0].items.map { it.name })
        // У бытовой химии сроков нет: «По сроку» = отделы (как и раньше)
        val chem = KitchenViewModel.pantrySections(items, today, "household", PantrySort.EXPIRY)
        assertEquals(byDep.map { it.title }, chem.map { it.title })
        // Пусто — пусто во всех режимах
        assertTrue(KitchenViewModel.pantrySections(emptyList(), today, "food", PantrySort.NAME).isEmpty())
    }

    @Test
    fun `expiry labels`() {
        assertEquals("до сегодня", KitchenViewModel.expiryLabel(today, today))
        assertEquals("до завтра", KitchenViewModel.expiryLabel(today.plusDays(1), today))
        assertEquals("ещё 3 дня", KitchenViewModel.expiryLabel(today.plusDays(3), today))
        assertEquals("просрочено 1 день", KitchenViewModel.expiryLabel(today.minusDays(1), today))
        assertTrue(KitchenViewModel.expiryLabel(today.plusDays(40), today).startsWith("до "))
    }

    @Test
    fun `plural and history key`() {
        assertEquals("позиция", KitchenViewModel.plural(1, "позиция", "позиции", "позиций"))
        assertEquals("позиции", KitchenViewModel.plural(3, "позиция", "позиции", "позиций"))
        assertEquals("позиций", KitchenViewModel.plural(11, "позиция", "позиции", "позиций"))
        assertEquals(ShoppingRepositoryImpl.historyKey("Молоко "), ShoppingRepositoryImpl.historyKey("молоко"))
        assertEquals("масло_сливочное", ShoppingRepositoryImpl.historyKey("Масло сливочное!"))
    }

    // ---------- 0.8.1: степпер каталога, запасы ----------

    @Test
    fun `manual quantity parses number with optional unit`() {
        assertEquals(400.0 to "г", ShoppingInput.parseQuantity("400 г", "шт"))
        assertEquals(1.5 to "кг", ShoppingInput.parseQuantity("1,5 кг"))
        assertEquals(3.0 to "уп", ShoppingInput.parseQuantity("3", "уп"))
        assertNull(ShoppingInput.parseQuantity("0"))
        assertNull(ShoppingInput.parseQuantity("много"))
        assertEquals(100.0, ShoppingInput.step("г"), 0.0)
        assertEquals(100.0, ShoppingInput.step("мл"), 0.0)
        assertEquals(1.0, ShoppingInput.step("шт"), 0.0)
    }

    @Test
    fun `pantry step down decides decrease ask-remove or blocked`() {
        // У10: «−» на строке запасов — уменьшаем, пока выше нуля.
        assertEquals(ShoppingInput.StepDown.Decrease, ShoppingInput.pantryStepDown(5.0, "шт", inShopping = false))
        assertEquals(ShoppingInput.StepDown.Decrease, ShoppingInput.pantryStepDown(1.5, "шт", inShopping = false))
        assertEquals(ShoppingInput.StepDown.Decrease, ShoppingInput.pantryStepDown(250.0, "г", inShopping = false))
        // Ноль или меньше — без Закупок: спрашиваем «Съели/Кончилось».
        assertEquals(ShoppingInput.StepDown.AskRemove, ShoppingInput.pantryStepDown(1.0, "шт", inShopping = false))
        assertEquals(ShoppingInput.StepDown.AskRemove, ShoppingInput.pantryStepDown(0.5, "шт", inShopping = false))
        assertEquals(ShoppingInput.StepDown.AskRemove, ShoppingInput.pantryStepDown(100.0, "г", inShopping = false))
        // Товар в Закупках — не уменьшаем до нуля.
        assertEquals(ShoppingInput.StepDown.Blocked, ShoppingInput.pantryStepDown(1.0, "шт", inShopping = true))
        assertEquals(ShoppingInput.StepDown.Blocked, ShoppingInput.pantryStepDown(100.0, "г", inShopping = true))
        // Но выше нуля — уменьшаем, даже если он в Закупках.
        assertEquals(ShoppingInput.StepDown.Decrease, ShoppingInput.pantryStepDown(2.0, "шт", inShopping = true))
    }

    @Test
    fun `stock kinds are food chemistry medicine with new titles`() {
        assertEquals(listOf("Продукты", "Быт", "Аптечка"), StockKind.entries.map { it.title })
        assertEquals(StockKind.CHEMISTRY, ShoppingCatalog.stockFor("Бытовая химия"))
        assertEquals(StockKind.MEDICINE, ShoppingCatalog.stockFor("Аптека"))
        assertEquals(StockKind.FOOD, ShoppingCatalog.stockFor("Молочное и яйца"))
        // 0.8.1: бренды химии и аптечка по названиям ищутся в каталоге
        assertTrue(ShoppingCatalog.searchIndexed("vanish", 5).isNotEmpty())
        assertTrue(ShoppingCatalog.searchIndexed("finish", 5).isNotEmpty())
        assertTrue(ShoppingCatalog.searchIndexed("кеторол", 5).isNotEmpty())
        assertTrue(ShoppingCatalog.allProducts.size >= 5000)
    }

    // ---------- У12 фаза 1: несохранённые правки ----------

    @Test
    fun `editor quantity parsing mirrors the save rule`() {
        assertEquals(1.5, ShoppingInput.editorQuantity("1,5"), 0.0)
        assertEquals(1.5, ShoppingInput.editorQuantity("1.5"), 0.0)
        assertEquals(300.0, ShoppingInput.editorQuantity("300"), 0.0)
        assertEquals(1.0, ShoppingInput.editorQuantity(""), 0.0)
        assertEquals(1.0, ShoppingInput.editorQuantity("0"), 0.0)
        assertEquals(1.0, ShoppingInput.editorQuantity("abc"), 0.0)
    }

    @Test
    fun `dirty detection notices shopping edits and ignores untouched copies`() {
        val shop = ShoppingItem(name = "Молоко", quantity = 2.0, unit = "л", category = "Молочное и яйца")
        assertFalse(ShoppingInput.shoppingDirty(shop, shop.copy()))
        // Поле количества показывает округлённое значение — микроразница не правка.
        assertFalse(ShoppingInput.shoppingDirty(shop, shop.copy(quantity = 2.0005)))
        assertTrue(ShoppingInput.shoppingDirty(shop, shop.copy(name = "Кефир")))
        assertTrue(ShoppingInput.shoppingDirty(shop, shop.copy(quantity = 3.0)))
        assertTrue(ShoppingInput.shoppingDirty(shop, shop.copy(unit = "шт")))
        assertTrue(ShoppingInput.shoppingDirty(shop, shop.copy(category = "Хлеб и выпечка")))
        assertTrue(ShoppingInput.shoppingDirty(shop, shop.copy(note = "без лактозы")))
    }

    @Test
    fun `dirty detection notices pantry edits including expiry and purpose`() {
        val pan = PantryItem(name = "Сыр", quantity = 300.0, unit = "г", category = "Молочное и яйца")
        assertFalse(ShoppingInput.pantryDirty(pan, pan.copy()))
        assertTrue(ShoppingInput.pantryDirty(pan, pan.copy(expiresAt = 123L)))
        assertTrue(ShoppingInput.pantryDirty(pan, pan.copy(purpose = "от головы")))
        assertTrue(ShoppingInput.pantryDirty(pan, pan.copy(note = "открыто")))
        assertTrue(ShoppingInput.pantryDirty(pan, pan.copy(quantity = 250.0)))
    }

    // ---------------- Ф3: отделы запасов ----------------

    @Test
    fun `effective departments are builtins with overrides plus customs`() {
        val settings = app.duo.home.data.model.KitchenSettings(
            builtinOverrides = mapOf(
                "food" to app.duo.home.data.model.StockDepartmentOverride(title = "Еда", emoji = "🍎"),
                // Частичная правка: только эмодзи — название остаётся встроенное.
                "meds" to app.duo.home.data.model.StockDepartmentOverride(emoji = "💊"),
            ),
            customDepartments = listOf(
                app.duo.home.data.model.CustomStockDepartment(id = "abc123", title = "Питомцы", emoji = "🐾"),
            ),
        )
        val eff = app.duo.home.data.model.StockDepartments.effective(settings)
        assertEquals(listOf("food", "household", "meds", "abc123"), eff.map { it.id })
        assertEquals("Еда", eff[0].title)
        assertEquals("pantry", eff[0].collection) // коллекция встроенного не меняется
        assertEquals("household", eff[1].collection)
        assertEquals("Аптечка", eff[2].title) // пустое название правки — встроенное
        assertEquals("stock_abc123", eff[3].collection)
        assertEquals(StockKind.FOOD, eff[0].builtinKind)
        assertNull(eff[3].builtinKind)
        assertEquals("Еда", app.duo.home.data.model.StockDepartments.forKind(StockKind.FOOD, settings).title)
        assertEquals("stock_abc123", app.duo.home.data.model.StockDepartments.byId("abc123", settings)?.collection)
        assertNull(app.duo.home.data.model.StockDepartments.byId("nope", settings))
    }

    @Test
    fun `pantrySections treats custom department like food by expiry`() {
        val items = listOf(
            PantryItem(id = "a", name = "Корм", expiresAt = dayMillisOf(1)),
        )
        val sections = KitchenViewModel.pantrySections(items, today, "abc123")
        assertEquals(listOf("Съешь меня скоро"), sections.map { it.title })
    }

    private fun dayMillisOf(offsetDays: Long): Long =
        today.plusDays(offsetDays).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}
