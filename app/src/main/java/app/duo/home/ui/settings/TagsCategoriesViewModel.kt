package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.CustomStockDepartment
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.KitchenSettings
import app.duo.home.data.model.StockDepartment
import app.duo.home.data.model.StockDepartmentOverride
import app.duo.home.data.model.StockDepartments
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskTemplate
import app.duo.home.data.model.TaskTags
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.KitchenRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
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

/**
 * П.3: чистые операции над словарём тегов — тестируются на JVM без Android/Firestore.
 */
object TagOps {
    /**
     * Нормализация ввода: обрезка, снятие ведущего `#`, нижний регистр, схлопывание пробелов,
     * длина ≤32. Пустой/сплошной пробел → null (ввод отклоняется).
     */
    fun normalize(raw: String): String? = raw.trim()
        .removePrefix("#").trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")
        .take(32)
        .takeIf { it.isNotBlank() }

    /** Переименование по значению (case-insensitive), без дублей в результате. */
    fun rename(tags: List<String>, from: String, to: String): List<String> =
        tags.map { if (it.equals(from, true)) to else it }.distinct()

    /**
     * У6: поиск по тегам — подстрока без учёта регистра; пустой запрос → весь список.
     * Возвращает пары «индекс → тег»: индекс исходный, чтобы переупорядочивание
     * ([move]) работало по полному списку, даже когда показана только часть.
     */
    fun search(tags: List<String>, query: String): List<IndexedValue<String>> {
        val q = query.trim()
        return tags.withIndex().filter { (_, tag) -> q.isEmpty() || tag.contains(q, ignoreCase = true) }
    }

    /** Сдвиг тега на [delta] позиций (порядок П.3). Выход за границы списка = без изменений. */
    fun move(tags: List<String>, index: Int, delta: Int): List<String> {
        val target = index + delta
        if (index !in tags.indices || target !in tags.indices) return tags
        val list = tags.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        return list
    }
}

/**
 * Чистые операции над своими категориями трат — тестируются на JVM (по образцу [TagOps]).
 * Возвращают **новые** настройки и не трогают остальные поля документа
 * (тарифы, бюджет, лимиты, закреплённые) — регрессия Б1: операция не должна затирать документ.
 */
