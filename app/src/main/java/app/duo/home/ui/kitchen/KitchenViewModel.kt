package app.duo.home.ui.kitchen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockDepartment
import app.duo.home.data.model.StockDepartments
import app.duo.home.data.model.KitchenSettings
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.KitchenRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.DuoNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class KitchenTab(val title: String) { SHOPPING("Покупки"), PANTRY("Запасы"), RECIPES("Рецепты"), MENU("Меню") }

/** Сортировка «Запасов»: по сроку годности (дефолт), по названию или по отделу каталога. */
enum class PantrySort(val title: String) { EXPIRY("По сроку"), NAME("По названию"), DEPARTMENT("По отделу") }

/** Группа позиций по отделу (в порядке маршрута по магазину). */
data class ShoppingSection(val department: ShoppingCatalog.Department, val items: List<ShoppingItem>)

/** Группа холодильника: «Съешь меня скоро» / «Свежее» / «Без срока». */
data class PantrySection(val title: String, val alert: Boolean, val items: List<PantryItem>)

data class KitchenUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val tab: KitchenTab = KitchenTab.SHOPPING,
    // --- покупки ---
    val input: String = "",
    val suggestions: List<String> = emptyList(),
    val sections: List<ShoppingSection> = emptyList(),
    val bought: List<ShoppingItem> = emptyList(),
    val openCount: Int = 0,
    val storeMode: Boolean = false,
    val editingItem: ShoppingItem? = null,
    /** У12 фаза 1: карточка просмотра позиции закупки (тап по строке → просмотр → «Редактировать»). */
    val viewingItem: ShoppingItem? = null,
    val confirmClear: Boolean = false,
    val catalogOpen: Boolean = false,
    /** Режим удаления: длинный тап по строке → галочки выбора, «Удалить выбранное» / «Удалить всё». */
    val deleteMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    // --- запасы: отделы (Ф3 — настраиваемые; встроенные: Продукты / Быт / Аптечка + свои) ---
    /** Эффективный список отделов (встроенные с правками + свои) из `kitchenSettings/main`. */
    val departments: List<StockDepartment> = StockDepartments.BUILTINS,
    /** Текущий отдел запасов по стабильному id (не enum: своих отделов может быть несколько). */
    val stockDepartmentId: String = "food",
    val stockCounts: Map<String, Int> = emptyMap(),
    val pantrySections: List<PantrySection> = emptyList(),
    /** Как сортируем запасы (сохраняется на устройстве). */
    val pantrySort: PantrySort = PantrySort.EXPIRY,
    /** Сколько позиций (еда + лекарства) истекает в ближайшие дни. */
    val soonCount: Int = 0,
    val editingPantry: PantryItem? = null,
    /** У12 фаза 1: карточка просмотра позиции запасов (тап по строке → просмотр → «Редактировать»). */
    val viewingPantry: PantryItem? = null,
    /** «Закончилось / съели / выкинуть»: диалог «🛒 Добавить в Закупки» / «🗑 Просто удалить». */
    val removingPantry: PantryItem? = null,
    /** Подтверждение «Очистить весь список». */
    val confirmClearAll: Boolean = false,
    /** Все открытые (не купленные) позиции списка — для степпера в каталоге, ключ — ShoppingCatalog.norm(name). */
    val openByNorm: Map<String, ShoppingItem> = emptyMap(),
    val message: String? = null,
    /** Undo-снекбар (P1-5): «Удалено · Отменить». */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
) {
    /** Все позиции текущего раздела запасов. */
    val stockItems: List<PantryItem> get() = pantrySections.flatMap { it.items }
    val allShoppingIds: List<String> get() = (sections.flatMap { it.items } + bought).map { it.id }
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class KitchenViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val shopping: ShoppingRepository,
    private val kitchen: KitchenRepository,
    private val haptics: DuoHaptics,
    private val notifier: DuoNotifier,
    private val localState: LocalStatePreferences,
) : ViewModel() {

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> kotlinx.coroutines.flow.Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val members = perFamily(emptyList<Member>()) { familyRepository.observeMembers(it) }
    private val items = perFamily(emptyList<ShoppingItem>()) { shopping.observeItems(it) }
    private val history = perFamily(emptyList<PurchaseHistoryItem>()) { shopping.observeHistory(it) }
    private val kitchenSettings = perFamily(KitchenSettings()) { kitchen.observeSettings(it) }
    /**
     * Ф3: запасы по всем отделам из настроек (динамический список коллекций):
     * при изменении списка отделов наблюдения пересобираются под новый состав.
     */
    private val stocks = me.flatMapLatest { m ->
        val fid = m?.familyId
        if (fid.isNullOrBlank()) flowOf(emptyMap<String, List<PantryItem>>())
        else kitchenSettings.flatMapLatest { st ->
            val depts = StockDepartments.effective(st)
            if (depts.isEmpty()) flowOf(emptyMap<String, List<PantryItem>>())
            else combine(depts.map { d -> shopping.observePantry(fid, d.collection) }) { arr ->
                depts.mapIndexed { i, d -> d.id to arr[i] }.toMap()
            }
        }
    }
    private val ui = MutableStateFlow(KitchenUiState())

    /**
     * Подсказки под строкой ввода: поиск по истории + каталогу из ~5000 товаров — в фоне (Dispatchers.Default)
     * и с debounce 150 мс, чтобы не пересчитывать на каждую букву в главном потоке.
     */
    private val suggestionsFlow = combine(ui.map { it.input }.distinctUntilChanged().debounce(150L), history, items) { input, hist, all -> Triple(input, hist, all) }
        .map { (input, hist, all) -> suggestions(input, hist, all) }
        .flowOn(Dispatchers.Default)

    val state: StateFlow<KitchenUiState> = combine(
        combine(me, members) { m, list -> m to list },
        combine(items, suggestionsFlow) { all, sug -> all to sug },
        history, combine(stocks, kitchenSettings) { s, ks -> s to ks }, ui,
    ) { (m, list), (all, sug), _, (stock, kst), u ->
        val today = LocalDate.now()
        val open = all.filter { !it.checked }
        val bought = all.filter { it.checked }.sortedByDescending { it.checkedAt ?: 0L }
        // Ф3: список отделов из настроек; текущий отдел обязан существовать в списке.
        val departments = StockDepartments.effective(kst)
        val currentDeptId = if (departments.any { it.id == u.stockDepartmentId }) u.stockDepartmentId
            else departments.firstOrNull()?.id ?: "food"
        val current = stock[currentDeptId].orEmpty()
        u.copy(
            loading = m == null,
            me = m,
            partner = list.firstOrNull { it.uid != m?.uid },
            suggestions = sug,
            sections = sections(open),
            bought = bought,
            openCount = open.size,
            openByNorm = open.associateBy { ShoppingCatalog.norm(it.name) },
            departments = departments,
            stockDepartmentId = currentDeptId,
            stockCounts = stock.mapValues { it.value.size },
            pantrySections = pantrySections(current, today, currentDeptId, u.pantrySort),
            soonCount = (stock["food"].orEmpty() + stock["meds"].orEmpty()).count { p -> p.expiresOn?.let { !it.isAfter(today.plusDays(SOON_DAYS)) } == true },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KitchenUiState())

    init {
        // Живое уведомление в режиме «В магазине» + Glyph Progress (24 диода) на Nothing Phone.
        viewModelScope.launch {
            state.collect { s ->
                if (s.storeMode) {
                    val total = s.openCount + s.bought.size
                    notifier.showProgress(
                        id = LIVE_ID,
                        channelId = DuoNotificationChannels.SHOPPING_LIVE,
                        title = if (s.openCount == 0) "Всё куплено 🎉" else "В магазине · осталось ${s.openCount} из $total",
                        text = s.sections.firstOrNull()?.let { sec -> "${sec.department.emoji} ${sec.department.name}: " + sec.items.take(3).joinToString(", ") { it.name } } ?: "Список пуст",
                        progress = s.bought.size,
                        max = total,
                    )
                    if (total > 0) {
                        app.duo.home.core.nothing.DuoGlyphManager.setProgress(
                            (s.bought.size * app.duo.home.core.nothing.DuoGlyphManager.LED_COUNT) / total,
                        )
                    }
                } else {
                    app.duo.home.core.nothing.DuoGlyphManager.clearProgress()
                }
            }
        }
        // Сортировка запасов — с устройства (по умолчанию «По сроку»).
        viewModelScope.launch {
            val saved = localState.pantrySort.first()
            val sort = PantrySort.entries.firstOrNull { it.name == saved }
            if (sort != null) ui.update { it.copy(pantrySort = sort) }
        }
    }

    fun setTab(tab: KitchenTab) = ui.update { it.copy(tab = tab, deleteMode = false, selectedIds = emptySet()) }
    fun setStockDepartment(id: String) = ui.update { it.copy(stockDepartmentId = id, deleteMode = false, selectedIds = emptySet()) }

    /** Ф3: текущий отдел запасов из состояния (fallback — первый отдел списка). */
    private fun currentDepartment(): StockDepartment {
        val st = state.value
        return st.departments.firstOrNull { it.id == st.stockDepartmentId } ?: st.departments.first()
    }

    private fun departmentById(id: String): StockDepartment =
        state.value.departments.firstOrNull { it.id == id } ?: currentDepartment()
    fun consumeMessage() = ui.update { it.copy(message = null) }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }

    // ---------------- Режим удаления (покупки и запасы) ----------------

    fun enterDeleteMode(firstId: String? = null) = ui.update { it.copy(deleteMode = true, selectedIds = setOfNotNull(firstId)) }
    fun exitDeleteMode() = ui.update { it.copy(deleteMode = false, selectedIds = emptySet()) }
    fun toggleSelected(id: String) = ui.update { it.copy(selectedIds = if (id in it.selectedIds) it.selectedIds - id else it.selectedIds + id) }

    fun selectAll() = ui.update { u ->
        val all = if (u.tab == KitchenTab.PANTRY) u.stockItems.map { it.id } else (u.sections.flatMap { it.items } + u.bought).map { it.id }
        u.copy(selectedIds = if (u.selectedIds.size == all.size) emptySet() else all.toSet())
    }

    /** Удалить выбранное одним WriteBatch — из списка покупок или из текущего раздела запасов. */
    fun deleteSelected() {
        val m = me.value ?: return
        val u = state.value
        val ids = u.selectedIds
        if (ids.isEmpty()) return
        val isPantry = u.tab == KitchenTab.PANTRY
        val collection = currentDepartment().collection
        val savedPantry = if (isPantry) u.stockItems.filter { it.id in ids } else emptyList()
        val savedShopping = if (isPantry) {
            emptyList()
        } else {
            (u.sections.flatMap { it.items } + u.bought).filter { it.id in ids }
        }
        viewModelScope.launch {
            val r = if (isPantry) {
                shopping.deletePantryMany(m.familyId, ids, collection)
            } else {
                shopping.deleteMany(m.familyId, ids)
            }
            r.fold(
                onSuccess = { n ->
                    haptics.success()
                    ui.update {
                        it.copy(
                            deleteMode = false,
                            selectedIds = emptySet(),
                            undoMessage = "Удалили $n ${plural(n, "позицию", "позиции", "позиций")}",
                            undoAction = {
                                if (isPantry) {
                                    savedPantry.forEach { item -> restorePantry(item, collection) }
                                } else {
                                    savedShopping.forEach { item -> restoreItem(item) }
                                }
                            },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось удалить: ${e.message}") } },
            )
        }
    }

    /** «Очистить весь список» — все позиции (и открытые, и в корзине) одним WriteBatch. */
    fun askClearAll() = ui.update { it.copy(confirmClearAll = true) }
    fun dismissClearAll() = ui.update { it.copy(confirmClearAll = false) }
    fun clearAll() {
        val m = me.value ?: return
        val snapshot = state.value.sections.flatMap { it.items } + state.value.bought
        val ids = state.value.allShoppingIds
        ui.update { it.copy(confirmClearAll = false, deleteMode = false, selectedIds = emptySet()) }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            shopping.deleteMany(m.familyId, ids.toSet()).fold(
                onSuccess = { n ->
                    haptics.success()
                    ui.update {
                        it.copy(
                            undoMessage = "Список очищен · $n ${plural(n, "позиция", "позиции", "позиций")}",
                            undoAction = { snapshot.forEach { item -> restoreItem(item) } },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось очистить: ${e.message}") } },
            )
        }
    }

    // ---------------- Покупки ----------------

    fun onInput(text: String) = ui.update { it.copy(input = text.take(80)) }

    // ---- Степпер в каталоге: [+] добавляет, [−]/[+] меняют количество, ноль — удаляет ----

    fun increment(item: ShoppingItem) {
        val m = me.value ?: return
        viewModelScope.launch { shopping.update(m.familyId, item.copy(quantity = item.quantity + ShoppingInput.step(item.unit))).onSuccess { haptics.tap() } }
    }

    fun decrement(item: ShoppingItem) {
        val m = me.value ?: return
        val next = item.quantity - ShoppingInput.step(item.unit)
        viewModelScope.launch {
            if (next <= 0.0) shopping.delete(m.familyId, item.id).onSuccess { haptics.tap() }
            else shopping.update(m.familyId, item.copy(quantity = next)).onSuccess { haptics.tap() }
        }
    }

    /** Ручное количество из диалога: «400 г», «2», «1,5 кг». */
    fun setQuantity(item: ShoppingItem, text: String): Boolean {
        val m = me.value ?: return false
        val (qty, unit) = ShoppingInput.parseQuantity(text, item.unit) ?: return false
        viewModelScope.launch { shopping.update(m.familyId, item.copy(quantity = qty, unit = unit)).onSuccess { haptics.tap() } }
        return true
    }

    /** Добавить из строки ввода (с разбором количества) или из подсказки. */
    fun addFromInput(text: String = state.value.input) {
        val m = me.value ?: return
        val parsed = ShoppingInput.parse(text)
        if (parsed.name.isBlank() || m.familyId.isBlank()) return
        val existing = (state.value.sections.flatMap { it.items } + state.value.bought).firstOrNull { it.name.equals(parsed.name, ignoreCase = true) }
        viewModelScope.launch {
            val result = if (existing != null) {
                // Уже есть в списке — снимаем галочку (если была) и прибавляем количество.
                shopping.update(
                    m.familyId,
                    existing.copy(
                        quantity = if (existing.checked) parsed.quantity else existing.quantity + parsed.quantity,
                        unit = if (existing.checked) parsed.unit else existing.unit,
                        checked = false, checkedByUid = "", checkedAt = null,
                    ),
                ).map { existing.name }
            } else {
                val category = ShoppingCatalog.guessDepartment(parsed.name)
                shopping.add(
                    m.familyId,
                    ShoppingItem(
                        name = parsed.name,
                        quantity = parsed.quantity,
                        unit = parsed.unit,
                        category = category,
                        addedByUid = m.uid,
                        // Ф11: срок отдела сразу в позиции — чип «⏳ N дн» в списке.
                        expiryDays = ShoppingCatalog.defaultExpiryDays(category),
                    ),
                ).map { it.name }
            }
            result.fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(input = "") } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось добавить: ${e.message}") } },
            )
        }
    }

    /** 🎤 Ф11 (§3.1): голосовой ввод покупок — Gemini при наличии ключа, иначе plain; N позиций сразу. */
    fun addVoiceShopping(raw: String) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        viewModelScope.launch {
            val key = localState.geminiApiKey.first().trim()
            val items = if (key.isNotEmpty()) {
                val args = app.duo.home.core.ai.GeminiClient.callFunction(
                    app.duo.home.core.ai.VoiceShoppingParser.prompt(raw),
                    app.duo.home.core.ai.VoiceShoppingParser.decl(),
                    key,
                )
                app.duo.home.core.ai.VoiceShoppingParser.parseArgs(args) ?: app.duo.home.core.ai.VoiceShoppingParser.plain(raw)
            } else {
                app.duo.home.core.ai.VoiceShoppingParser.plain(raw)
            }
            if (items.isEmpty()) {
                ui.update { it.copy(message = "Не разобрал речь, попробуйте ещё") }
                return@launch
            }
            var added = 0
            for (pos in items) {
                val category = ShoppingCatalog.guessDepartment(pos.title)
                val days = pos.expiryDays ?: ShoppingCatalog.defaultExpiryDays(category)
                val existing = (state.value.sections.flatMap { it.items } + state.value.bought)
                    .firstOrNull { it.name.equals(pos.title, ignoreCase = true) }
                val result = if (existing != null) {
                    shopping.update(
                        m.familyId,
                        existing.copy(
                            quantity = existing.quantity + pos.quantity,
                            checked = false, checkedByUid = "", checkedAt = null,
                            expiryDays = existing.expiryDays ?: days,
                        ),
                    ).map { existing.name }
                } else {
                    shopping.add(
                        m.familyId,
                        ShoppingItem(
                            name = pos.title,
                            quantity = pos.quantity,
                            unit = pos.unit,
                            category = category,
                            addedByUid = m.uid,
                            expiryDays = days,
                        ),
                    ).map { it.name }
                }
                result.onSuccess { added++ }
            }
            if (added > 0) {
                haptics.success()
                ui.update { it.copy(message = "Добавлено покупок: $added 🎤") }
            } else {
                ui.update { it.copy(message = "Не удалось добавить") }
            }
        }
    }

    /** Ф11: правка срока позиции — тап по чипу «⏳ N дн» в списке. */
    fun setExpiry(item: ShoppingItem, days: Int?) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || item.id.isBlank()) return
        viewModelScope.launch {
            shopping.update(m.familyId, item.copy(expiryDays = days)).fold(
                onSuccess = { haptics.tap() },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** Ошибка голосового ввода — тост в разделе. */
    fun voiceError(message: String) = ui.update { it.copy(message = message) }

    fun toggle(item: ShoppingItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            shopping.setChecked(m.familyId, item, !item.checked, m.uid).onSuccess { if (!item.checked) haptics.success() else haptics.tap() }
        }
    }

    fun openItem(item: ShoppingItem?) = ui.update { it.copy(editingItem = item) }

    /** У12 фаза 1: просмотр позиции закупки; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openItemView(item: ShoppingItem?) = ui.update { it.copy(viewingItem = item) }
    fun editItemFromView(item: ShoppingItem) = ui.update { it.copy(viewingItem = null, editingItem = item) }
    fun setCatalogOpen(open: Boolean) = ui.update { it.copy(catalogOpen = open) }

    fun saveItem(item: ShoppingItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            shopping.update(m.familyId, item).fold(
                onSuccess = { ui.update { it.copy(editingItem = null) } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось сохранить: ${e.message}") } },
            )
        }
    }

    fun deleteItem(item: ShoppingItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            shopping.delete(m.familyId, item.id).onSuccess {
                // Undo (P1-5): оптимистично удаляем, снекбар даёт откат.
                ui.update {
                    it.copy(
                        editingItem = null,
                        undoMessage = "Позиция удалена",
                        undoAction = { restoreItem(item) },
                    )
                }
            }
        }
    }

    /** Откат удаления позиции закупки (undo-снекбар). */
    private fun restoreItem(item: ShoppingItem) {
        val m = me.value ?: return
        viewModelScope.launch { shopping.add(m.familyId, item) }
    }

    private fun restorePantry(item: PantryItem, collection: String) {
        val m = me.value ?: return
        viewModelScope.launch { shopping.addPantry(m.familyId, item, collection) }
    }

    fun askClear() = ui.update { it.copy(confirmClear = true) }
    fun dismissClear() = ui.update { it.copy(confirmClear = false) }

    fun clearBought(toStock: Boolean) {
        val m = me.value ?: return
        val bought = state.value.bought
        viewModelScope.launch {
            shopping.clearChecked(m.familyId, bought, m.uid, toStock).fold(
                onSuccess = { n ->
                    haptics.success()
                    val pantryNote = if (toStock) " · разложили по запасам" else ""
                    if (toStock) {
                        ui.update { it.copy(confirmClear = false, message = "Купили $n ${plural(n, "позицию", "позиции", "позиций")}$pantryNote") }
                    } else {
                        ui.update {
                            it.copy(
                                confirmClear = false,
                                undoMessage = "Купили $n ${plural(n, "позицию", "позиции", "позиций")}",
                                undoAction = { bought.forEach { item -> restoreItem(item) } },
                            )
                        }
                    }
                },
                onFailure = { e -> ui.update { it.copy(confirmClear = false, message = "Не вышло: ${e.message}") } },
            )
        }
    }

    fun setStoreMode(on: Boolean) {
        ui.update { it.copy(storeMode = on) }
        if (on) haptics.nothingPulse() else notifier.cancel(LIVE_ID)
    }

    // ---------------- Запасы ----------------

    fun openPantry(item: PantryItem?) = ui.update { it.copy(editingPantry = item ?: PantryItem(addedByUid = me.value?.uid.orEmpty())) }

    /** У12 фаза 1: просмотр позиции запасов; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openPantryView(item: PantryItem?) = ui.update { it.copy(viewingPantry = item) }
    fun editPantryFromView(item: PantryItem) = ui.update { it.copy(viewingPantry = null, editingPantry = item) }

    /** Сортировка запасов: сразу перерисовываем и запоминаем на устройстве. */
    fun setPantrySort(sort: PantrySort) {
        ui.update { it.copy(pantrySort = sort) }
        viewModelScope.launch { localState.setPantrySort(sort.name) }
    }
    fun closePantry() = ui.update { it.copy(editingPantry = null) }

    /**
     * Ф3: сохранить позицию запасов. [fromDepartmentId] — отдел, из которого открыт редактор
     * (новая позиция пишется в [toDepartmentId]; существующая при смене отдела переносится
     * между коллекциями одной операцией movePantry).
     */
    fun savePantry(item: PantryItem, fromDepartmentId: String = state.value.stockDepartmentId, toDepartmentId: String = state.value.stockDepartmentId) {
        val m = me.value ?: return
        if (item.name.isBlank()) return
        val from = departmentById(fromDepartmentId)
        val to = departmentById(toDepartmentId)
        viewModelScope.launch {
            val r = when {
                item.id.isBlank() -> shopping.addPantry(m.familyId, item.copy(addedByUid = m.uid), to.collection).map { }
                to.id != from.id -> shopping.movePantry(m.familyId, item, from.collection, to.collection)
                else -> shopping.updatePantry(m.familyId, item, to.collection)
            }
            r.fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(editingPantry = null) } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось сохранить: ${e.message}") } },
            )
        }
    }

    /** «Закончилось» / «Съели» / «Выкинуть» — сначала спросим: в Закупки или просто удалить. */
    fun askRemovePantry(item: PantryItem) = ui.update { it.copy(removingPantry = item, editingPantry = null) }
    fun dismissRemovePantry() = ui.update { it.copy(removingPantry = null) }

    /**
     * У10 (фидбек 24.12.2026): степпер количества на строке запаса — «+/−» рядом с количеством,
     * не только «убрать полностью». Шаг — [ShoppingInput.step] (г/мл — 100, остальное — 1).
     * До нуля: если товар в Закупках — не уменьшаем, без Закупок — открываем диалог
     * «Съели/Кончилось» (тот же поток, что и кнопка строки).
     */
    fun bumpPantry(item: PantryItem, delta: Double) {
        val m = me.value ?: return
        val collection = currentDepartment().collection
        viewModelScope.launch {
            if (delta < 0) {
                // Список покупок — холодный Flow: снимок в момент действия через first() (как в У5).
                val inShopping = items.first().any { !it.checked && RecipesViewModel.sameProduct(it.name, item.name) }
                when (ShoppingInput.pantryStepDown(item.quantity, item.unit, inShopping)) {
                    ShoppingInput.StepDown.Blocked -> {
                        ui.update { it.copy(message = "«${item.name}» — в Закупках: сначала уберите оттуда") }
                        return@launch
                    }
                    ShoppingInput.StepDown.AskRemove -> {
                        askRemovePantry(item)
                        return@launch
                    }
                    ShoppingInput.StepDown.Decrease -> Unit
                }
            }
            shopping.updatePantry(m.familyId, item.copy(quantity = item.quantity + delta), collection)
                .onSuccess { haptics.tap() }
                .onFailure { e -> ui.update { it.copy(message = "Не удалось изменить количество: ${e.message}") } }
        }
    }

    /** Просто удалить из запасов (без списка покупок). */
    fun removePantry(item: PantryItem) {
        val m = me.value ?: return
        val collection = currentDepartment().collection
        viewModelScope.launch {
            shopping.deletePantry(m.familyId, item.id, collection).fold(
                onSuccess = {
                    haptics.tap()
                    ui.update {
                        it.copy(
                            editingPantry = null,
                            removingPantry = null,
                            undoMessage = "«${item.name}» удалён из запасов",
                            undoAction = { restorePantry(item, collection) },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось удалить: ${e.message}") } },
            )
        }
    }

    /** Закончилось → одной транзакцией в список покупок (и, если нужно, убрать из запасов). */
    fun pantryToShopping(item: PantryItem, removeFromPantry: Boolean) {
        val m = me.value ?: return
        val collection = currentDepartment().collection
        viewModelScope.launch {
            shopping.stockToShopping(m.familyId, item, collection, m.uid, removeFromPantry).fold(
                onSuccess = {
                    haptics.tap()
                    ui.update { it.copy(editingPantry = null, removingPantry = null, message = "«${item.name}» — в Закупках") }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    override fun onCleared() {
        notifier.cancel(LIVE_ID)
        super.onCleared()
    }

    companion object {
        const val LIVE_ID = 7_301
        const val SOON_DAYS = 3L
        /** Лекарствам срок напоминаем за месяц. */
        const val MEDS_SOON_DAYS = 30L

        fun sections(open: List<ShoppingItem>): List<ShoppingSection> =
            open.groupBy { it.category.ifBlank { ShoppingCatalog.OTHER } }
                .entries
                .sortedBy { ShoppingCatalog.order(it.key) }
                .map { (dep, list) -> ShoppingSection(ShoppingCatalog.department(dep), list.sortedBy { it.createdAt }) }

        /** Подсказки: по префиксу из истории (чаще покупаемое — первым) и из стартового каталога; без уже лежащего в списке. */
        fun suggestions(input: String, history: List<PurchaseHistoryItem>, current: List<ShoppingItem>, limit: Int = 12): List<String> {
            val q = ShoppingInput.parse(input).name.trim().lowercase()
            val inList = current.filter { !it.checked }.map { it.name.lowercase() }.toSet()
            val fromHistory = history.sortedWith(compareByDescending<PurchaseHistoryItem> { it.buyCount }.thenByDescending { it.lastBoughtAt }).map { it.name }
            val pool = (fromHistory + ShoppingCatalog.starterSuggestions).distinctBy { it.lowercase() }
            val filtered = if (q.isBlank()) pool else {
                val starts = pool.filter { it.lowercase().startsWith(q) }
                val contains = pool.filter { q.length >= 2 && !it.lowercase().startsWith(q) && it.lowercase().contains(q) }
                // Дальше — большой каталог товаров по отделам (история и частое — всегда первыми).
                (starts + contains + ShoppingCatalog.search(q, limit * 2)).distinctBy { it.lowercase() }
            }
            return filtered.filter { it.lowercase() !in inList && it.lowercase() != q }.take(limit)
        }

        /**
         * Продукты и аптечка — по сроку («Съешь меня скоро» / «Истекает» → «Свежее» / «Годно» → «Без срока»);
         * бытовая химия — по отделам каталога (срока у порошка обычно нет).
         */
        fun pantrySections(
            items: List<PantryItem>,
            today: LocalDate,
            departmentId: String = "food",
            sort: PantrySort = PantrySort.EXPIRY,
        ): List<PantrySection> {
            fun byDepartment(): List<PantrySection> =
                items.groupBy { it.category.ifBlank { ShoppingCatalog.OTHER } }
                    .entries.sortedBy { ShoppingCatalog.order(it.key) }
                    .map { (dep, list) -> PantrySection("${ShoppingCatalog.department(dep).emoji} $dep", false, list.sortedBy { it.name.lowercase() }) }

            when (sort) {
                PantrySort.NAME ->
                    return if (items.isEmpty()) emptyList()
                    else listOf(PantrySection("По алфавиту", false, items.sortedBy { it.name.lowercase() }))
                PantrySort.DEPARTMENT -> return byDepartment()
                PantrySort.EXPIRY -> if (departmentId == "household") return byDepartment()
            }
            val soon = mutableListOf<PantryItem>()
            val fresh = mutableListOf<PantryItem>()
            val noDate = mutableListOf<PantryItem>()
            items.forEach { p ->
                val d = p.expiresOn
                when {
                    d == null -> noDate += p
                    !d.isAfter(today.plusDays(if (departmentId == "meds") MEDS_SOON_DAYS else SOON_DAYS)) -> soon += p
                    else -> fresh += p
                }
            }
            val meds = departmentId == "meds"
            return buildList {
                if (soon.isNotEmpty()) add(PantrySection(if (meds) "Срок истекает" else "Съешь меня скоро", true, soon.sortedBy { it.expiresAt }))
                if (fresh.isNotEmpty()) add(PantrySection(if (meds) "Годно" else "Свежее", false, fresh.sortedBy { it.expiresAt }))
                if (noDate.isNotEmpty()) add(PantrySection("Без срока", false, noDate.sortedBy { it.name.lowercase() }))
            }
        }

        fun plural(n: Int, one: String, few: String, many: String): String {
            val n10 = n % 10
            val n100 = n % 100
            return when {
                n10 == 1 && n100 != 11 -> one
                n10 in 2..4 && n100 !in 12..14 -> few
                else -> many
            }
        }

        fun dayMillis(date: LocalDate): Long = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** «сегодня», «завтра», «через 3 дня», «просрочено 2 дня». */
        fun expiryLabel(expiresOn: LocalDate, today: LocalDate): String {
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, expiresOn)
            return when {
                days < 0 -> "просрочено ${-days} ${plural((-days).toInt(), "день", "дня", "дней")}"
                days == 0L -> "до сегодня"
                days == 1L -> "до завтра"
                days <= 14 -> "ещё $days ${plural(days.toInt(), "день", "дня", "дней")}"
                else -> "до ${Dates.human(Dates.toIso(expiresOn))}"
            }
        }
    }
}
