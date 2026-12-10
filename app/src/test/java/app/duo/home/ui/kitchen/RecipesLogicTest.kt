package app.duo.home.ui.kitchen

import app.duo.home.data.model.Ingredient
import app.duo.home.data.model.IngredientParser
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.RecipeTags
import app.duo.home.data.model.formatQuantity
import app.duo.home.data.recipes.RecipeHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipesLogicTest {

    // ---------- ингредиенты ----------

    @Test
    fun `parses ingredient lines in common russian forms`() {
        assertEquals(Ingredient("Мука", 200.0, "г"), IngredientParser.parse("Мука — 200 г"))
        assertEquals(Ingredient("Муки", 200.0, "г"), IngredientParser.parse("200 г муки"))
        assertEquals(Ingredient("Яйца", 2.0, "шт"), IngredientParser.parse("Яйца 2 шт"))
        assertEquals(Ingredient("Соль", 0.0, "", "по вкусу"), IngredientParser.parse("Соль — по вкусу"))
        assertEquals(Ingredient("Соды", 0.5, "ч. л."), IngredientParser.parse("1/2 ч.л. соды"))
        assertEquals(Ingredient("Молока", 2.0, "стакан"), IngredientParser.parse("2 стакана молока"))
        assertEquals(Ingredient("Молоко", 1.5, "л"), IngredientParser.parse("Молоко 1,5 л"))
        assertEquals(Ingredient("Куриное филе", 500.0, "г", "без кожи"), IngredientParser.parse("Куриное филе (без кожи) 500 г"))
        assertEquals(Ingredient("Чеснока", 2.0, "зубчик"), IngredientParser.parse("2-3 зубчика чеснока"))
        assertEquals(Ingredient("Сахар", 2.0, "ст. л."), IngredientParser.parse("Сахар: 2 ст. л."))
        assertEquals(Ingredient("Перец чёрный молотый"), IngredientParser.parse("Перец чёрный молотый"))
        assertEquals(Ingredient("Масло подсолнечное", 0.0, "", "для жарки"), IngredientParser.parse("Масло подсолнечное для жарки"))
        assertEquals(Ingredient("Лук репчатый", 1.0, "шт"), IngredientParser.parse("Лук репчатый - 1 шт"))
        assertEquals(Ingredient("Flour", 2.0, "стакан"), IngredientParser.parse("2 cups flour"))
        assertEquals(Ingredient(), IngredientParser.parse("   "))
    }

    @Test
    fun `ingredient label and quantity formatting`() {
        assertEquals("Мука — 200 г", Ingredient("Мука", 200.0, "г").label)
        assertEquals("Соль (по вкусу)", Ingredient("Соль", note = "по вкусу").label)
        assertEquals("166,67 г", formatQuantity(166.666666, "г"))
        assertEquals("0,33", formatQuantity(0.33, ""))
    }

    @Test
    fun `timers are detected in step text but not in spoons or degrees`() {
        assertEquals(listOf(480), IngredientParser.timersIn("Варить 8 минут до состояния аль денте."))
        assertEquals(emptyList<Int>(), IngredientParser.timersIn("Духовку разогреть до 200 градусов."))
        assertEquals(listOf(5400), IngredientParser.timersIn("Тушить на 1,5 часа под крышкой"))
        assertEquals(listOf(600), IngredientParser.timersIn("варить 10-15 минут, затем добавить 2 ч. л. соли"))
        assertEquals(emptyList<Int>(), IngredientParser.timersIn("Влить 200 мл молока, отступить 5 см от края"))
        assertEquals(listOf(3600), IngredientParser.timersIn("Оставить на 1 час"))
        assertEquals(listOf(30), IngredientParser.timersIn("Взбивать 30 сек"))
    }

    @Test
    fun `timer and time labels`() {
        assertEquals("10 мин", RecipesViewModel.timerLabel(600))
        assertEquals("1 ч 30 мин", RecipesViewModel.timerLabel(5400))
        assertEquals("45 сек", RecipesViewModel.timerLabel(45))
        assertEquals("9:05", RecipesViewModel.clock(545))
        assertEquals("", RecipesViewModel.timeLabel(0))
        assertEquals("2 ч", RecipesViewModel.timeLabel(120))
        assertEquals("1 ч 10 мин", RecipesViewModel.timeLabel(70))
    }

    // ---------- сопоставление продуктов ----------

    @Test
    fun `same product matching`() {
        assertTrue(RecipesViewModel.sameProduct("Сыр пармезан", "Пармезан"))
        assertTrue(RecipesViewModel.sameProduct("Яйца куриные", "Яйца"))
        assertTrue(RecipesViewModel.sameProduct("Картошка", "Картофель"))
        assertTrue(RecipesViewModel.sameProduct("Куриные бёдра", "Бёдра куриные"))
        assertFalse(RecipesViewModel.sameProduct("Масло сливочное", "Масло подсолнечное"))
        assertFalse(RecipesViewModel.sameProduct("Лук репчатый", "Лук красный"))
        assertFalse(RecipesViewModel.sameProduct("Яйца куриные", "Куриное филе"))
        assertFalse(RecipesViewModel.sameProduct("", "Соль"))
    }

    @Test
    fun `missing ingredients exclude pantry shopping and taste items and merge duplicates`() {
        val r1 = Recipe(id = "1", portions = 2, ingredients = listOf(Ingredient("Мука", 200.0, "г"), Ingredient("Яйца", 2.0, "шт"), Ingredient("Соль", note = "по вкусу"), Ingredient("Молоко", 500.0, "мл")))
        val r2 = Recipe(id = "2", portions = 2, ingredients = listOf(Ingredient("Мука пшеничная", 100.0, "г"), Ingredient("Сахар", 50.0, "г")))
        val pantry = listOf(PantryItem(id = "p", name = "Яйца куриные"))
        val missing = RecipesViewModel.missingFor(listOf(r1 to 2, r2 to 2), pantry, listOf("Молоко"))
        assertEquals(listOf("Мука", "Сахар"), missing.map { it.name })
        assertEquals(300.0, missing.first().qty, 0.001)
        // пересчёт на 4 порции
        val scaled = RecipesViewModel.missingFor(listOf(r1 to 4), emptyList(), emptyList())
        assertEquals(400.0, scaled.first { it.name == "Мука" }.qty, 0.001)
        assertEquals(4.0, scaled.first { it.name == "Яйца" }.qty, 0.001)
    }

    @Test
    fun `cards from pantry filter rank by soon usage and shopping unit conversion`() {
        val a = Recipe(id = "a", title = "Омлет", ingredients = listOf(Ingredient("Яйца", 4.0, "шт"), Ingredient("Молоко", 100.0, "мл")))
        val b = Recipe(id = "b", title = "Салат", ingredients = listOf(Ingredient("Помидоры", 2.0, "шт"), Ingredient("Огурцы", 1.0, "шт"), Ingredient("Сыр фета", 150.0, "г")))
        val pantry = listOf(PantryItem(id = "1", name = "Яйца куриные"), PantryItem(id = "2", name = "Помидоры"), PantryItem(id = "3", name = "Огурцы"))
        val soon = listOf(pantry[0])
        val cards = RecipesViewModel.cards(listOf(a, b), "", RecipeFilter.FromPantry, pantry, soon)
        assertEquals(listOf("Омлет", "Салат"), cards.map { it.recipe.title })
        assertEquals(1, cards[0].usesSoon)
        assertEquals(2, cards[1].inPantry)
        assertEquals(listOf("Салат"), RecipesViewModel.cards(listOf(a, b), "фета", RecipeFilter.All, pantry, soon).map { it.recipe.title })
        assertEquals("шт", RecipesViewModel.shoppingUnit("ст. л."))
        assertEquals("г", RecipesViewModel.shoppingUnit("г"))
        assertEquals("🍳", RecipeTags.emojiFor(emptyList(), "Омлет с сыром"))
        assertEquals("🍲", RecipeTags.emojiFor(listOf("Суп"), "Что-то"))
    }

    // ---------- импорт ----------

    @Test
    fun `parses schema org recipe from json-ld`() {
        val html = """
            <html><head><title>x</title>
            <script type="application/ld+json">
            {"@context":"https://schema.org","@type":"Recipe","name":"Борщ классический","image":["https://img.example/1.jpg"],
             "description":"Самый <b>вкусный</b> борщ","recipeYield":"6 порций","totalTime":"PT1H30M","recipeCategory":"Супы",
             "recipeIngredient":["Свёкла — 2 шт","Капуста 300 г","Соль по вкусу"],
             "recipeInstructions":[{"@type":"HowToStep","text":"Сварить бульон 40 минут."},{"@type":"HowToSection","itemListElement":[{"@type":"HowToStep","text":"Добавить овощи."}]}]}
            </script></head><body></body></html>
        """.trimIndent()
        val r = RecipeHtmlParser.parse(html, "https://example.com/borsch")
        assertNotNull(r)
        r!!
        assertEquals("Борщ классический", r.title)
        assertEquals("Самый вкусный борщ", r.description)
        assertEquals("https://img.example/1.jpg", r.photoUrl)
        assertEquals(6, r.portions)
        assertEquals(90, r.totalMinutes)
        assertEquals(listOf("Свёкла", "Капуста", "Соль"), r.ingredients.map { it.name })
        assertEquals(Ingredient("Свёкла", 2.0, "шт"), r.ingredients[0])
        assertEquals(listOf("Сварить бульон 40 минут.", "Добавить овощи."), r.steps)
        assertEquals(listOf("Суп"), r.tags)
        assertEquals("https://example.com/borsch", r.sourceUrl)
    }

    @Test
    fun `finds recipe inside graph and string instructions`() {
        val html = """
            <html><head><script type="application/ld+json">
            {"@context":"https://schema.org","@graph":[{"@type":"WebPage","name":"page"},{"@type":["Recipe","Thing"],"name":"Сырники",
             "recipeIngredient":"Творог 400 г\nЯйцо 1 шт","recipeInstructions":"1. Смешать всё. 2. Жарить 3 минуты.","prepTime":"PT10M","cookTime":"PT15M","recipeYield":4}]}
            </script></head></html>
        """.trimIndent()
        val r = RecipeHtmlParser.parse(html, "https://e.com")
        assertNotNull(r)
        assertEquals("Сырники", r!!.title)
        assertEquals(2, r.ingredients.size)
        assertEquals(2, r.steps.size)
        assertEquals(25, r.totalMinutes)
        assertEquals(4, r.portions)
    }

    @Test
    fun `falls back to microdata and returns null without recipe`() {
        val html = """
            <html><head><meta property="og:image" content="https://e.com/p.jpg"></head><body>
            <div itemscope itemtype="https://schema.org/Recipe"><h1 itemprop="name">Омлет</h1>
            <li itemprop="recipeIngredient">Яйца 3 шт</li><li itemprop="recipeIngredient">Молоко 50 мл</li>
            <div itemprop="recipeInstructions"><p>Взбить.</p><p>Жарить 5 минут.</p></div><span itemprop="recipeYield">2</span></div></body></html>
        """.trimIndent()
        val r = RecipeHtmlParser.parse(html, "https://e.com/omlet")
        assertNotNull(r)
        assertEquals("Омлет", r!!.title)
        assertEquals(2, r.ingredients.size)
        assertEquals(listOf("Взбить.", "Жарить 5 минут."), r.steps)
        assertEquals("https://e.com/p.jpg", r.photoUrl)
        assertNull(RecipeHtmlParser.parse("<html><body><p>Просто статья</p></body></html>", "https://e.com"))
        assertEquals(90, RecipeHtmlParser.duration("PT1H30M"))
        assertEquals(20, RecipeHtmlParser.duration("P0DT0H20M"))
        assertNull(RecipeHtmlParser.duration("garbage"))
    }
}