object CategoryOps {
    /**
     * Добавление: новая категория уходит в хвост списка, существующие сохраняются.
     * `null` — имя пустое или занято (встроенное/своё, без учёта регистра).
     */
    fun add(settings: FinanceSettings, name: String, emoji: String): FinanceSettings? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val taken = ExpenseCategories.ALL.any { it.name.equals(clean, true) } ||
            settings.customCategories.any { it.name.equals(clean, true) }
        if (taken) return null
        return settings.copy(
            customCategories = settings.customCategories +
                ExpenseCategories.CustomCategory(clean, emoji.ifBlank { "💸" }),
        )
    }

    /**
     * Переименование: меняет **только** целевую категорию, остальные и поля настроек сохраняются.
     * `null` — новое имя пустое или занято другой категорией. Лимит переезжает на новое имя.
     */
    fun rename(settings: FinanceSettings, oldName: String, newName: String, emoji: String): FinanceSettings? {
        val clean = newName.trim()
        if (clean.isEmpty()) return null
        val clash = ExpenseCategories.ALL.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) } ||
            settings.customCategories.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) }
        if (clash) return null
        return migrateSubcategoryKeys(
            settings.copy(
                customCategories = settings.customCategories.map {
                    if (it.name == oldName) ExpenseCategories.CustomCategory(clean, emoji.ifBlank { it.emoji }) else it
                },
                categoryLimits = migrateLimitKey(settings.categoryLimits, oldName, clean),
            ),
            oldName, clean,
        )
    }

    /** Удаление: убирает из списка только [name] (+ её подкатегории и их лимиты); остальные поля сохраняются. */
    fun remove(settings: FinanceSettings, name: String): FinanceSettings = settings.copy(
        customCategories = settings.customCategories.filterNot { it.name == name },
        customSubcategories = settings.customSubcategories.filterKeys { !it.equals(name, true) },
        hiddenSubcategories = settings.hiddenSubcategories.filterKeys { !it.equals(name, true) },
        renamedSubcategories = settings.renamedSubcategories.filterKeys { !it.equals(name, true) },
        subcategoryLimits = settings.subcategoryLimits.filterKeys { !it.substringBefore('/').equals(name, true) },
    )

    // ---------------- У4 (фидбек 24.12): встроенные категории ----------------

    /** Убрать встроенную из списка: имя → [FinanceSettings.hiddenCategories]; история трат сохраняется. */
    fun hide(settings: FinanceSettings, name: String): FinanceSettings =
        if (settings.hiddenCategories.any { it.equals(name, true) }) settings
        else settings.copy(hiddenCategories = settings.hiddenCategories + name)

    /** Правка эмодзи встроенной: название и история не трогаются, значение → [FinanceSettings.builtinEmoji]. */
    fun setBuiltinEmoji(settings: FinanceSettings, name: String, emoji: String): FinanceSettings =
        settings.copy(builtinEmoji = settings.builtinEmoji + (name to emoji.ifBlank { "💸" }))

    /**
     * Переименование встроенной: убрать её из списка + завести свою с тем же именем-правилом,
     * что и для своих (лимит переезжает, устаревшая правка эмодзи снимается).
     * `null` — новое имя пустое или занято другой категорией (встроенной, в т.ч. убранной, или своей).
     */
    fun renameBuiltin(settings: FinanceSettings, oldName: String, newName: String, emoji: String): FinanceSettings? {
        val clean = newName.trim()
        if (clean.isEmpty()) return null
        val clash = ExpenseCategories.ALL.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) } ||
            settings.customCategories.any { it.name.equals(clean, true) }
        if (clash) return null
        return migrateSubcategoryKeys(
            settings.copy(
                hiddenCategories = settings.hiddenCategories.filterNot { it.equals(oldName, true) } + oldName,
                customCategories = settings.customCategories + ExpenseCategories.CustomCategory(clean, emoji.ifBlank { "💸" }),
                builtinEmoji = settings.builtinEmoji.filterKeys { !it.equals(oldName, true) },
                categoryLimits = migrateLimitKey(settings.categoryLimits, oldName, clean),
            ),
            oldName, clean,
        )
    }

    /** Лимит категории переезжает на новое имя (без учёта регистра); нет ключа — карта не меняется. */
    private fun migrateLimitKey(limits: Map<String, Double>, oldName: String, newName: String): Map<String, Double> {
        val key = limits.keys.firstOrNull { it.equals(oldName, true) } ?: return limits
        return (limits - key) + (newName to limits.getValue(key))
    }

    // ---------------- Ф2: подкатегории ----------------

    /** Лимит подкатегории переезжает на новое имя («Родитель/Старая» → «Родитель/Новая»). */
    private fun migrateSubLimitKey(limits: Map<String, Double>, parent: String, oldSub: String, newSub: String): Map<String, Double> {
        val key = ExpenseCategories.subLimitKey(parent, oldSub)
        val actual = limits.keys.firstOrNull { it.equals(key, true) } ?: return limits
        return (limits - actual) + (ExpenseCategories.subLimitKey(parent, newSub) to limits.getValue(actual))
    }

    /**
     * Ф2: при переименовании родителя ключи всех карт подкатегорий и префиксы ключей
     * лимитов переезжают на новое имя (исходные имена встроенных не трогаем).
     */
    private fun migrateSubcategoryKeys(settings: FinanceSettings, oldParent: String, newParent: String): FinanceSettings {
        fun <T> Map<String, T>.renameParentKey(): Map<String, T> {
            val key = keys.firstOrNull { it.equals(oldParent, true) } ?: return this
            return (this - key) + (newParent to getValue(key))
        }
        val limits = settings.subcategoryLimits.entries.associate { (k, v) ->
            val parentPart = k.substringBefore('/')
            if (parentPart.equals(oldParent, true)) {
                ExpenseCategories.subLimitKey(newParent, k.substringAfter('/')) to v
            } else k to v
        }
        return settings.copy(
            customSubcategories = settings.customSubcategories.renameParentKey(),
            hiddenSubcategories = settings.hiddenSubcategories.renameParentKey(),
            renamedSubcategories = settings.renamedSubcategories.renameParentKey(),
            subcategoryLimits = limits,
        )
    }

    /**
     * Ф2: добавить свою подкатегорию родителю.
     * `null` — имя недопустимо (пустое, с «/» или «›») или уже занято эффективной подкатегорией.
     */
    fun addSubcategory(settings: FinanceSettings, parent: String, name: String): FinanceSettings? {
        val clean = name.trim()
        if (!ExpenseCategories.isValidSubName(clean)) return null
        if (ExpenseCategories.subcategoriesOf(parent, settings).any { it.name.equals(clean, true) }) return null
        val key = settings.customSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: parent
        val list = settings.customSubcategories[key].orEmpty()
        return settings.copy(customSubcategories = settings.customSubcategories + (key to (list + clean)))
    }

    /**
     * Ф2: переименовать подкатегорию. Встроенная — записью в renamedSubcategories
     * (originName сохраняется, keywords остаются); своя — правкой списка.
     * Лимит подкатегории переезжает на новое имя. `null` — недопустимое/занятое имя.
     */
    fun renameSubcategory(settings: FinanceSettings, parent: String, originName: String, isBuiltin: Boolean, newName: String): FinanceSettings? {
        val clean = newName.trim()
        if (!ExpenseCategories.isValidSubName(clean)) return null
        val effective = ExpenseCategories.subcategoriesOf(parent, settings)
        val target = effective.firstOrNull { it.originName.equals(originName, true) } ?: return null
        if (effective.any { !it.originName.equals(originName, true) && it.name.equals(clean, true) }) return null
        val limits = migrateSubLimitKey(settings.subcategoryLimits, parent, target.name, clean)
        return if (isBuiltin) {
            val key = settings.renamedSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: parent
            val renames = settings.renamedSubcategories[key].orEmpty()
            settings.copy(
                renamedSubcategories = settings.renamedSubcategories + (key to (renames + (originName to clean))),
                subcategoryLimits = limits,
            )
        } else {
            val key = settings.customSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: parent
            val list = settings.customSubcategories[key].orEmpty().map { if (it.equals(originName, true)) clean else it }
            settings.copy(
                customSubcategories = settings.customSubcategories + (key to list),
                subcategoryLimits = limits,
            )
        }
    }

    /**
     * Ф2: убрать подкатегорию. Встроенная — скрыть (hiddenSubcategories, можно восстановить);
     * своя — убрать из списка. Лимит подкатегории снимается; траты сохраняют имя.
     */
    fun removeSubcategory(settings: FinanceSettings, parent: String, originName: String, isBuiltin: Boolean): FinanceSettings {
        val effective = ExpenseCategories.subcategoriesOf(parent, settings)
            .firstOrNull { it.originName.equals(originName, true) }
        val limits = if (effective != null) {
            settings.subcategoryLimits - ExpenseCategories.subLimitKey(parent, effective.name)
        } else settings.subcategoryLimits
        return if (isBuiltin) {
            val key = settings.hiddenSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: parent
            val list = settings.hiddenSubcategories[key].orEmpty()
            if (list.any { it.equals(originName, true) }) settings.copy(subcategoryLimits = limits)
            else settings.copy(hiddenSubcategories = settings.hiddenSubcategories + (key to (list + originName)), subcategoryLimits = limits)
        } else {
            val key = settings.customSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: parent
            val list = settings.customSubcategories[key].orEmpty().filterNot { it.equals(originName, true) }
            val next = if (list.isEmpty()) settings.customSubcategories - key else settings.customSubcategories + (key to list)
            settings.copy(customSubcategories = next, subcategoryLimits = limits)
        }
    }

    /** Ф2: восстановить скрытую встроенную подкатегорию. */
    fun restoreSubcategory(settings: FinanceSettings, parent: String, originName: String): FinanceSettings {
        val key = settings.hiddenSubcategories.keys.firstOrNull { it.equals(parent, true) } ?: return settings
        val list = settings.hiddenSubcategories[key].orEmpty().filterNot { it.equals(originName, true) }
        val next = if (list.isEmpty()) settings.hiddenSubcategories - key else settings.hiddenSubcategories + (key to list)
        return settings.copy(hiddenSubcategories = next)
    }
}

