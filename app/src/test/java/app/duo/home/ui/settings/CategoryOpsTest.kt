package app.duo.home.ui.settings

import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.CustomStockDepartment
import app.duo.home.data.model.KitchenSettings
import app.duo.home.data.model.PinnedExpense
import app.duo.home.data.model.StockDepartmentOverride
import app.duo.home.data.model.StockDepartments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Б1 (фидбек 24.12.2026): операции над своими категориями должны **накапливать** список
 * и не трогать остальные поля `financeSettings/main` (тарифы, бюджет, лимиты, закреплённые).
 */
class CategoryOpsTest {

    private val existing = FinanceSettings(
        tariffs = mapOf("cold" to 50.0),
        monthlyBudget = 30_000.0,
        categoryLimits = mapOf("Кафе" to 5_000.0),
        pinned = listOf(PinnedExpense(title = "Кофе", amount = 300.0, category = "Кафе")),
        customCategories = listOf(ExpenseCategories.CustomCategory("Алкоголь", "🍺")),
    )

    @Test
    fun `add appends after existing custom categories and keeps settings fields`() {
        val out = CategoryOps.add(existing, "Быт", "🧴")!!
        assertEquals(listOf("Алкоголь", "Быт"), out.customCategories.map { it.name })
        assertEquals(existing.tariffs, out.tariffs)
        assertEquals(existing.monthlyBudget, out.monthlyBudget, 0.0)
        assertEquals(existing.categoryLimits, out.categoryLimits)
        assertEquals(existing.pinned, out.pinned)
    }

    @Test
    fun `add rejects duplicates builtin and custom case insensitive`() {
        assertNull(CategoryOps.add(existing, "продукты", "🛒")) // встроенная
        assertNull(CategoryOps.add(existing, "алкоголь", "🍻")) // своя, другой регистр
        assertNull(CategoryOps.add(existing, "   ", "💸")) // пустое имя
    }

    @Test
    fun `add trims name and defaults emoji when blank`() {
        val out = CategoryOps.add(FinanceSettings(), "  Быт  ", "")!!
        val added = out.customCategories.single()
        assertEquals("Быт", added.name)
        assertEquals("💸", added.emoji)
    }

    @Test
    fun `rename changes only target and keeps others`() {
        val two = existing.copy(
            customCategories = existing.customCategories + ExpenseCategories.CustomCategory("Быт", "🧴"),
        )
        val out = CategoryOps.rename(two, "Алкоголь", "Спиртное", "🍻")!!
        assertEquals(listOf("Спиртное", "Быт"), out.customCategories.map { it.name })
        assertEquals("🍻", out.customCategories.first().emoji)
        assertEquals(existing.tariffs, out.tariffs)
        assertEquals(existing.pinned, out.pinned)
    }

    @Test
    fun `rename rejects clash with builtin or other custom and blank`() {
        assertNull(CategoryOps.rename(existing, "Алкоголь", "Продукты", "🛒"))
        val two = existing.copy(
            customCategories = existing.customCategories + ExpenseCategories.CustomCategory("Быт", "🧴"),
        )
        assertNull(CategoryOps.rename(two, "Алкоголь", "быт", "🧴"))
        assertNull(CategoryOps.rename(existing, "Алкоголь", "  ", "🍻"))
    }

    // ---------------------------------------------------------------- У4: встроенные категории

    @Test
    fun `hide removes builtin from visible list, idempotent, keeps settings fields`() {
        val out = CategoryOps.hide(existing, "Подписки")
        assertEquals(listOf("Подписки"), out.hiddenCategories)
        assertTrue(ExpenseCategories.visibleBuiltins(out).none { it.name == "Подписки" })
        assertEquals(ExpenseCategories.ALL.size - 1, ExpenseCategories.visibleBuiltins(out).size)
        assertEquals(existing.customCategories, out.customCategories)
        assertEquals(existing.tariffs, out.tariffs)
        assertEquals(out, CategoryOps.hide(out, "подписки")) // без учёта регистра, повторно — без дубля
    }

    @Test
    fun `setBuiltinEmoji overrides only that builtin`() {
        val out = CategoryOps.setBuiltinEmoji(existing, "Кафе", "🍵")
        val vis = ExpenseCategories.visibleBuiltins(out)
        assertEquals("🍵", vis.first { it.name == "Кафе" }.emoji)
        assertEquals("🛒", vis.first { it.name == "Продукты" }.emoji)
        assertEquals(existing.hiddenCategories, out.hiddenCategories)
        val blank = CategoryOps.setBuiltinEmoji(existing, "Кафе", "")
        assertEquals("💸", ExpenseCategories.visibleBuiltins(blank).first { it.name == "Кафе" }.emoji)
    }

