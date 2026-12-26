package app.duo.home.ui.kitchen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.nothing.DuoGlyphManager
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Ingredient
import app.duo.home.data.model.IngredientParser
import app.duo.home.data.model.MealType
import app.duo.home.data.model.Member
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.RecipeCatalog
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.recipes.RecipeImporter
import app.duo.home.domain.repository.RecipeRepository
import app.duo.home.domain.usecase.AutoMenuOptions
import app.duo.home.domain.usecase.AutoMenuPlanner
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.DuoNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import app.duo.home.data.model.RecipeTags
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/** Фильтр списка рецептов. */
sealed interface RecipeFilter {
    data object All : RecipeFilter
    data object Favorites : RecipeFilter
    /** «Из холодильника»: сортировка по доле ингредиентов, которые уже есть. */
    data object FromPantry : RecipeFilter
    data class Tag(val tag: String) : RecipeFilter
    /** Кухня мира из RecipeTags.CUISINE_FILTERS. */
    data class Cuisine(val name: String) : RecipeFilter
}

/** Рецепт с подсчётом того, что уже есть дома. */
data class RecipeCard(
    val recipe: Recipe,
    /** Сколько ингредиентов нашлось в холодильнике. */
    val inPantry: Int,
    /** Сколько ингредиентов «съешь скоро» использует рецепт. */
    val usesSoon: Int,
)

/** Ингредиент с пересчётом на порции и отметками «есть дома / уже в списке». */
data class IngredientLine(
    val ingredient: Ingredient,
    val scaledQty: Double,
    val inPantry: PantryItem?,
    val inShopping: Boolean,
)

/** Таймер в режиме готовки. */
data class CookTimer(val label: String, val totalSec: Int, val remainingSec: Int, val running: Boolean) {
    val done: Boolean get() = remainingSec <= 0
}

data class MenuDay(val date: LocalDate, val entries: Map<MealType, MenuPlanEntry>)

