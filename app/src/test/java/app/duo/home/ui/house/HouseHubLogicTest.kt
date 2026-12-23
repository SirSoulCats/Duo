package app.duo.home.ui.house

import app.duo.home.core.util.Dates
import app.duo.home.data.model.DocumentCategories
import app.duo.home.data.model.FamilyDocument
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** 0.8.1: хаб «Дом» (10 плиток после П.1: «Запасы» объединяет Продукты/Химию/Аптечку) и «Документы». */
class HouseHubLogicTest {

    private val today = LocalDate.of(2026, 12, 9)
    private fun millis(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `house hub has 10 tiles with unique ids and deep-link lookup`() {
        // П.1 (22.12): 13 секций = 10 плиток бенто + 3 легаси-якоря (Продукты/Химия/Аптечка).
        assertEquals(13, HouseSection.entries.size)
        assertEquals(13, HouseSection.entries.map { it.id }.distinct().size)
        assertEquals(10, HouseSection.entries.count { it.tile })
        assertEquals(HouseSection.SHOPPING, HouseSection.of("shopping"))
        assertEquals(HouseSection.STOCK, HouseSection.of("stock"))
        assertEquals(HouseSection.DOCUMENTS, HouseSection.of("documents"))
        // Якоря/deep-links: старые id продолжают открывать прежние разделы.
        assertEquals(HouseSection.FOOD, HouseSection.of("food"))
        assertEquals(HouseSection.CHEMISTRY, HouseSection.of("chemistry"))
        assertEquals(HouseSection.MEDICINE, HouseSection.of("medicine"))
        assertFalse(HouseSection.FOOD.tile)
        assertFalse(HouseSection.CHEMISTRY.tile)
        assertFalse(HouseSection.MEDICINE.tile)
        assertNull(HouseSection.of("kitchen"))
        assertNull(HouseSection.of(null))
        assertEquals(listOf("Закупки", "Запасы", "Продукты дома", "Книга рецептов", "Меню на неделю", "Бытовая химия", "Аптечка", "Документы", "Семейная Вики", "ТО дома", "Питомцы", "Радар дат", "Посылки и Промо"), HouseSection.entries.map { it.title })
    }

    @Test
    fun `tile badges reflect live counts and highlight alerts`() {
        val s = HouseHubState(shoppingOpen = 7, foodCount = 12, foodSoon = 2, recipesCount = 291, medsCount = 10, medsSoon = 0, docsCount = 3, todayDish = "🍝 Паста")
        assertEquals("Купить: 7 поз. • Каталог" to false, tileBadge(HouseSection.SHOPPING, s))
        assertEquals("Запасов: 12 • Скоро истекут: 2" to true, tileBadge(HouseSection.FOOD, s))
        // П.1: плитка «Запасы» суммирует три подраздела.
        assertEquals("Запасов: 22 • Скоро истекут: 2" to true, tileBadge(HouseSection.STOCK, s))
        assertEquals("Продукты, химия, аптечка" to false, tileBadge(HouseSection.STOCK, HouseHubState()))
        assertEquals("291 рецепт • 🎲 Удиви меня" to false, tileBadge(HouseSection.RECIPES, s))
        assertEquals("Сегодня: 🍝 Паста" to false, tileBadge(HouseSection.MENU, s))
        assertEquals("Лекарств: 10 • Проверить срок: 0" to false, tileBadge(HouseSection.MEDICINE, s))
        assertEquals("Хранилище сканов и номеров (3)" to false, tileBadge(HouseSection.DOCUMENTS, s))
        assertEquals("План питания" to false, tileBadge(HouseSection.MENU, HouseHubState()))
        assertEquals("Список пуст • Каталог" to false, tileBadge(HouseSection.SHOPPING, HouseHubState()))
    }

    @Test
    fun `today dish prefers dinner, falls back to lunch and breakfast, resolves recipe title`() {
        val recipes = listOf(Recipe(id = "r1", title = "Борщ"))
        assertNull(HouseHubViewModel.todayDish(emptyList(), recipes))
        val menu = listOf(
            MenuPlanEntry(id = "a", mealType = "breakfast", title = "Сырники"),
            MenuPlanEntry(id = "b", mealType = "lunch", recipeId = "r1"),
        )
        assertEquals("🍲 Борщ", HouseHubViewModel.todayDish(menu, recipes))
        assertEquals("🍝 Плов", HouseHubViewModel.todayDish(menu + MenuPlanEntry(id = "c", mealType = "dinner", title = "Плов"), recipes))
        assertEquals("🍳 Сырники", HouseHubViewModel.todayDish(menu.take(1), recipes))
    }

    @Test
    fun `soon detects expiry inside horizon`() {
        assertTrue(HouseHubViewModel.soon(PantryItem(expiresAt = millis(today.plusDays(2))), today, 3))
        assertTrue(HouseHubViewModel.soon(PantryItem(expiresAt = millis(today.minusDays(1))), today, 3))
        assertFalse(HouseHubViewModel.soon(PantryItem(expiresAt = millis(today.plusDays(10))), today, 3))
        assertFalse(HouseHubViewModel.soon(PantryItem(expiresAt = null), today, 3))
    }

    // ---------- документы ----------

    private val docs = listOf(
        FamilyDocument(id = "p", title = "Паспорт РФ", category = DocumentCategories.PERSONAL, documentNumber = "4512123456", expiryDate = "2027-03-01"),
        FamilyDocument(id = "c", title = "ПТС", category = DocumentCategories.CAR, notes = "Лада"),
        FamilyDocument(id = "o", title = "ОСАГО", category = DocumentCategories.CAR, expiryDate = "2026-12-20"),
        FamilyDocument(id = "x", title = "Без категории", category = ""),
    )

    @Test
    fun `documents filter by category and query over title number notes`() {
        assertEquals(listOf("c", "o"), DocumentsViewModel.filter(docs, "", DocumentCategories.CAR).map { it.id }.sorted())
        assertEquals(listOf("p"), DocumentsViewModel.filter(docs, "4512", null).map { it.id })
        assertEquals(listOf("c"), DocumentsViewModel.filter(docs, "лада", null).map { it.id })
        assertEquals(listOf("p", "x"), DocumentsViewModel.filter(docs, "", DocumentCategories.PERSONAL).map { it.id }.sorted())
    }

    @Test
    fun `documents group in category order with expiring first`() {
        val groups = DocumentsViewModel.group(docs)
        assertEquals(listOf(DocumentCategories.PERSONAL, DocumentCategories.CAR), groups.map { it.first })
        assertEquals(listOf("o", "c"), groups[1].second.map { it.id })
    }

    @Test
    fun `expiry label and pretty number`() {
        assertEquals("истекает через 11 дней", DocumentsViewModel.expiryLabel(docs[2], today))
        assertEquals("до ${Dates.human("2027-03-01")}", DocumentsViewModel.expiryLabel(docs[0], today))
        assertNull(DocumentsViewModel.expiryLabel(docs[1], today))
        assertEquals("истёк ${Dates.human("2026-12-01")}", DocumentsViewModel.expiryLabel(FamilyDocument(expiryDate = "2026-12-01"), today))
        assertEquals("4512 1234 56", DocumentsViewModel.prettyNumber("4512123456"))
        assertEquals("4512 123456", DocumentsViewModel.prettyNumber("4512 123456"))
        assertEquals("AB1234", DocumentsViewModel.prettyNumber("AB1234"))
    }

    @Test
    fun `document pages limit and compression constants`() {
        assertEquals(1024, DocumentsViewModel.PAGE_MAX_SIDE)
        assertEquals(80, DocumentsViewModel.PAGE_QUALITY)
        assertTrue(DocumentsViewModel.MAX_PAGES in 4..10)
    }
}