    @Test
    fun `renameBuiltin hides old, adds custom, moves limit and drops stale override`() {
        val withOverride = CategoryOps.setBuiltinEmoji(existing, "Кафе", "🍵")
        val out = CategoryOps.renameBuiltin(withOverride, "Кафе", "Кофейня", "☕")!!
        assertEquals(listOf("Кафе"), out.hiddenCategories)
        val added = out.customCategories.last()
        assertEquals("Кофейня", added.name)
        assertEquals("☕", added.emoji)
        assertEquals(5_000.0, out.categoryLimits["Кофейня"]!!, 0.0)
        assertNull(out.categoryLimits["Кафе"])
        assertTrue(out.builtinEmoji.isEmpty())
        assertEquals(existing.tariffs, out.tariffs)
        assertEquals(existing.pinned, out.pinned)
        assertTrue(ExpenseCategories.visibleBuiltins(out).none { it.name == "Кафе" })
    }

    @Test
    fun `renameBuiltin rejects blank and clash with other builtin or custom`() {
        assertNull(CategoryOps.renameBuiltin(existing, "Кафе", "  ", "☕"))
        assertNull(CategoryOps.renameBuiltin(existing, "Кафе", "Продукты", "🛒"))
        assertNull(CategoryOps.renameBuiltin(existing, "Кафе", "Алкоголь", "🍺"))
    }

    @Test
    fun `custom rename moves its limit key case insensitively`() {
        val withLimit = existing.copy(
            customCategories = existing.customCategories + ExpenseCategories.CustomCategory("Быт", "🧴"),
            categoryLimits = existing.categoryLimits + ("быт" to 700.0),
        )
        val out = CategoryOps.rename(withLimit, "Быт", "Хозтовар", "🧴")!!
        assertEquals(5_000.0, out.categoryLimits["Кафе"]!!, 0.0)
        assertEquals(700.0, out.categoryLimits["Хозтовар"]!!, 0.0)
        assertNull(out.categoryLimits["быт"])
    }

    @Test
    fun `remove deletes only target and keeps settings fields`() {
        val two = existing.copy(
            customCategories = existing.customCategories + ExpenseCategories.CustomCategory("Быт", "🧴"),
        )
        val out = CategoryOps.remove(two, "Алкоголь")
        assertEquals(listOf("Быт"), out.customCategories.map { it.name })
        assertEquals(existing.tariffs, out.tariffs)
        assertEquals(existing.monthlyBudget, out.monthlyBudget, 0.0)
        assertEquals(existing.pinned, out.pinned)
    }

    // ---------------- Ф2: подкатегории ----------------

    @Test
    fun `addSubcategory appends custom and rejects duplicates and bad names`() {
        val withSub = existing.copy(customSubcategories = mapOf("Продукты" to listOf("Свой рынок")))
        val out = CategoryOps.addSubcategory(withSub, "Продукты", "Фермерский")!!
        assertEquals(listOf("Свой рынок", "Фермерский"), out.customSubcategories["Продукты"])
        // Эффективный список: встроенные + свои.
        val names = ExpenseCategories.subcategoriesOf("Продукты", out).map { it.name }
        assertEquals(listOf("Супермаркет", "Рынок и ярмарка", "Доставка продуктов", "Пекарня", "Свой рынок", "Фермерский"), names)
        assertNull(CategoryOps.addSubcategory(withSub, "Продукты", "супермаркет")) // занято встроенной
        assertNull(CategoryOps.addSubcategory(withSub, "Продукты", "А/Б")) // запрещённый символ (ключ лимита)
        assertNull(CategoryOps.addSubcategory(withSub, "Продукты", "   ")) // пустое
    }

    @Test
    fun `renameSubcategory builtin keeps keywords and moves limit`() {
        val st = existing.copy(subcategoryLimits = mapOf("Продукты/Супермаркет" to 5_000.0))
        val out = CategoryOps.renameSubcategory(st, "Продукты", "Супермаркет", isBuiltin = true, "Магазины")!!
        val subs = ExpenseCategories.subcategoriesOf("Продукты", out)
        val renamed = subs.first()
        assertEquals("Магазины", renamed.name)
        assertEquals("Супермаркет", renamed.originName)
        assertTrue(renamed.keywords.contains("пятёрочка")) // угадывание продолжает работать
        assertEquals(mapOf("Продукты/Магазины" to 5_000.0), out.subcategoryLimits)
        assertNull(CategoryOps.renameSubcategory(st, "Продукты", "Супермаркет", isBuiltin = true, "Пекарня")) // занято
    }

    @Test
    fun `renameSubcategory custom edits list and moves limit`() {
        val st = existing.copy(
            customSubcategories = mapOf("Алкоголь" to listOf("Вино", "Пиво")),
            subcategoryLimits = mapOf("Алкоголь/Вино" to 700.0),
        )
        val out = CategoryOps.renameSubcategory(st, "Алкоголь", "Вино", isBuiltin = false, "Вина")!!
        assertEquals(listOf("Вина", "Пиво"), out.customSubcategories["Алкоголь"])
        assertEquals(mapOf("Алкоголь/Вина" to 700.0), out.subcategoryLimits)
    }