/**
 * «Управление» (У8; П.3 «Категории и теги»):
 *  - словарь тегов задач ([FamilyRepository.saveTaskTags], семейный doc `Family.taskTags`),
 *    переименование/удаление мигрируют задачи и шаблоны ([TaskRepository.renameTag]/[removeTag]);
 *  - CRUD финансовых категорий: встроенные и свои правятся одинаково (У4: правка эмодзи/названия
 *    и скрытие через [FinanceSettings.hiddenCategories]/[builtinEmoji]), свои — через
 *    [FinanceSettings.customCategories] (перенос «своя категория» из редактора трат),
 *    переименование переносит историю трат и лимит.
 */
/** Ф3: чистые операции над отделами запасов (настройки кухни) — тестируются на JVM. */
object DepartmentOps {
    private fun titleTaken(settings: KitchenSettings, title: String, exceptId: String? = null): Boolean =
        StockDepartments.effective(settings).any { it.id != exceptId && it.title.equals(title, true) }

    /** Добавить свой отдел (id генерирует вызывающий — стабилен на всю жизнь отдела). `null` — пустое/занятое имя. */
    fun addCustom(settings: KitchenSettings, id: String, title: String, emoji: String): KitchenSettings? {
        val clean = title.trim()
        if (clean.isEmpty() || id.isBlank() || titleTaken(settings, clean)) return null
        if (StockDepartments.effective(settings).any { it.id == id }) return null
        return settings.copy(
            customDepartments = settings.customDepartments +
                CustomStockDepartment(id, clean, emoji.ifBlank { "📦" }),
        )
    }

