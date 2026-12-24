package app.duo.home.ui.settings

import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.PinnedExpense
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
}