    @Test
    fun `removeSubcategory hides builtin, restore brings back, custom is deleted`() {
        val st = existing.copy(
            customSubcategories = mapOf("Продукты" to listOf("Свой рынок")),
            subcategoryLimits = mapOf("Продукты/Пекарня" to 300.0, "Продукты/Свой рынок" to 900.0),
        )
        val hidden = CategoryOps.removeSubcategory(st, "Продукты", "Пекарня", isBuiltin = true)
        assertEquals(listOf("Пекарня"), hidden.hiddenSubcategories["Продукты"])
        assertTrue(ExpenseCategories.subcategoriesOf("Продукты", hidden).none { it.name == "Пекарня" })
        assertEquals(listOf("Пекарня"), ExpenseCategories.hiddenSubcategoriesOf("Продукты", hidden).map { it.name })
        assertNull(hidden.subcategoryLimits["Продукты/Пекарня"]) // лимит снят
        val restored = CategoryOps.restoreSubcategory(hidden, "Продукты", "Пекарня")
        assertTrue(ExpenseCategories.subcategoriesOf("Продукты", restored).any { it.name == "Пекарня" })

        val removed = CategoryOps.removeSubcategory(st, "Продукты", "Свой рынок", isBuiltin = false)
        assertTrue(removed.customSubcategories["Продукты"].isNullOrEmpty())
        assertNull(removed.subcategoryLimits["Продукты/Свой рынок"])
    }

    @Test
    fun `renaming parent category moves subcategory keys and limits`() {
        val custom = existing.copy(
            customSubcategories = mapOf("Алкоголь" to listOf("Вино")),
            subcategoryLimits = mapOf("Алкоголь/Вино" to 700.0),
        )
        val renamedCustom = CategoryOps.rename(custom, "Алкоголь", "Напитки", "🍺")!!
        assertEquals(listOf("Вино"), renamedCustom.customSubcategories["Напитки"])
        assertEquals(mapOf("Напитки/Вино" to 700.0), renamedCustom.subcategoryLimits)

        val builtin = existing.copy(
            customSubcategories = mapOf("Кафе" to listOf("Бранчи")),
            hiddenSubcategories = mapOf("Кафе" to listOf("Рестораны")),
            subcategoryLimits = mapOf("Кафе/Бранчи" to 100.0),
        )
        val renamedBuiltin = CategoryOps.renameBuiltin(builtin, "Кафе", "Кафешки", "☕")!!
        assertEquals(listOf("Бранчи"), renamedBuiltin.customSubcategories["Кафешки"])
        assertEquals(listOf("Рестораны"), renamedBuiltin.hiddenSubcategories["Кафешки"])
        assertEquals(mapOf("Кафешки/Бранчи" to 100.0), renamedBuiltin.subcategoryLimits)
    }

    // ---------------- Ф3: отделы запасов ----------------

    @Test
    fun `addCustom department appends and rejects duplicates`() {
        val out = DepartmentOps.addCustom(KitchenSettings(), "pets1", "Питомцы", "🐾")!!
        assertEquals(listOf(CustomStockDepartment("pets1", "Питомцы", "🐾")), out.customDepartments)
        val eff = StockDepartments.effective(out)
        assertEquals("stock_pets1", eff.last().collection)
        assertNull(DepartmentOps.addCustom(out, "pets2", "питомцы", "🐾")) // занято (регистр)
        assertNull(DepartmentOps.addCustom(out, "pets3", "Продукты", "🍎")) // занято встроенным
        assertNull(DepartmentOps.addCustom(out, "food", "Дача", "🏡")) // id занят
        assertNull(DepartmentOps.addCustom(out, "d1", "   ", "🏡")) // пустое имя
    }

    @Test
    fun `renameBuiltin department overrides display only`() {
        val out = DepartmentOps.renameBuiltin(KitchenSettings(), "food", "Еда и напитки", "🛒")!!
        assertEquals(StockDepartmentOverride(title = "Еда и напитки", emoji = "🛒"), out.builtinOverrides["food"])
        val eff = StockDepartments.effective(out)
        assertEquals("Еда и напитки", eff[0].title)
        assertEquals("pantry", eff[0].collection) // коллекция и id не тронуты
        assertNull(DepartmentOps.renameBuiltin(KitchenSettings(), "food", "Быт", "🛒")) // имя занято
    }

    @Test
    fun `renameCustom and removeCustom keep other departments`() {
        val st = KitchenSettings(
            customDepartments = listOf(
                CustomStockDepartment("a1", "Питомцы", "🐾"),
                CustomStockDepartment("b2", "Дача", "🏡"),
            ),
        )
        val renamed = DepartmentOps.renameCustom(st, "a1", "Зоотовары", "🐶")!!
        assertEquals(
            listOf(CustomStockDepartment("a1", "Зоотовары", "🐶"), CustomStockDepartment("b2", "Дача", "🏡")),
            renamed.customDepartments,
        )
        assertNull(DepartmentOps.renameCustom(st, "a1", "Дача", "🐶")) // занято другим своим
        val removed = DepartmentOps.removeCustom(renamed, "a1")
        assertEquals(listOf(CustomStockDepartment("b2", "Дача", "🏡")), removed.customDepartments)
    }
}