    /** Переименовать встроенный отдел: правка только отображения (id и коллекция не меняются). */
    fun renameBuiltin(settings: KitchenSettings, id: String, title: String, emoji: String): KitchenSettings? {
        val clean = title.trim()
        if (clean.isEmpty() || titleTaken(settings, clean, exceptId = id)) return null
        val cur = settings.builtinOverrides[id] ?: StockDepartmentOverride()
        return settings.copy(
            builtinOverrides = settings.builtinOverrides +
                (id to StockDepartmentOverride(title = clean, emoji = emoji.ifBlank { cur.emoji })),
        )
    }

    /** Переименовать свой отдел: только имя/эмодзи в настройках (коллекция выводится из id). */
    fun renameCustom(settings: KitchenSettings, id: String, title: String, emoji: String): KitchenSettings? {
        val clean = title.trim()
        if (clean.isEmpty() || titleTaken(settings, clean, exceptId = id)) return null
        if (settings.customDepartments.none { it.id == id }) return null
        return settings.copy(
            customDepartments = settings.customDepartments.map {
                if (it.id == id) it.copy(title = clean, emoji = emoji.ifBlank { it.emoji }) else it
            },
        )
    }

    /** Убрать свой отдел из справочника (вызывающий обязан проверить, что отдел пуст). */
    fun removeCustom(settings: KitchenSettings, id: String): KitchenSettings =
        settings.copy(customDepartments = settings.customDepartments.filterNot { it.id == id })
}

