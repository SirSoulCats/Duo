package app.duo.home.ui.kitchen

import app.duo.home.data.model.Ingredient
import app.duo.home.data.model.IngredientParser
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.MealType
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.RecipeCatalog
import app.duo.home.data.model.RecipeTags
import app.duo.home.data.model.formatQuantity
import app.duo.home.data.recipes.RecipeHtmlParser
import app.duo.home.domain.usecase.AutoMenuOptions
import app.duo.home.domain.usecase.AutoMenuPlanner
import java.time.LocalDate
import kotlin.random.Random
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

    // ---------- каталог ----------

    @Test
    fun `catalog has 12 sections with at least 10 complete recipes each`() {
        assertEquals(12, RecipeCatalog.sections.size)
        RecipeCatalog.sections.forEach { sec ->
            assertTrue("${sec.title}: ${sec.recipes.size}", sec.recipes.size >= 10)
            sec.recipes.forEach { c ->
                val r = c.recipe
                assertTrue(r.title, r.ingredients.size >= 3)
                assertTrue(r.title, r.steps.size >= 2)
                assertTrue(r.title, r.portions in 1..12 && r.totalMinutes > 0)
                assertTrue(r.title, r.tags.isNotEmpty())
                assertTrue(r.title, r.sourceUrl.startsWith(RecipeCatalog.SOURCE_PREFIX))
            }
        }
        assertEquals(RecipeCatalog.all.size, RecipeCatalog.all.map { it.id }.distinct().size)
        assertEquals(RecipeCatalog.all.size, RecipeCatalog.all.map { it.recipe.title.lowercase() }.distinct().size)
        assertTrue(RecipeCatalog.all.size >= 280)
        // 0.8.1: фильтр по кухням мира покрывает хотя бы 8 кухонь
        assertTrue(RecipeCatalog.all.mapNotNull { RecipeTags.cuisineOf(it.recipe.tags) }.distinct().size >= 8)
        // Картинки лежат в assets и указаны через file:///android_asset
        val withPhoto = RecipeCatalog.all.filter { it.hasPhoto }
        assertTrue(withPhoto.isNotEmpty())
        assertTrue(withPhoto.all { it.recipe.photoUrl == "file:///android_asset/recipes/${it.id}.webp" })
        // Все теги каталога — из стандартного набора (иначе фильтры меню их не покажут)
        val unknown = RecipeCatalog.all.flatMap { it.recipe.tags }.filter { it !in RecipeTags.BASE }.distinct()
        assertTrue("unknown tags: $unknown", unknown.isEmpty())
    }

    @Test
    fun `catalog detects already added by source or title`() {
        val syrniki = RecipeCatalog.all.first { it.recipe.title == "Сырники" }
        val borsch = RecipeCatalog.all.first { it.recipe.title == "Борщ" }
        val added = RecipeCatalog.alreadyAdded(listOf(Recipe(id = "1", title = "сырники"), Recipe(id = "2", title = "Другое", sourceUrl = borsch.recipe.sourceUrl)))
        assertEquals(setOf(syrniki.id, borsch.id), added)
        assertEquals(borsch.id, RecipeCatalog.idOf(borsch.recipe))
        assertNull(RecipeCatalog.idOf(Recipe(sourceUrl = "https://e.com")))
    }

    @Test
    fun `base tags are unique and grouped`() {
        assertEquals(RecipeTags.BASE.size, RecipeTags.BASE.distinct().size)
        assertTrue(RecipeTags.BASE.size >= 45)
        assertTrue(RecipeTags.GROUPS.flatMap { it.second }.toSet() == RecipeTags.BASE.toSet())
        assertTrue(RecipeTags.MENU_FILTERS.all { it in RecipeTags.BASE })
        assertEquals("🍲", RecipeTags.emojiFor(emptyList(), "Щи из свежей капусты"))
        assertEquals("🥦", RecipeTags.emojiFor(emptyList(), "Овощи на гриле"))
    }

    // ---------- автоменю ----------

    private fun r(id: String, title: String, vararg tags: String, portions: Int = 4, minutes: Int = 40, fav: Boolean = false) =
        Recipe(id = id, title = title, tags = tags.toList(), portions = portions, totalMinutes = minutes, favorite = fav, ingredients = listOf(Ingredient("Картошка", 1.0, "кг")))

    private val pool = listOf(
        r("b1", "Сырники", "Завтрак", "Творог", minutes = 25), r("b2", "Овсянка", "Завтрак", "Каша", minutes = 15), r("b3", "Омлет", "Завтрак", "Яйца", minutes = 15),
        r("l1", "Борщ", "Обед", "Суп", "На 2-3 дня", portions = 6), r("l2", "Харчо", "Обед", "Суп", "На 2-3 дня", portions = 6), r("l3", "Солянка", "Обед", "Суп", portions = 6),
        r("d1", "Котлеты", "Ужин", "Мясо", "На 2-3 дня"), r("d2", "Плов", "Ужин", "Мясо", "На 2-3 дня"), r("d3", "Паста", "Ужин", "Паста", "Быстро", minutes = 30), r("d4", "Курица в духовке", "Ужин", "Курица"),
        r("x1", "Медовик", "Десерт"), r("x2", "Компот", "Напиток"),
    )

    @Test
    fun `portions have margin for bigger eater and spare meal`() {
        assertEquals(3, AutoMenuPlanner.portionsFor(2, 1))
        assertEquals(6, AutoMenuPlanner.portionsFor(2, 2))
        assertEquals(8, AutoMenuPlanner.portionsFor(2, 3))
        assertEquals(2, AutoMenuPlanner.portionsFor(1, 1))
    }

    @Test
    fun `auto plan starts today, batches lunch and dinner, keeps breakfasts fresh`() {
        val wed = LocalDate.of(2026, 12, 9) // среда
        val opts = AutoMenuOptions(start = wed, days = 3, meals = setOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), people = 2, batchDays = 3)
        val plan = AutoMenuPlanner.plan(pool, opts, random = Random(1))
        assertEquals(9, plan.size)
        assertTrue(plan.all { it.date >= "2026-12-09" && it.date <= "2026-12-11" })
        assertTrue(plan.none { it.date < "2026-12-09" })
        // Десерты и напитки в основное меню не попадают
        assertTrue(plan.none { it.recipeId.startsWith("x") })
        // Завтраки: три разных, без остатков
        val breakfasts = plan.filter { it.mealType == "breakfast" }
        assertEquals(3, breakfasts.map { it.recipeId }.distinct().size)
        assertTrue(breakfasts.none { it.isLeftover })
        assertEquals(3, breakfasts.first().portions)
        // Обед: одно блюдо на 3 дня, 8 порций, остальные дни — разогреть
        val lunches = plan.filter { it.mealType == "lunch" }.sortedBy { it.date }
        assertEquals(1, lunches.map { it.recipeId }.distinct().size)
        assertFalse(lunches[0].isLeftover)
        assertTrue(lunches[1].isLeftover && lunches[2].isLeftover)
        assertEquals("2026-12-09", lunches[2].leftoverOf)
        assertTrue(lunches.all { it.portions == 8 })
        assertTrue(lunches[0].note.contains("на 3 дня"))
        assertTrue(lunches[1].note.contains("Разогреть"))
        // Обед и ужин — разные блюда
        val dinner = plan.first { it.mealType == "dinner" }
        assertTrue(dinner.recipeId != lunches[0].recipeId)
        assertTrue(dinner.recipeId.startsWith("d") || dinner.recipeId.startsWith("l"))
    }

    @Test
    fun `auto plan respects existing cells unless overwrite and splits batches around them`() {
        val start = LocalDate.of(2026, 12, 9)
        val existing = listOf(MenuPlanEntry(id = "2026-12-10_dinner", date = "2026-12-10", mealType = "dinner", title = "У мамы"))
        val opts = AutoMenuOptions(start = start, days = 4, meals = setOf(MealType.DINNER), people = 2, batchDays = 3)
        val plan = AutoMenuPlanner.plan(pool, opts, existing, random = Random(7))
        assertTrue(plan.none { it.id == "2026-12-10_dinner" })
        // 9-е — одиночное (10-е занято), 11–12 — пачка на 2 дня
        val d9 = plan.first { it.date == "2026-12-09" }
        assertEquals(3, d9.portions)
        assertFalse(d9.isLeftover)
        val d11 = plan.first { it.date == "2026-12-11" }
        val d12 = plan.first { it.date == "2026-12-12" }
        assertEquals(d11.recipeId, d12.recipeId)
        assertEquals(6, d11.portions)
        assertTrue(d12.isLeftover)
        val over = AutoMenuPlanner.plan(pool, opts.copy(overwrite = true), existing, random = Random(7))
        assertEquals(4, over.size)
        assertTrue(over.any { it.id == "2026-12-10_dinner" })
    }

    @Test
    fun `auto plan without batching picks a new dish every day and avoids repeats`() {
        val opts = AutoMenuOptions(start = LocalDate.of(2026, 12, 9), days = 4, meals = setOf(MealType.DINNER), people = 2, batchDays = 1)
        val plan = AutoMenuPlanner.plan(pool, opts, random = Random(3))
        assertEquals(4, plan.size)
        assertEquals(4, plan.map { it.recipeId }.distinct().size)
        assertTrue(plan.none { it.isLeftover })
        assertTrue(plan.all { it.portions == 3 })
        assertTrue(AutoMenuPlanner.plan(emptyList(), opts).isEmpty())
        assertTrue(AutoMenuPlanner.plan(pool, opts.copy(meals = emptySet())).isEmpty())
    }

    @Test
    fun `lunch and dinner never get the same dish even with a tiny library`() {
        val tiny = listOf(r("a", "Курица", "Ужин", "Курица"), r("b", "Гречка", "Гарнир"))
        repeat(20) { seed ->
            val plan = AutoMenuPlanner.plan(tiny, AutoMenuOptions(start = LocalDate.of(2026, 12, 14), days = 2, meals = setOf(MealType.LUNCH, MealType.DINNER), batchDays = 1), random = Random(seed))
            assertEquals(4, plan.size)
            plan.groupBy { it.date }.values.forEach { day -> assertEquals(2, day.map { it.recipeId }.distinct().size) }
        }
        // Блюда, уже стоящие в ячейках, тоже считаются занятыми в этот день
        val existing = listOf(MenuPlanEntry(id = "2026-12-14_lunch", date = "2026-12-14", mealType = "lunch", recipeId = "a", title = "Курица"))
        repeat(10) { seed ->
            val plan = AutoMenuPlanner.plan(tiny, AutoMenuOptions(start = LocalDate.of(2026, 12, 14), days = 1, meals = setOf(MealType.LUNCH, MealType.DINNER), batchDays = 1), existing, random = Random(seed))
            assertEquals(listOf("b"), plan.map { it.recipeId })
        }
        // Пачка на 3 дня: обед и ужин — разные блюда на всех трёх днях
        val plan3 = AutoMenuPlanner.plan(tiny, AutoMenuOptions(start = LocalDate.of(2026, 12, 14), days = 3, meals = setOf(MealType.LUNCH, MealType.DINNER), batchDays = 3), random = Random(2))
        assertEquals(2, plan3.map { it.recipeId }.distinct().size)
        plan3.groupBy { it.date }.values.forEach { day -> assertEquals(2, day.map { it.recipeId }.distinct().size) }
    }

    @Test
    fun `favorites are weighted higher and candidates fall back by kind`() {
        val fav = r("f", "Любимое", "Ужин", fav = true)
        assertTrue(AutoMenuPlanner.weight(fav, MealType.DINNER, 1, LocalDate.now()) > AutoMenuPlanner.weight(r("n", "Обычное", "Ужин"), MealType.DINNER, 1, LocalDate.now()))
        // Без тегов приёма пищи — по типу блюда
        val onlyKinds = listOf(r("1", "Суп", "Суп"), r("2", "Мясо", "Мясо"), r("3", "Торт", "Десерт"))
        assertEquals(listOf("1", "2"), AutoMenuPlanner.candidates(onlyKinds, MealType.LUNCH).map { it.id })
        assertEquals(listOf("1", "2"), AutoMenuPlanner.candidates(onlyKinds, MealType.DINNER).map { it.id }.sorted())
    }

    @Test
    fun `week shopping counts cooked cells with planned portions and skips leftovers`() {
        val borsch = r("l1", "Борщ", "Обед", "Суп", portions = 4)
        val entries = listOf(
            MenuPlanEntry(id = "a", date = "2026-12-08", mealType = "lunch", recipeId = "l1", portions = 8, leftoverOf = "2026-12-08"), // вчера — не считаем
            MenuPlanEntry(id = "b", date = "2026-12-09", mealType = "lunch", recipeId = "l1", portions = 8, leftoverOf = "2026-12-09"),
            MenuPlanEntry(id = "c", date = "2026-12-10", mealType = "lunch", recipeId = "l1", portions = 8, leftoverOf = "2026-12-09"), // разогрев
            MenuPlanEntry(id = "d", date = "2026-12-11", mealType = "dinner", recipeId = "l1"), // вручную, порции рецепта
            MenuPlanEntry(id = "e", date = "2026-12-11", mealType = "breakfast", title = "Кафе"),
        )
        val pairs = RecipesViewModel.plannedPairs(entries, listOf(borsch), "2026-12-09")
        assertEquals(listOf(8, 4), pairs.map { it.second })
        val missing = RecipesViewModel.missingFor(pairs, emptyList(), emptyList())
        assertEquals(1, missing.size)
        assertEquals(3.0, missing.first().qty, 0.001) // 1 кг × 8/4 + 1 кг × 4/4
    }

    // ---------- russianfood.com и сайты без разметки ----------

    private val russianFoodHtml = """
        <html><head><meta charset="windows-1251"><title>Рецепт: Борщ украинский на RussianFood.com</title>
        <meta property="og:title" content="Рецепт: Борщ украинский на RussianFood.com">
        <meta property="og:image" content="https://www.russianfood.com/dycontent/images_upl/22/big_21696.jpg">
        <meta name="description" content="Настоящий украинский борщ со свёклой и салом."></head><body>
        <div class="title"><h1>Борщ украинский</h1></div>
        <div class="recipe_time"><b>90</b> мин</div>
        <table class="ingr"><tr class="ingr_title"><th>Продукты (на 6 порций)</th></tr>
        <tr class="ingr_tr_0"><td><span>Говядина - 500 г</span></td></tr>
        <tr class="ingr_tr_1"><td><span>Свекла - 2 шт.</span></td></tr>
        <tr class="ingr_tr_0"><td><span>Капуста белокочанная - 300 г</span></td></tr>
        <tr class="ingr_tr_1"><td><span>Вода - 2,5 л</span></td></tr>
        <tr class="ingr_tr_0"><td><span>Соль - по вкусу</span></td></tr></table>
        <h2>Пошаговый фото рецепт</h2>
        <div class="step_n"><div class="step_img"><img src="/x1.jpg"></div><p>Мясо залить водой и варить 1 час, снимая пену.</p></div>
        <div class="step_n"><div class="step_img"><img src="/x2.jpg"></div><p>Свёклу натереть и потушить 10 минут.</p></div>
        <div class="step_n"><p>Добавить капусту и варить ещё 15 минут. Посолить.</p></div>
        <p>Запомнить и поделиться рецептом с друзьями:</p>
        </body></html>
    """.trimIndent()

    @Test
    fun `parses russianfood page without schema markup`() {
        val r = RecipeHtmlParser.parse(russianFoodHtml, "https://www.russianfood.com/recipes/recipe.php?rid=120211")
        assertNotNull(r)
        r!!
        assertEquals("Борщ украинский", r.title)
        assertEquals(5, r.ingredients.size)
        assertEquals(Ingredient("Говядина", 500.0, "г"), r.ingredients[0])
        assertEquals(Ingredient("Вода", 2.5, "л"), r.ingredients[3])
        assertEquals("по вкусу", r.ingredients[4].note)
        assertEquals(3, r.steps.size)
        assertTrue(r.steps[0].startsWith("Мясо залить"))
        assertEquals(6, r.portions)
        assertEquals(90, r.totalMinutes)
        assertEquals("https://www.russianfood.com/dycontent/images_upl/22/big_21696.jpg", r.photoUrl)
        assertTrue(r.tags.contains("Суп"))
        assertTrue(r.description.startsWith("Настоящий"))
    }

    @Test
    fun `heuristic parser handles generic page with headings and lists`() {
        val html = """
            <html><head><meta property="og:image" content="https://e.com/p.jpg"></head><body>
            <h1>Сырники из творога</h1><p>Рассчитано на 2 порции, 25 минут.</p>
            <h2>Ингредиенты</h2><ul><li>Творог — 400 г</li><li>Яйцо — 1 шт</li><li>Мука — 3 ст. л.</li></ul>
            <h2>Приготовление</h2><ol><li>Творог размять с яйцом и сахаром, добавить муку.</li><li>Сформировать сырники и обжарить по 3 минуты с каждой стороны.</li></ol>
            <h2>Похожие рецепты</h2><ul><li>Оладьи</li></ul>
            </body></html>
        """.trimIndent()
        val r = RecipeHtmlParser.parse(html, "https://e.com/syrniki")
        assertNotNull(r)
        r!!
        assertEquals("Сырники из творога", r.title)
        assertEquals(listOf("Творог", "Яйцо", "Мука"), r.ingredients.map { it.name })
        assertEquals(2, r.steps.size)
        assertEquals(2, r.portions)
        assertEquals(25, r.totalMinutes)
        assertTrue(r.tags.contains("Завтрак"))
        assertEquals(listOf("Суп", "Обед"), RecipeHtmlParser.tagsFromTitle("Борщ с фасолью"))
        assertNull(RecipeHtmlParser.parse("<html><body><h1>Новости</h1><p>Текст без рецепта.</p></body></html>", "https://e.com"))
    }
}
