package app.duo.home.domain.usecase

import app.duo.home.core.util.Dates
import app.duo.home.data.model.MealType
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Recipe
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.random.Random

/**
 * Автоматическое меню «с сегодняшнего дня на N дней».
 *
 * - Прошедшие дни недели не трогаем: план начинается с [AutoMenuOptions.start] (обычно сегодня).
 * - Обед и ужин можно готовить сразу на 2–3 дня ([AutoMenuOptions.batchDays]): одно блюдо занимает
 *   несколько дней подряд, в первый день — «готовим», в остальные — «разогреть».
 * - Порции считаем с запасом: едоки × приёмы пищи × 1.3 (кто-то ест больше + лишний приём), минимум +1.
 */
data class AutoMenuOptions(
    val start: LocalDate,
    val days: Int = 3,
    val meals: Set<MealType> = setOf(MealType.LUNCH, MealType.DINNER),
    val people: Int = 2,
    /** На сколько дней готовим одно блюдо (1 — каждый день новое). */
    val batchDays: Int = 3,
    /** Перезаписывать уже заполненные ячейки. */
    val overwrite: Boolean = false,
)

object AutoMenuPlanner {
    const val MARGIN = 1.3

    /** Порции с запасом: `people` едоков на `mealsCovered` приёмов пищи. */
    fun portionsFor(people: Int, mealsCovered: Int): Int {
        val base = people.coerceAtLeast(1) * mealsCovered.coerceAtLeast(1)
        return maxOf(ceil(base * MARGIN).toInt(), base + 1)
    }

    private val lunchKinds = listOf("Суп", "Мясо", "Курица", "Рыба", "Паста", "Гарнир")
    private val dinnerKinds = listOf("Мясо", "Курица", "Рыба", "Паста", "Гарнир", "Суп")
    private val breakfastKinds = listOf("Каша", "Яйца", "Творог", "Выпечка")
    private val notMain = setOf("Десерт", "Напиток", "Закуска", "Заготовка")

    /** Кандидаты на приём пищи: сначала по тегу приёма, потом по типу блюда, потом всё, что не десерт/напиток. */
    fun candidates(recipes: List<Recipe>, meal: MealType): List<Recipe> {
        val main = recipes.filter { r -> r.tags.none { it in notMain } }
        val byMeal = main.filter { r -> r.tags.any { it.equals(meal.title, true) } }
        if (byMeal.size >= 3) return byMeal
        val kinds = when (meal) { MealType.BREAKFAST -> breakfastKinds; MealType.LUNCH -> lunchKinds; MealType.DINNER -> dinnerKinds }
        val byKind = main.filter { r -> r.tags.any { it in kinds } }
        return (byMeal + byKind).distinctBy { it.id }.ifEmpty { main.ifEmpty { recipes } }
    }

    /** Вес рецепта при случайном выборе. */
    fun weight(r: Recipe, meal: MealType, span: Int, today: LocalDate): Double {
        var w = 1.0
        if (r.favorite) w *= 3.0
        if (r.timesCooked > 0) w *= 1.5
        if (r.tags.any { it.equals(meal.title, true) }) w *= 1.5
        if (span > 1 && r.tags.contains("На 2-3 дня")) w *= 2.5
        if (span > 1 && r.tags.contains("Быстро") && !r.tags.contains("На 2-3 дня")) w *= 0.6
        if (span == 1 && meal != MealType.BREAKFAST && r.totalMinutes > 90) w *= 0.5
        if (meal == MealType.BREAKFAST && r.totalMinutes in 1..30) w *= 1.5
        r.lastCookedAt?.let { ts ->
            val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(Dates.epochMillisToLocalDate(ts), today)
            if (daysAgo in 0..6) w *= 0.4
        }
        return w
    }