@HiltViewModel
class TagsCategoriesViewModel @Inject constructor(
    private val kitchen: KitchenRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
) : ViewModel() {

    data class TagsUiState(
        val loading: Boolean = true,
        /** Словарь тегов в порядке подсказок (null у семьи = базовый набор). */
        val tags: List<String> = emptyList(),
        /** Тег → число задач/шаблонов с ним (для строк «в использовании»). */
        val usedTags: Map<String, Int> = emptyMap(),
        /** Категория трат → число трат (для строк своих категорий). */
        val categoryCounts: Map<String, Int> = emptyMap(),
        /** У4: встроенные категории списка (без убранных, с правками эмодзи). */
        val builtins: List<ExpenseCategories.Category> = emptyList(),
        val customCategories: List<ExpenseCategories.CustomCategory> = emptyList(),
        /** Ф2: настройки финансов целиком — экран считает эффективные подкатегории. */
        val financeSettings: FinanceSettings = FinanceSettings(),
        /** Ф3: настройки кухни (отделы запасов: правки встроенных + свои). */
        val kitchenSettings: KitchenSettings = KitchenSettings(),
        val message: String? = null,
        /** У5: снекбар «… · Отменить» (в стиле P1-5 в задачах) — откат последнего удаления. */
        val undoMessage: String? = null,
        val undoAction: (() -> Unit)? = null,
        // --- диалоги ---
        val renameTagFrom: String? = null,
        val deleteTag: String? = null,
        val addCategoryOpen: Boolean = false,
        val renameCategory: ExpenseCategories.CustomCategory? = null,
        val deleteCategory: ExpenseCategories.CustomCategory? = null,
        // --- Ф2: диалоги подкатегорий ---
        val addSubcategoryParent: String? = null,
        val renameSubcategory: SubTarget? = null,
        val deleteSubcategory: SubTarget? = null,
        // --- Ф3: диалоги отделов запасов ---
        val addDepartmentOpen: Boolean = false,
        val renameDepartment: StockDepartment? = null,
        val deleteDepartment: StockDepartment? = null,
    )

    /** Ф2: цель действий над подкатегорией (родитель + исходное/эффективное имя + тип). */
    data class SubTarget(val parent: String, val originName: String, val effectiveName: String, val builtin: Boolean)

    private data class Transient(
        val message: String? = null,
        val undoMessage: String? = null,
        val undoAction: (() -> Unit)? = null,
        val renameTagFrom: String? = null,
        val deleteTag: String? = null,
        val addCategoryOpen: Boolean = false,
        val renameCategory: ExpenseCategories.CustomCategory? = null,
        val deleteCategory: ExpenseCategories.CustomCategory? = null,
        val addSubcategoryParent: String? = null,
        val renameSubcategory: SubTarget? = null,
        val deleteSubcategory: SubTarget? = null,
        val addDepartmentOpen: Boolean = false,
        val renameDepartment: StockDepartment? = null,
        val deleteDepartment: StockDepartment? = null,
    )

    private val transient = MutableStateFlow(Transient())

    private val me = userRepository.observeMe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private val familyId: String? get() = me.value?.familyId?.takeUnless { it.isBlank() }

    private val family = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId)
    }
    private val taskList = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else tasks.observeTasks(m!!.familyId)
    }
    private val templateList = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else tasks.observeTemplates(m!!.familyId)
    }
    private val expenses = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else finance.observeExpenses(m!!.familyId)
    }
    private val settings = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(FinanceSettings()) else finance.observeSettings(m!!.familyId)
    }
    private val kitchenSettingsFlow = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(KitchenSettings()) else kitchen.observeSettings(m!!.familyId)
    }

    private val financeData = combine(expenses, settings) { e, s -> e to s }

    val state: StateFlow<TagsUiState> = combine(family, taskList, templateList, financeData, transient) { f, ts, tpls, fin, tr ->
        val used = (ts.flatMap { it.tags } + tpls.flatMap { it.tags }).groupingBy { it }.eachCount()
        TagsUiState(
            loading = false,
            // null у документа = словарь не задан → базовый набор; пустой список = «удалили всё».
            tags = f?.taskTags ?: TaskTags.BASE,
            usedTags = used,
            categoryCounts = fin.first.groupingBy { it.category }.eachCount(),
            builtins = ExpenseCategories.visibleBuiltins(fin.second),
            customCategories = fin.second.customCategories,
            financeSettings = fin.second,
            message = tr.message,
            undoMessage = tr.undoMessage,
            undoAction = tr.undoAction,
            renameTagFrom = tr.renameTagFrom,
            deleteTag = tr.deleteTag,
            addCategoryOpen = tr.addCategoryOpen,
            renameCategory = tr.renameCategory,
            deleteCategory = tr.deleteCategory,
            addSubcategoryParent = tr.addSubcategoryParent,
            renameSubcategory = tr.renameSubcategory,
            deleteSubcategory = tr.deleteSubcategory,
            addDepartmentOpen = tr.addDepartmentOpen,
            renameDepartment = tr.renameDepartment,
            deleteDepartment = tr.deleteDepartment,
        )
    }.combine(kitchenSettingsFlow) { uiState, ks -> uiState.copy(kitchenSettings = ks) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TagsUiState())

    fun consumeMessage() {
        transient.update { it.copy(message = null) }
    }

    fun consumeUndo() {
        transient.update { it.copy(undoMessage = null, undoAction = null) }
    }

    // ------------------------------------------------------------------ теги задач

    private fun persistTags(next: List<String>) {
        val fid = familyId ?: return
        viewModelScope.launch {
            familyRepository.saveTaskTags(fid, next).fold(
                onSuccess = {},
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun addTag(raw: String) {
        val name = TagOps.normalize(raw) ?: return
        val cur = state.value.tags
        if (cur.any { it.equals(name, true) }) {
            transient.update { it.copy(message = "Тег «$name» уже есть") }
            return
        }
        persistTags(cur + name)
    }

    fun openRenameTag(tag: String) {
        transient.update { it.copy(renameTagFrom = tag) }
    }

    fun closeRenameTag() {
        transient.update { it.copy(renameTagFrom = null) }
    }

    /** Переименование: словарь + миграция задач и шаблонов (обе операции независимы). */
    fun renameTag(to: String) {
        val from = transient.value.renameTagFrom ?: return
        val name = TagOps.normalize(to) ?: return
        if (name.equals(from, true)) {
            closeRenameTag()
            return
        }
        val cur = state.value.tags
        if (cur.any { it.equals(name, true) && !it.equals(from, true) }) {
            transient.update { it.copy(message = "Тег «$name» уже есть") }
            return
        }
        persistTags(TagOps.rename(cur, from, name))
        val fid = familyId ?: return
        viewModelScope.launch {
            tasks.renameTag(fid, from, name).fold(
                onSuccess = { n ->
                    transient.update { it.copy(renameTagFrom = null, message = "«$from» → «$name» · обновлено записей: $n") }
                },
                onFailure = { e ->
                    transient.update { it.copy(renameTagFrom = null, message = "Словарь обновлён, задачи не тронуты: ${e.message}") }
                },
            )
        }
    }

    fun openDeleteTag(tag: String) {
        transient.update { it.copy(deleteTag = tag) }
    }

    fun closeDeleteTag() {
        transient.update { it.copy(deleteTag = null) }
    }

    fun confirmDeleteTag() {
        val tag = transient.value.deleteTag ?: return
        val fid = familyId ?: return
        viewModelScope.launch {
            // У5: снимки до удаления — словарь (с порядком) и затронутые задачи/шаблоны
            // для отмены. taskList/templateList — холодные потоки, читаем через first().
            val dictSnapshot = state.value.tags
            val affectedTasks = taskList.first().filter { t -> t.tags.any { it.equals(tag, true) } }
            val affectedTemplates = templateList.first().filter { t -> t.tags.any { it.equals(tag, true) } }
            persistTags(dictSnapshot.filterNot { it.equals(tag, true) })
            tasks.removeTag(fid, tag).fold(
                onSuccess = { n ->
                    transient.update {
                        it.copy(
                            deleteTag = null,
                            undoMessage = "Тег «$tag» убран из записей: $n",
                            undoAction = { restoreTag(fid, dictSnapshot, affectedTasks, affectedTemplates) },
                        )
                    }
                },
                onFailure = { e ->
                    transient.update { it.copy(deleteTag = null, message = "Словарь обновлён, задачи не тронуты: ${e.message}") }
                },
            )
        }
    }

    /** У5: откат удаления тега — словарь + метки в затронутых задачах и шаблонах. */
    private fun restoreTag(fid: String, dict: List<String>, tasksSnap: List<Task>, templatesSnap: List<TaskTemplate>) {
        viewModelScope.launch {
            var ok = true
            familyRepository.saveTaskTags(fid, dict).onFailure { ok = false }
            for (t in tasksSnap) tasks.update(fid, t).onFailure { ok = false }
            for (tp in templatesSnap) tasks.saveTemplate(fid, tp).onFailure { ok = false }
            transient.update {
                it.copy(
                    undoMessage = null,
                    undoAction = null,
                    message = if (ok) "Тег восстановлен" else "Восстановлено не всё — проверьте задачи",
                )
            }
        }
    }

    /** Порядок словаря (П.3): влияет на хвост подсказок в редакторе задач. */
    fun moveTag(index: Int, delta: Int) {
        persistTags(TagOps.move(state.value.tags, index, delta))
    }

    // -------------------------------------------------------- категории трат

    fun openAddCategory() {
        transient.update { it.copy(addCategoryOpen = true) }
    }

    fun closeAddCategory() {
        transient.update { it.copy(addCategoryOpen = false) }
    }

    fun addCategory(name: String, emoji: String) {
        val fid = familyId ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            // Б1: настройки читаем в момент записи. Прежняя StateFlow-обёртка (settingsNow)
            // никем не собиралась и всегда отдавала пустой документ — новая категория
            // затирала старые, а тарифы/бюджет/лимиты/закреплённые сбрасывались в ноль.
            val updated = CategoryOps.add(settings.first(), clean, emoji)
            if (updated == null) {
                transient.update { it.copy(message = "Категория «$clean» уже есть", addCategoryOpen = false) }
                return@launch
            }
            finance.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(addCategoryOpen = false, message = "Категория «$clean» добавлена") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openRenameCategory(category: ExpenseCategories.CustomCategory) {
        transient.update { it.copy(renameCategory = category) }
    }

    fun closeRenameCategory() {
        transient.update { it.copy(renameCategory = null) }
    }

    /** Переименование категории: настройки + перенос истории трат на новое имя.
     *  У4: встроенная правится так же — только эмодзи (overlay) или переименование
     *  с превращением в свою (скрытие встроенной + перенос истории и лимита).
     */
    fun renameCategory(newName: String, emoji: String) {
        val old = transient.value.renameCategory ?: return
        val fid = familyId ?: return
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            // Б1: свежее чтение настроек и трат перед записью (см. addCategory).
            val current = settings.first()
            val isBuiltin = ExpenseCategories.ALL.any { it.name.equals(old.name, true) }
            val updated = when {
                isBuiltin && clean.equals(old.name, true) -> CategoryOps.setBuiltinEmoji(current, old.name, emoji)
                isBuiltin -> CategoryOps.renameBuiltin(current, old.name, clean, emoji)
                else -> CategoryOps.rename(current, old.name, clean, emoji)
            }
            if (updated == null) {
                transient.update { it.copy(message = "Категория «$clean» уже есть") }
                return@launch
            }
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    var migrated = 0
                    // История переносится только при смене названия (правка эмодзи её не трогает).
                    if (!clean.equals(old.name, true)) {
                        for (e in expenses.first()) {
                            if (e.category.equals(old.name, true)) {
                                finance.updateExpense(fid, e.copy(category = clean)).onSuccess { migrated++ }
                            }
                        }
                    }
                    transient.update {
                        it.copy(renameCategory = null, message = "Категория обновлена · трат перенесено: $migrated")
                    }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openDeleteCategory(category: ExpenseCategories.CustomCategory) {
        transient.update { it.copy(deleteCategory = category) }
    }

    fun closeDeleteCategory() {
        transient.update { it.copy(deleteCategory = null) }
    }

    /** Удаление: своя — убирается из справочника; встроенная (У4) — скрывается ([CategoryOps.hide]).
     *  Траты сохраняют своё название (в списке отображаются с дефолтным 💸) — история не переписывается.
     */
    fun confirmDeleteCategory() {
        val cat = transient.value.deleteCategory ?: return
        val fid = familyId ?: return
        viewModelScope.launch {
            // Б1: свежее чтение настроек перед записью — удаление не должно затирать документ.
            val current = settings.first()
            val isBuiltin = ExpenseCategories.ALL.any { it.name.equals(cat.name, true) }
            val updated = if (isBuiltin) CategoryOps.hide(current, cat.name) else CategoryOps.remove(current, cat.name)
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    // У5: откат — возврат снимка настроек (правки после удаления не сохранятся).
                    transient.update {
                        it.copy(
                            deleteCategory = null,
                            undoMessage = "Категория «${cat.name}» убрана · траты сохранят название",
                            undoAction = {
                                viewModelScope.launch {
                                    finance.saveSettings(fid, current).fold(
                                        onSuccess = {
                                            transient.update {
                                                it.copy(
                                                    undoMessage = null,
                                                    undoAction = null,
                                                    message = "Категория «${cat.name}» восстановлена",
                                                )
                                            }
                                        },
                                        onFailure = { e ->
                                            transient.update {
                                                it.copy(undoMessage = null, undoAction = null, message = "Не восстановить: ${e.message}")
                                            }
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    // -------------------------------------------------------- Ф2: подкатегории трат

    fun openAddSubcategory(parent: String) {
        transient.update { it.copy(addSubcategoryParent = parent) }
    }

    fun closeAddSubcategory() {
        transient.update { it.copy(addSubcategoryParent = null) }
    }

    fun addSubcategory(name: String) {
        val parent = transient.value.addSubcategoryParent ?: return
        val fid = familyId ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = CategoryOps.addSubcategory(settings.first(), parent, clean)
            if (updated == null) {
                transient.update { it.copy(message = "Такую подкатегорию нельзя добавить (пустое/занятое имя или запрещённые символы)", addSubcategoryParent = null) }
                return@launch
            }
            finance.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(addSubcategoryParent = null, message = "Подкатегория «$clean» добавлена") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openRenameSubcategory(target: SubTarget) {
        transient.update { it.copy(renameSubcategory = target) }
    }

    fun closeRenameSubcategory() {
        transient.update { it.copy(renameSubcategory = null) }
    }

    /** Ф2: переименование подкатегории — настройки + перенос трат и лимита на новое имя (как категории У4). */
    fun renameSubcategory(newName: String) {
        val target = transient.value.renameSubcategory ?: return
        val fid = familyId ?: return
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = CategoryOps.renameSubcategory(settings.first(), target.parent, target.originName, target.builtin, clean)
            if (updated == null) {
                transient.update { it.copy(message = "Такое имя нельзя: пустое, занято или содержит запрещённые символы") }
                return@launch
            }
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    var migrated = 0
                    if (!clean.equals(target.effectiveName, true)) {
                        for (e in expenses.first()) {
                            if (e.category.equals(target.parent, true) && e.subcategory.equals(target.effectiveName, true)) {
                                finance.updateExpense(fid, e.copy(subcategory = clean)).onSuccess { migrated++ }
                            }
                        }
                    }
                    transient.update {
                        it.copy(renameSubcategory = null, message = "Подкатегория обновлена · трат перенесено: $migrated")
                    }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openDeleteSubcategory(target: SubTarget) {
        transient.update { it.copy(deleteSubcategory = target) }
    }

    fun closeDeleteSubcategory() {
        transient.update { it.copy(deleteSubcategory = null) }
    }

    /** Ф2: убрать подкатегорию: встроенную скрываем (можно восстановить), свою — удаляем из справочника. */
    fun confirmDeleteSubcategory() {
        val target = transient.value.deleteSubcategory ?: return
        val fid = familyId ?: return
        viewModelScope.launch {
            val updated = CategoryOps.removeSubcategory(settings.first(), target.parent, target.originName, target.builtin)
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    transient.update {
                        it.copy(
                            deleteSubcategory = null,
                            message = if (target.builtin) "Подкатегория «${target.effectiveName}» скрыта · траты сохранят название"
                            else "Подкатегория «${target.effectiveName}» убрана · траты сохранят название",
                        )
                    }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    /** Ф2: восстановить скрытую встроенную подкатегорию. */
    fun restoreSubcategory(parent: String, originName: String) {
        val fid = familyId ?: return
        viewModelScope.launch {
            val updated = CategoryOps.restoreSubcategory(settings.first(), parent, originName)
            finance.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(message = "Подкатегория возвращена") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    // -------------------------------------------------------- Ф3: отделы запасов

    fun openAddDepartment() {
        transient.update { it.copy(addDepartmentOpen = true) }
    }

    fun closeAddDepartment() {
        transient.update { it.copy(addDepartmentOpen = false) }
    }

    /** Ф3: свой отдел — новая коллекция `stock_<id>`; id генерируется один раз и стабилен. */
    fun addDepartment(name: String, emoji: String) {
        val fid = familyId ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = java.util.UUID.randomUUID().toString().substring(0, 12)
            val updated = DepartmentOps.addCustom(kitchenSettingsFlow.first(), id, clean, emoji)
            if (updated == null) {
                transient.update { it.copy(message = "Отдел «$clean» уже есть", addDepartmentOpen = false) }
                return@launch
            }
            kitchen.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(addDepartmentOpen = false, message = "Отдел «$clean» добавлен") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openRenameDepartment(department: StockDepartment) {
        transient.update { it.copy(renameDepartment = department) }
    }

    fun closeRenameDepartment() {
        transient.update { it.copy(renameDepartment = null) }
    }

    /** Ф3: переименование отдела — только настройки (id и коллекция не меняются, позиции не трогаем). */
    fun saveRenamedDepartment(name: String, emoji: String) {
        val dept = transient.value.renameDepartment ?: return
        val fid = familyId ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val current = kitchenSettingsFlow.first()
            val updated = if (dept.builtinKind != null) {
                DepartmentOps.renameBuiltin(current, dept.id, clean, emoji)
            } else {
                DepartmentOps.renameCustom(current, dept.id, clean, emoji)
            }
            if (updated == null) {
                transient.update { it.copy(message = "Отдел «$clean» уже есть") }
                return@launch
            }
            kitchen.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(renameDepartment = null, message = "Отдел обновлён") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun openDeleteDepartment(department: StockDepartment) {
        transient.update { it.copy(deleteDepartment = department) }
    }

    fun closeDeleteDepartment() {
        transient.update { it.copy(deleteDepartment = null) }
    }

    /** Ф3: удалить свой отдел можно только пустым — непустой отдел блокируем с объяснением. */
    fun confirmDeleteDepartment() {
        val dept = transient.value.deleteDepartment ?: return
        if (dept.builtinKind != null) return
        val fid = familyId ?: return
        viewModelScope.launch {
            val notEmpty = kitchen.pantryCollectionNotEmpty(fid, dept.collection).getOrElse { true }
            if (notEmpty) {
                transient.update {
                    it.copy(
                        deleteDepartment = null,
                        message = "В отделе «${dept.title}» ещё есть позиции — сначала перенесите или удалите их",
                    )
                }
                return@launch
            }
            val updated = DepartmentOps.removeCustom(kitchenSettingsFlow.first(), dept.id)
            kitchen.saveSettings(fid, updated).fold(
                onSuccess = { transient.update { it.copy(deleteDepartment = null, message = "Отдел «${dept.title}» удалён") } },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }
}