data class RecipesUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val recipes: List<Recipe> = emptyList(),
    val query: String = "",
    val filter: RecipeFilter = RecipeFilter.All,
    val cards: List<RecipeCard> = emptyList(),
    val availableTags: List<String> = emptyList(),
    /** Кухни мира, которые есть в книге (в порядке RecipeTags.CUISINE_FILTERS). */
    val availableCuisines: List<String> = emptyList(),
    /** «🎲 Удиви меня»: случайный рецепт в модалке. */
    val surprise: Recipe? = null,
    /** «🗑 Очистить меню»: выбор «день / вся неделя». */
    val confirmClearMenu: Boolean = false,
    // --- карточка рецепта ---
    val open: Recipe? = null,
    val openPortions: Int = 2,
    val openLines: List<IngredientLine> = emptyList(),
    // --- редактор ---
    val editing: Recipe? = null,
    val importUrl: String? = null,
    val importing: Boolean = false,
    // --- каталог ---
    val catalogOpen: Boolean = false,
    /** id рецептов каталога, которые уже есть в книге семьи. */
    val catalogAdded: Set<String> = emptySet(),
    val catalogAdding: Boolean = false,
    // --- готовка ---
    val cooking: Recipe? = null,
    val cookStep: Int = 0,
    val timer: CookTimer? = null,
    val cookFinished: Boolean = false,
    // --- меню ---
    val weekStart: LocalDate = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
    val week: List<MenuDay> = emptyList(),
    val pickFor: Pair<LocalDate, MealType>? = null,
    val weekMissing: Int = 0,
    val autoMenuOpen: Boolean = false,
    val autoPlanning: Boolean = false,
    val message: String? = null,
    /** Undo-снекбар экрана кухни: удаление рецепта / очистка меню. */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
) {
    val isCurrentWeek: Boolean get() = weekStart == LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class RecipesViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val recipes: RecipeRepository,
    private val shopping: ShoppingRepository,
    private val importer: RecipeImporter,
    private val haptics: DuoHaptics,
    private val notifier: DuoNotifier,
) : ViewModel() {

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val ui = MutableStateFlow(RecipesUiState())
    private val all = perFamily(emptyList<Recipe>()) { recipes.observeRecipes(it) }
    private val pantry = perFamily(emptyList<PantryItem>()) { shopping.observePantry(it) }
    private val shoppingItems = perFamily(emptyList<ShoppingItem>()) { shopping.observeItems(it) }
    private val weekStart = MutableStateFlow(RecipesUiState().weekStart)
    private val menu: Flow<List<MenuPlanEntry>> = combine(me, weekStart) { m, ws -> m to ws }.flatMapLatest { (m, ws) ->
        if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else recipes.observeMenu(m!!.familyId, Dates.toIso(ws), Dates.toIso(ws.plusDays(6)))
    }

    /**
     * Поиск и фильтр по книге (300+ рецептов: название + теги + ингредиенты) — в фоне на Dispatchers.Default
     * и с debounce 150 мс по строке запроса, чтобы ввод не тормозил главный поток.
     */
    private val cardsFlow: Flow<List<RecipeCard>> = combine(
        all,
        ui.map { it.query }.distinctUntilChanged().debounce(150L),
        ui.map { it.filter }.distinctUntilChanged(),
        pantry,
    ) { list, query, filter, pan ->
        val today = LocalDate.now()
        val soon = pan.filter { p -> p.expiresOn?.let { !it.isAfter(today.plusDays(3)) } == true }
        cards(list, query, filter, pan, soon)
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<RecipesUiState> = combine(
        combine(me, all) { m, list -> m to list },
        combine(pantry, cardsFlow) { pan, cards -> pan to cards },
        shoppingItems, menu, ui,
    ) { (m, list), (pan, cards), shop, menuEntries, u ->
        val today = LocalDate.now()
        val openRecipe = u.open?.let { o -> list.firstOrNull { it.id == o.id } ?: o }
        val week = (0..6).map { d ->
            val date = u.weekStart.plusDays(d.toLong())
            val iso = Dates.toIso(date)
            MenuDay(date, menuEntries.filter { it.date == iso }.associateBy { MealType.of(it.mealType) })
        }
        val todayIso = Dates.toIso(today)
        val planned = plannedPairs(menuEntries, list, todayIso)
        u.copy(
            loading = m == null,
            me = m,
            recipes = list,
            cards = cards,
            availableTags = list.flatMap { it.tags }.filter { RecipeTags.cuisineOf(listOf(it)) == null }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(12),
            availableCuisines = RecipeTags.CUISINE_FILTERS.map { it.first }.filter { c -> list.any { r -> RecipeTags.cuisineOf(r.tags) == c } },
            open = openRecipe,
            openLines = openRecipe?.let { lines(it, u.openPortions, pan, shop) }.orEmpty(),
            week = week,
            catalogAdded = if (u.catalogOpen) RecipeCatalog.alreadyAdded(list) else u.catalogAdded,
            weekMissing = missingFor(planned, pan, shop.filter { !it.checked }.map { it.name }).size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipesUiState())

    private val familyId: String? get() = me.value?.familyId?.takeIf { it.isNotBlank() }

    fun consumeMessage() = ui.update { it.copy(message = null) }
    fun setQuery(q: String) = ui.update { it.copy(query = q.take(60)) }
    fun setFilter(f: RecipeFilter) = ui.update { it.copy(filter = if (it.filter == f) RecipeFilter.All else f) }

    // ---------------------------------------------------------------- 🎲 Удиви меня

    /** Случайный рецепт из книги (любимые — чаще, текущий — не повторяем). */
    fun surprise() {
        val list = state.value.recipes
        if (list.isEmpty()) { ui.update { it.copy(message = "Сначала добавьте рецепты — например, из каталога") }; return }
        val current = state.value.surprise?.id
        val pool = list.filter { it.id != current }.ifEmpty { list }
        val weighted = pool.flatMap { r -> List(if (r.favorite) 3 else 1) { r } }
        haptics.tap()
        ui.update { it.copy(surprise = weighted.random()) }
    }

    fun closeSurprise() = ui.update { it.copy(surprise = null) }

    /** «📅 В меню»: на сегодняшний ужин, если он свободен, иначе — на ближайший свободный ужин недели. */
    fun addToMenu(r: Recipe) {
        val today = LocalDate.now()
        val week = state.value.week
        val slot = (0..6).map { today.plusDays(it.toLong()) }.firstOrNull { d -> week.firstOrNull { it.date == d }?.entries?.get(MealType.DINNER) == null } ?: today
        setMenu(slot, MealType.DINNER, r)
        ui.update { it.copy(message = "«${r.title}» — ужин ${if (slot == today) "сегодня" else Dates.human(Dates.toIso(slot))}") }
    }

    fun surpriseToMenu() {
        val r = state.value.surprise ?: return
        addToMenu(r)
        ui.update { it.copy(surprise = null) }
    }

    /** «🛒 Ингредиенты в Закупки»: недостающее одним WriteBatch. */
    fun surpriseToShopping() {
        val r = state.value.surprise ?: return
        addMissingToShopping(r, r.portions)
        ui.update { it.copy(surprise = null) }
    }

    /** Открыть карточку рецепта из модалки. */
    fun openSurprise() {
        val r = state.value.surprise ?: return
        ui.update { it.copy(surprise = null) }
        open(r)
    }

    // ---------------------------------------------------------------- 🗑 Очистить меню

    fun askClearMenu() = ui.update { it.copy(confirmClearMenu = true) }
    fun dismissClearMenu() = ui.update { it.copy(confirmClearMenu = false) }

    /** Очистить день (или всю неделю при [date] == null) — одним WriteBatch. */
    fun clearMenuRange(date: LocalDate?) {
        val fid = familyId ?: return
        val cleared = state.value.week.filter { date == null || it.date == date }.flatMap { d -> d.entries.values }
        val ids = cleared.map { it.id }
        ui.update { it.copy(confirmClearMenu = false) }
        if (ids.isEmpty()) { ui.update { it.copy(message = "Здесь и так пусто") }; return }
        viewModelScope.launch {
            recipes.clearMenuMany(fid, ids).fold(
                onSuccess = { n ->
                    haptics.success()
                    val text = if (date == null) {
                        "Меню недели очищено · $n"
                    } else {
                        "Меню на ${Dates.human(Dates.toIso(date))} очищено"
                    }
                    ui.update { it.copy(undoMessage = text, undoAction = { restoreMenuEntries(cleared) }) }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    private fun restoreMenuEntries(entries: List<MenuPlanEntry>) {
        val fid = familyId ?: return
        viewModelScope.launch { recipes.setMenuAll(fid, entries) }
    }

    // ---------------------------------------------------------------- карточка

    fun open(recipe: Recipe?) = ui.update { it.copy(open = recipe, openPortions = recipe?.portions ?: 2) }
    fun setOpenPortions(p: Int) = ui.update { it.copy(openPortions = p.coerceIn(1, 20)) }

    fun toggleFavorite(recipe: Recipe) {
        val fid = familyId ?: return
        haptics.tap()
        viewModelScope.launch { recipes.update(fid, recipe.copy(favorite = !recipe.favorite)) }
    }

    fun delete(recipe: Recipe) {
        val fid = familyId ?: return
        viewModelScope.launch {
            recipes.delete(fid, recipe.id).fold(
                onSuccess = {
                    haptics.success()
                    ui.update {
                        it.copy(
                            open = null,
                            editing = null,
                            undoMessage = "Рецепт «${recipe.title}» удалён",
                            undoAction = { restoreRecipe(recipe) },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло удалить рецепт: ${e.message}") } },
            )
        }
    }

    private fun restoreRecipe(recipe: Recipe) {
        val fid = familyId ?: return
        viewModelScope.launch { recipes.add(fid, recipe) }
    }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }

    fun runUndo() {
        val action = state.value.undoAction
        consumeUndo()
        action?.invoke()
    }

    /** Недостающие ингредиенты открытого рецепта — в список покупок (с пересчётом на порции). */
    fun addMissingToShopping(recipe: Recipe, portions: Int) {
        val fid = familyId ?: return
        val m = me.value ?: return
        val missing = missingFor(listOf(recipe to portions), lastPantry, shoppingNames.value)
        viewModelScope.launch {
            // Одним WriteBatch — список у партнёра обновится разом, а не по одной строке.
            val items = missing.map { ing ->
                val unit = shoppingUnit(ing.unit)
                val note = if (ing.unit.isNotBlank() && unit != ing.unit && ing.qty > 0) {
                    "${app.duo.home.data.model.formatQuantity(ing.qty, ing.unit)} для «${recipe.title}»"
                } else {
                    "для «${recipe.title}»"
                }
                ShoppingItem(
                    name = ing.name,
                    quantity = if (ing.qty > 0 && unit == ing.unit) ing.qty else 1.0,
                    unit = unit,
                    category = ShoppingCatalog.guessDepartment(ing.name),
                    addedByUid = m.uid,
                    addedFromRecipeId = recipe.id,
                    note = note,
                )
            }
            val added = if (items.isEmpty()) 0 else shopping.addAll(fid, items).getOrElse { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") }; return@launch }
            haptics.success()
            ui.update { it.copy(message = if (added == 0) "Всё уже есть дома или в списке 🎉" else "В список покупок: $added ${KitchenViewModel.plural(added, "позиция", "позиции", "позиций")}") }
        }
    }

    // ---------------------------------------------------------------- редактор / импорт

    fun newRecipe() = ui.update { it.copy(editing = Recipe(createdByUid = me.value?.uid.orEmpty()), importUrl = null) }
    fun edit(recipe: Recipe) = ui.update { it.copy(editing = recipe, open = null) }
    fun closeEditor() = ui.update { it.copy(editing = null, importUrl = null, importing = false) }
    fun askImport() = ui.update { it.copy(importUrl = "") }
    fun setImportUrl(url: String) = ui.update { it.copy(importUrl = url) }
    fun setImportUrlClosed() = ui.update { it.copy(importUrl = null, importing = false) }

    fun import() {
        val url = state.value.importUrl?.trim().orEmpty()
        if (url.isBlank()) return
        ui.update { it.copy(importing = true) }
        viewModelScope.launch {
            importer.import(url).fold(
                onSuccess = { r ->
                    haptics.success()
                    ui.update { it.copy(importing = false, importUrl = null, editing = r.copy(createdByUid = me.value?.uid.orEmpty())) }
                },
                onFailure = { e -> ui.update { it.copy(importing = false, message = e.message) } },
            )
        }
    }

    fun save(recipe: Recipe) {
        val fid = familyId ?: return
        val clean = recipe.copy(
            title = recipe.title.trim(),
            ingredients = recipe.ingredients.filter { it.name.isNotBlank() },
            steps = recipe.steps.map { it.trim() }.filter { it.isNotBlank() },
            tags = recipe.tags.distinct(),
        )
        if (clean.title.isBlank()) return
        viewModelScope.launch {
            val result = if (clean.id.isBlank()) recipes.add(fid, clean).map { it } else recipes.update(fid, clean).map { clean }
            result.fold(
                onSuccess = { saved -> haptics.success(); ui.update { it.copy(editing = null, open = saved, openPortions = saved.portions, message = "Сохранили «${saved.title}»") } },
                onFailure = { e -> ui.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    // ---------------------------------------------------------------- каталог

    fun openCatalog() = ui.update { it.copy(catalogOpen = true, catalogAdded = RecipeCatalog.alreadyAdded(state.value.recipes)) }
    fun closeCatalog() = ui.update { it.copy(catalogOpen = false) }

    /** Добавить рецепты каталога в книгу семьи (уже добавленные пропускаем). */
    fun addFromCatalog(ids: Collection<String>) {
        val fid = familyId ?: return
        val uid = me.value?.uid.orEmpty()
        val already = RecipeCatalog.alreadyAdded(state.value.recipes)
        val toAdd = ids.distinct().filter { it !in already }.mapNotNull { RecipeCatalog.byId(it) }
        if (toAdd.isEmpty()) { ui.update { it.copy(message = "Эти рецепты уже есть в вашей книге") }; return }
        ui.update { it.copy(catalogAdding = true) }
        viewModelScope.launch {
            val now = Dates.now()
            // Весь выбор — одним WriteBatch (до 450 рецептов за раз), а не по одному запросу на рецепт.
            val n = recipes.addAll(fid, toAdd.map { c -> c.recipe.copy(createdByUid = uid, createdAt = now, updatedAt = now) })
                .getOrElse { e -> ui.update { it.copy(catalogAdding = false, message = "Не вышло: ${e.message}") }; return@launch }.size
            haptics.success()
            ui.update { it.copy(catalogAdding = false, catalogAdded = it.catalogAdded + toAdd.map { c -> c.id }, message = "Добавили $n ${KitchenViewModel.plural(n, "рецепт", "рецепта", "рецептов")} из каталога") }
        }
    }

    // ---------------------------------------------------------------- готовка

    private var timerJob: Job? = null

    fun startCooking(recipe: Recipe) {
        haptics.tap()
        ui.update { it.copy(cooking = recipe, cookStep = 0, timer = null, cookFinished = false, open = null) }
    }

    fun cookStepTo(index: Int) = ui.update { s -> s.copy(cookStep = index.coerceIn(0, (s.cooking?.steps?.size ?: 1) - 1)) }

    /**
     * Листание шагов на ±1 (кнопки экрана и клавиши громкости): лёгкий haptic-отклик, за последним шагом — «Готово!».
     */
    fun cookStepBy(delta: Int) {
        val s = ui.value
        val last = (s.cooking?.steps?.size ?: 1) - 1
        val target = s.cookStep + delta
        when {
            target > last -> { haptics.success(); markCookFinished() }
            target < 0 -> Unit
            else -> { haptics.tap(); cookStepTo(target) }
        }
    }

    fun startTimer(seconds: Int, label: String) {
        timerJob?.cancel()
        ui.update { it.copy(timer = CookTimer(label, seconds, seconds, running = true)) }
        // Live Pill: постоянная капсула с обратным отсчётом в статус-баре + Glyph Progress (24 диода).
        showLiveTimer(CookTimer(label, seconds, seconds, running = true))
        DuoGlyphManager.setProgress(0)
        timerJob = viewModelScope.launch {
            var lastLed = -1
            while (true) {
                delay(1_000)
                val t = ui.value.timer ?: break
                if (!t.running) continue
                val left = t.remainingSec - 1
                ui.update { it.copy(timer = t.copy(remainingSec = left)) }
                val leds = if (t.totalSec > 0) ((t.totalSec - left) * DuoGlyphManager.LED_COUNT) / t.totalSec else 0
                if (leds != lastLed) {
                    lastLed = leds
                    DuoGlyphManager.setProgress(leds)
                }
                if (left <= 0) {
                    haptics.heartbeat()
                    val step = ui.value.cooking?.steps?.getOrNull(ui.value.cookStep).orEmpty()
                    notifier.show(TIMER_ID, DuoNotificationChannels.TIMERS, "⏱ ${t.label} — готово!", step.ifBlank { ui.value.cooking?.title.orEmpty() })
                    DuoGlyphManager.clearProgress()
                    break
                }
            }
        }
    }

    /** Капсула таймера: постоянная, с хронометром до момента «готово» (CATEGORY_ALARM). */
    private fun showLiveTimer(t: CookTimer) {
        notifier.showLive(
            id = TIMER_ID,
            channelId = DuoNotificationChannels.TIMERS,
            title = "⏱ ${t.label}",
            text = "Осталось ${t.remainingSec / 60}:${(t.remainingSec % 60).toString().padStart(2, '0')}",
            whenMillis = System.currentTimeMillis() + t.remainingSec * 1_000L,
            countdown = true,
            category = android.app.Notification.CATEGORY_ALARM,
            shortCritical = "Таймер",
            deepLink = "house/recipes",
        )
    }

    fun pauseTimer() {
        ui.update { s -> s.copy(timer = s.timer?.let { t -> t.copy(running = !t.running) }) }
        val t = ui.value.timer ?: return
        if (t.running) showLiveTimer(t) else notifier.cancel(TIMER_ID)
    }

    fun stopTimer() {
        timerJob?.cancel()
        ui.update { it.copy(timer = null) }
        notifier.cancel(TIMER_ID)
        DuoGlyphManager.clearProgress()
    }

    fun finishCooking(removeUsedFromPantry: Boolean) {
        val fid = familyId ?: return
        val recipe = state.value.cooking ?: return
        stopTimer()
        viewModelScope.launch {
            recipes.markCooked(fid, recipe.id)
            var removed = 0
            if (removeUsedFromPantry) {
                val used = lines(recipe, recipe.portions, lastPantry, emptyList()).mapNotNull { it.inPantry }.distinctBy { it.id }
                if (used.isNotEmpty()) shopping.deletePantryMany(fid, used.map { it.id }).onSuccess { removed = it }
            }
            haptics.success()
            ui.update { it.copy(cooking = null, cookFinished = false, timer = null, message = "Приятного аппетита! 🍽️" + if (removed > 0) " Из «Продуктов дома» убрали $removed." else "") }
        }
    }

    fun markCookFinished() = ui.update { it.copy(cookFinished = true) }
    fun cancelCooking() { stopTimer(); ui.update { it.copy(cooking = null, cookFinished = false) } }

    /** Снимки для операций, которым не нужен поток: холодильник и открытые позиции списка. */
    private var lastPantry: List<PantryItem> = emptyList()
    private val shoppingNames = MutableStateFlow<List<String>>(emptyList())

    init {
        viewModelScope.launch { pantry.collect { lastPantry = it } }
        viewModelScope.launch { shoppingItems.collect { list -> shoppingNames.value = list.filter { !it.checked }.map { it.name } } }
    }

    // ---------------------------------------------------------------- меню

    fun shiftWeek(delta: Int) {
        val ws = state.value.weekStart.plusWeeks(delta.toLong())
        weekStart.value = ws
        ui.update { it.copy(weekStart = ws) }
    }

    fun pick(date: LocalDate, meal: MealType) = ui.update { it.copy(pickFor = date to meal) }
    fun closePick() = ui.update { it.copy(pickFor = null) }

    fun setMenu(date: LocalDate, meal: MealType, recipe: Recipe?, title: String = "") {
        val fid = familyId ?: return
        val iso = Dates.toIso(date)
        viewModelScope.launch {
            recipes.setMenu(fid, MenuPlanEntry(id = MenuPlanEntry.idFor(iso, meal), date = iso, mealType = meal.id, recipeId = recipe?.id.orEmpty(), title = recipe?.title ?: title.trim(), setByUid = me.value?.uid.orEmpty()))
            haptics.tap()
            ui.update { it.copy(pickFor = null) }
        }
    }

    fun clearMenu(entry: MenuPlanEntry) {
        val fid = familyId ?: return
        viewModelScope.launch {
            recipes.clearMenu(fid, entry.id).onSuccess {
                ui.update {
                    it.copy(
                        pickFor = null,
                        undoMessage = "Ячейка меню очищена",
                        undoAction = { restoreMenuEntries(listOf(entry)) },
                    )
                }
            }
        }
    }

    /** Случайный рецепт в выбранную ячейку (любимые — чаще). */
    fun pickRandom(date: LocalDate, meal: MealType) {
        val pool = state.value.recipes.let { list ->
            val byMeal = list.filter { r -> r.tags.any { it.equals(meal.title, true) } }
            byMeal.ifEmpty { list }
        }
        if (pool.isEmpty()) { ui.update { it.copy(message = "Сначала добавьте пару рецептов") }; return }
        val weighted = pool.flatMap { r -> List(if (r.favorite) 3 else 1) { r } }
        setMenu(date, meal, weighted.random())
    }

    fun openAutoMenu() = ui.update { it.copy(autoMenuOpen = true) }
    fun closeAutoMenu() = ui.update { it.copy(autoMenuOpen = false) }

    /** «Составить меню автоматически»: с сегодняшнего дня на N дней, обед/ужин — сразу на 2–3 дня, порции с запасом. */
    fun autoPlan(options: AutoMenuOptions) {
        val fid = familyId ?: return
        val uid = me.value?.uid.orEmpty()
        val all = state.value.recipes
        if (all.isEmpty()) { ui.update { it.copy(autoMenuOpen = false, message = "Сначала добавьте рецепты — например, из каталога") }; return }
        ui.update { it.copy(autoPlanning = true) }
        viewModelScope.launch {
            val fromIso = Dates.toIso(options.start)
            val toIso = Dates.toIso(options.start.plusDays((options.days - 1).coerceAtLeast(0).toLong()))
            val existing = runCatching { recipes.observeMenu(fid, fromIso, toIso).first() }.getOrDefault(emptyList())
            val entries = AutoMenuPlanner.plan(all, options, existing, uid)
            val n = recipes.setMenuAll(fid, entries).getOrElse { e -> ui.update { it.copy(autoPlanning = false, message = "Не вышло: ${e.message}") }; return@launch }
            // Показать неделю, с которой начинается план
            val ws = options.start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            weekStart.value = ws
            haptics.success()
            val dishes = entries.filter { !it.isLeftover }.size
            ui.update {
                it.copy(
                    autoPlanning = false, autoMenuOpen = false, weekStart = ws,
                    message = if (n == 0) "Все ячейки уже заняты — включите «Заменить запланированное»" else "Меню на ${options.days} ${KitchenViewModel.plural(options.days, "день", "дня", "дней")}: $dishes ${KitchenViewModel.plural(dishes, "блюдо", "блюда", "блюд")} готовим, остальное — разогреваем",
                )
            }
        }
    }

    /** Все недостающие ингредиенты запланированных рецептов (с сегодняшнего дня) — в список покупок. */
    fun shoppingForWeek() {
        val fid = familyId ?: return
        val m = me.value ?: return
        val s = state.value
        val todayIso = Dates.toIso(LocalDate.now())
        val planned = plannedPairs(s.week.flatMap { d -> d.entries.values }, s.recipes, todayIso)
        if (planned.isEmpty()) { ui.update { it.copy(message = "На этой неделе пока ничего не запланировано") }; return }
        viewModelScope.launch {
            val pantryNow = lastPantry
            val shopNow = shoppingNames.value
            val missing = missingFor(planned, pantryNow, shopNow)
            val items = missing.map { ing ->
                val unit = shoppingUnit(ing.unit)
                ShoppingItem(
                    name = ing.name,
                    quantity = if (ing.qty > 0 && unit == ing.unit) ing.qty else 1.0,
                    unit = unit,
                    category = ShoppingCatalog.guessDepartment(ing.name),
                    addedByUid = m.uid,
                    note = if (ing.qty > 0 && unit != ing.unit) "${app.duo.home.data.model.formatQuantity(ing.qty, ing.unit)} · меню недели" else "меню недели",
                )
            }
            val added = if (items.isEmpty()) 0 else shopping.addAll(fid, items).getOrElse { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") }; return@launch }
            haptics.success()
            ui.update { it.copy(message = if (added == 0) "Для меню недели всё уже есть 🎉" else "В список покупок: $added ${KitchenViewModel.plural(added, "позиция", "позиции", "позиций")} для меню недели") }
        }
    }

    companion object {
        private const val TIMER_ID = 7_301

        /** Что реально готовим начиная с [todayIso]: разогрев остатков пропускаем, порции берём из ячейки меню. */
        fun plannedPairs(entries: List<MenuPlanEntry>, recipes: List<Recipe>, todayIso: String): List<Pair<Recipe, Int>> =
            entries.filter { it.date >= todayIso && !it.isLeftover }.mapNotNull { e ->
                recipes.firstOrNull { it.id == e.recipeId }?.let { r -> r to (if (e.portions > 0) e.portions else r.portions) }
            }

        /** Единица для списка покупок: кухонные меры (ст. л., щепотка) в магазине не нужны. */
        fun shoppingUnit(unit: String): String = when (unit) {
            "кг", "г", "л", "мл", "шт", "уп", "банка", "пучок" -> unit
            "ст. л.", "ч. л.", "стакан", "щепотка", "зубчик", "ломтик", "долька", "кусок", "веточка", "лист", "горсть", "стебель", "головка", "" -> "шт"
            else -> "шт"
        }

        private fun norm(s: String): String = s.lowercase().replace('ё', 'е').replace(Regex("""[^а-яa-z0-9 ]"""), " ").replace(Regex("""\s+"""), " ").trim()

        /** Основы значимых слов (первые 5 букв слов длиннее 3). */
        private fun stems(s: String): Set<String> = norm(s).split(' ').filter { it.length > 3 }.map { it.take(5) }.toSet()

        /** «Сыр пармезан» ~ «Пармезан», «Яйца куриные» ~ «Яйца». */
        fun sameProduct(a: String, b: String): Boolean {
            val na = norm(a); val nb = norm(b)
            if (na.isBlank() || nb.isBlank()) return false
            if (na == nb || na.contains(nb) || nb.contains(na)) return true
            val sa = stems(a); val sb = stems(b)
            if (sa.isEmpty() || sb.isEmpty()) return false
            // Меньший набор основ целиком входит в больший: «картошка» ~ «картофель», но «масло сливочное» ≠ «масло подсолнечное».
            val (small, big) = if (sa.size <= sb.size) sa to sb else sb to sa
            return big.containsAll(small)
        }

        fun scale(qty: Double, from: Int, to: Int): Double = if (from <= 0 || qty <= 0) qty else qty * to / from

        fun lines(recipe: Recipe, portions: Int, pantry: List<PantryItem>, shop: List<ShoppingItem>): List<IngredientLine> =
            recipe.ingredients.map { ing ->
                IngredientLine(
                    ingredient = ing,
                    scaledQty = scale(ing.qty, recipe.portions, portions),
                    inPantry = pantry.firstOrNull { sameProduct(it.name, ing.name) },
                    inShopping = shop.any { !it.checked && sameProduct(it.name, ing.name) },
                )
            }

        /** Чего не хватает (нет в холодильнике и нет в списке) для набора рецептов; одинаковые — объединяются с суммой количества. */
        fun missingFor(recipes: List<Pair<Recipe, Int>>, pantry: List<PantryItem>, shoppingNames: List<String>): List<Ingredient> {
            val out = linkedMapOf<String, Ingredient>()
            recipes.forEach { (r, portions) ->
                r.ingredients.forEach { ing ->
                    if (ing.note.contains("по вкусу") || ing.note.contains("для жарки") || ing.note.contains("для смазывания")) return@forEach
                    if (pantry.any { sameProduct(it.name, ing.name) }) return@forEach
                    if (shoppingNames.any { sameProduct(it, ing.name) }) return@forEach
                    val qty = scale(ing.qty, r.portions, portions)
                    val key = out.keys.firstOrNull { sameProduct(it, ing.name) } ?: ing.name
                    val prev = out[key]
                    out[key] = if (prev == null) ing.copy(qty = qty) else prev.copy(qty = if (prev.unit == ing.unit) prev.qty + qty else maxOf(prev.qty, qty))
                }
            }
            return out.values.toList()
        }

        fun cards(list: List<Recipe>, query: String, filter: RecipeFilter, pantry: List<PantryItem>, soon: List<PantryItem>): List<RecipeCard> {
            val q = query.trim().lowercase()
            val filtered = list.filter { r ->
                val matchesQuery = q.isBlank() || r.title.lowercase().contains(q) || r.tags.any { it.lowercase().contains(q) } || r.ingredients.any { it.name.lowercase().contains(q) }
                val matchesFilter = when (filter) {
                    RecipeFilter.All, RecipeFilter.FromPantry -> true
                    RecipeFilter.Favorites -> r.favorite
                    is RecipeFilter.Tag -> r.tags.any { it.equals(filter.tag, true) }
                    is RecipeFilter.Cuisine -> RecipeTags.cuisineOf(r.tags) == filter.name
                }
                matchesQuery && matchesFilter
            }
            val cards = filtered.map { r ->
                RecipeCard(
                    recipe = r,
                    inPantry = r.ingredients.count { ing -> pantry.any { sameProduct(it.name, ing.name) } },
                    usesSoon = r.ingredients.count { ing -> soon.any { sameProduct(it.name, ing.name) } },
                )
            }
            return when (filter) {
                RecipeFilter.FromPantry -> cards.filter { it.inPantry > 0 }.sortedWith(compareByDescending<RecipeCard> { it.usesSoon }.thenByDescending { it.inPantry.toDouble() / it.recipe.ingredients.size.coerceAtLeast(1) })
                else -> cards.sortedWith(compareByDescending<RecipeCard> { it.recipe.favorite }.thenByDescending { it.recipe.updatedAt })
            }
        }

        fun timeLabel(minutes: Int): String = when {
            minutes <= 0 -> ""
            minutes < 60 -> "$minutes мин"
            minutes % 60 == 0 -> "${minutes / 60} ч"
            else -> "${minutes / 60} ч ${minutes % 60} мин"
        }

        fun timerLabel(sec: Int): String = when {
            sec % 3600 == 0 -> "${sec / 3600} ч"
            sec >= 3600 -> "${sec / 3600} ч ${(sec % 3600) / 60} мин"
            sec % 60 == 0 -> "${sec / 60} мин"
            sec < 60 -> "$sec сек"
            else -> "${sec / 60} мин ${sec % 60} сек"
        }

        fun clock(sec: Int): String = "%d:%02d".format(sec.coerceAtLeast(0) / 60, sec.coerceAtLeast(0) % 60)

        fun timersIn(step: String): List<Int> = IngredientParser.timersIn(step)
    }
}