    /**
     * Строит записи меню. Возвращает только новые/изменённые ячейки.
     * @param existing уже запланированное в диапазоне (для `overwrite = false`).
     */
    fun plan(
        recipes: List<Recipe>,
        options: AutoMenuOptions,
        existing: List<MenuPlanEntry> = emptyList(),
        setByUid: String = "",
        random: Random = Random.Default,
    ): List<MenuPlanEntry> {
        if (recipes.isEmpty() || options.days <= 0 || options.meals.isEmpty()) return emptyList()
        val dates = (0 until options.days.coerceIn(1, 31)).map { options.start.plusDays(it.toLong()) }
        val existingBy = existing.associateBy { it.id }
        // Уже использованные блюда (в т. ч. оставленные в ячейках) и блюда по дням — чтобы не повторяться.
        val used = linkedSetOf<String>()
        val byDate = mutableMapOf<String, MutableSet<String>>()
        if (!options.overwrite) existing.filter { it.recipeId.isNotBlank() }.forEach { e -> used += e.recipeId; byDate.getOrPut(e.date) { mutableSetOf() } += e.recipeId }
        val mains = recipes.filter { r -> r.tags.none { it in notMain } }.ifEmpty { recipes }
        val out = mutableListOf<MenuPlanEntry>()

        MealType.entries.filter { it in options.meals }.forEach { meal ->
            val pool = candidates(recipes, meal)
            if (pool.isEmpty()) return@forEach
            val maxSpan = if (meal == MealType.BREAKFAST) 1 else options.batchDays.coerceIn(1, 7)
            var i = 0
            while (i < dates.size) {
                val date = dates[i]
                val id = MenuPlanEntry.idFor(Dates.toIso(date), meal)
                if (!options.overwrite && existingBy[id] != null) { i++; continue }
                // Сколько дней подряд свободно под одно блюдо.
                var span = 1
                while (span < maxSpan && i + span < dates.size) {
                    val nextId = MenuPlanEntry.idFor(Dates.toIso(dates[i + span]), meal)
                    if (!options.overwrite && existingBy[nextId] != null) break
                    span++
                }
                val sameDays = (0 until span).flatMap { byDate[Dates.toIso(dates[i + it])].orEmpty() }.toSet()
                val recipe = pickFrom(pool, mains, recipes, used, sameDays, { weight(it, meal, span, options.start) }, random)
                used += recipe.id
                for (d in 0 until span) byDate.getOrPut(Dates.toIso(dates[i + d])) { mutableSetOf() } += recipe.id
                val portions = portionsFor(options.people, span)
                val cookIso = Dates.toIso(date)
                for (d in 0 until span) {
                    val day = dates[i + d]
                    val iso = Dates.toIso(day)
                    out += MenuPlanEntry(
                        id = MenuPlanEntry.idFor(iso, meal),
                        date = iso,
                        mealType = meal.id,
                        recipeId = recipe.id,
                        title = recipe.title,
                        portions = portions,
                        leftoverOf = cookIso,
                        note = if (d == 0) (if (span > 1) "Готовим на $span ${dayWord(span)} · $portions ${portionWord(portions)}" else "$portions ${portionWord(portions)}") else "Разогреть — готовили ${dayLabel(date)}",
                        setByUid = setByUid,
                    )
                }
                i += span
            }
        }
        return out.sortedWith(compareBy<MenuPlanEntry> { it.date }.thenBy { MealType.of(it.mealType).ordinal })
    }

    /**
     * Выбор без повторов: сначала подходящие и ещё не использованные, потом любые основные блюда без повторов,
     * потом подходящие с повтором — но никогда то же блюдо, что уже стоит в этот день (обед ≠ ужин).
     */
    fun pickFrom(
        pool: List<Recipe>, mains: List<Recipe>, all: List<Recipe>,
        used: Set<String>, sameDays: Set<String>,
        weight: (Recipe) -> Double, random: Random,
    ): Recipe {
        val tiers = listOf(
            pool.filter { it.id !in used && it.id !in sameDays },
            mains.filter { it.id !in used && it.id !in sameDays },
            pool.filter { it.id !in sameDays },
            all.filter { it.id !in sameDays },
            pool,
        )
        val tier = tiers.first { it.isNotEmpty() }
        return pickWeighted(tier, weight, random)
    }

    private fun <T> pickWeighted(items: List<T>, weight: (T) -> Double, random: Random): T {
        val weights = items.map { weight(it).coerceAtLeast(0.01) }
        var r = random.nextDouble() * weights.sum()
        items.forEachIndexed { idx, item ->
            r -= weights[idx]
            if (r <= 0) return item
        }
        return items.last()
    }

    private fun dayWord(n: Int) = when { n % 10 == 1 && n % 100 != 11 -> "день"; n % 10 in 2..4 && n % 100 !in 12..14 -> "дня"; else -> "дней" }
    private fun portionWord(n: Int) = when { n % 10 == 1 && n % 100 != 11 -> "порция"; n % 10 in 2..4 && n % 100 !in 12..14 -> "порции"; else -> "порций" }
    private fun dayLabel(d: LocalDate): String = when (d.dayOfWeek) {
        java.time.DayOfWeek.MONDAY -> "в понедельник"
        java.time.DayOfWeek.TUESDAY -> "во вторник"
        java.time.DayOfWeek.WEDNESDAY -> "в среду"
        java.time.DayOfWeek.THURSDAY -> "в четверг"
        java.time.DayOfWeek.FRIDAY -> "в пятницу"
        java.time.DayOfWeek.SATURDAY -> "в субботу"
        java.time.DayOfWeek.SUNDAY -> "в воскресенье"
    }
}
