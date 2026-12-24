package app.duo.home.ui.settings

import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.PinnedExpense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
