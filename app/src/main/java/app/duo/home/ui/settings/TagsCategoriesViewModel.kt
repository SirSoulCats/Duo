package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.TaskTags
import app.duo.home.domain.repository.FamilyRepository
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
     * `null` — новое имя пустое или занято другой категорией.
     */
    fun rename(settings: FinanceSettings, oldName: String, newName: String, emoji: String): FinanceSettings? {
        val clean = newName.trim()
        if (clean.isEmpty()) return null
        val clash = ExpenseCategories.ALL.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) } ||
            settings.customCategories.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) }
        if (clash) return null
        return settings.copy(
            customCategories = settings.customCategories.map {
                if (it.name == oldName) ExpenseCategories.CustomCategory(clean, emoji.ifBlank { it.emoji }) else it
            },
        )
    }

    /** Удаление: убирает из списка только [name]; остальные категории и поля настроек сохраняются. */
    fun remove(settings: FinanceSettings, name: String): FinanceSettings = settings.copy(
        customCategories = settings.customCategories.filterNot { it.name == name },
    )
}

/**
 * П.3 «Категории и теги»:
 *  - словарь тегов задач ([FamilyRepository.saveTaskTags], семейный doc `Family.taskTags`),
 *    переименование/удаление мигрируют задачи и шаблоны ([TaskRepository.renameTag]/[removeTag]);
 *  - CRUD финансовых категорий: встроенные — read-only, свои — через [FinanceSettings.customCategories]
 *    (перенос «своя категория» из редактора трат), переименование переносит историю трат.
 */
@HiltViewModel
class TagsCategoriesViewModel @Inject constructor(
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
        val customCategories: List<ExpenseCategories.CustomCategory> = emptyList(),
        val message: String? = null,
        // --- диалоги ---
        val renameTagFrom: String? = null,
        val deleteTag: String? = null,
        val addCategoryOpen: Boolean = false,
        val renameCategory: ExpenseCategories.CustomCategory? = null,
        val deleteCategory: ExpenseCategories.CustomCategory? = null,
    )

    private data class Transient(
        val message: String? = null,
        val renameTagFrom: String? = null,
        val deleteTag: String? = null,
        val addCategoryOpen: Boolean = false,
        val renameCategory: ExpenseCategories.CustomCategory? = null,
        val deleteCategory: ExpenseCategories.CustomCategory? = null,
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

    private val financeData = combine(expenses, settings) { e, s -> e to s }

    val state: StateFlow<TagsUiState> = combine(family, taskList, templateList, financeData, transient) { f, ts, tpls, fin, tr ->
        val used = (ts.flatMap { it.tags } + tpls.flatMap { it.tags }).groupingBy { it }.eachCount()
        TagsUiState(
            loading = false,
            // null у документа = словарь не задан → базовый набор; пустой список = «удалили всё».
            tags = f?.taskTags ?: TaskTags.BASE,
            usedTags = used,
            categoryCounts = fin.first.groupingBy { it.category }.eachCount(),
            customCategories = fin.second.customCategories,
            message = tr.message,
            renameTagFrom = tr.renameTagFrom,
            deleteTag = tr.deleteTag,
            addCategoryOpen = tr.addCategoryOpen,
            renameCategory = tr.renameCategory,
            deleteCategory = tr.deleteCategory,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TagsUiState())

    fun consumeMessage() {
        transient.update { it.copy(message = null) }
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
        persistTags(state.value.tags.filterNot { it.equals(tag, true) })
        val fid = familyId ?: return
        viewModelScope.launch {
            tasks.removeTag(fid, tag).fold(
                onSuccess = { n ->
                    transient.update { it.copy(deleteTag = null, message = "Тег «$tag» убран из записей: $n") }
                },
                onFailure = { e ->
                    transient.update { it.copy(deleteTag = null, message = "Словарь обновлён, задачи не тронуты: ${e.message}") }
                },
            )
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

    /** Переименование своей категории: настройки + перенос истории трат на новое имя. */
    fun renameCategory(newName: String, emoji: String) {
        val old = transient.value.renameCategory ?: return
        val fid = familyId ?: return
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            // Б1: свежее чтение настроек и трат перед записью (см. addCategory).
            val updated = CategoryOps.rename(settings.first(), old.name, clean, emoji)
            if (updated == null) {
                transient.update { it.copy(message = "Категория «$clean» уже есть") }
                return@launch
            }
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    var migrated = 0
                    for (e in expenses.first()) {
                        if (e.category.equals(old.name, true)) {
                            finance.updateExpense(fid, e.copy(category = clean)).onSuccess { migrated++ }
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

    /**
     * Удаление своей категории убирает её из справочника; траты сохраняют своё название
     * (в списке отображаются с дефолтным 💸) — история не переписывается.
     */
    fun confirmDeleteCategory() {
        val cat = transient.value.deleteCategory ?: return
        val fid = familyId ?: return
        viewModelScope.launch {
            // Б1: свежее чтение настроек перед записью — удаление не должно затирать документ.
            val updated = CategoryOps.remove(settings.first(), cat.name)
            finance.saveSettings(fid, updated).fold(
                onSuccess = {
                    transient.update {
                        it.copy(deleteCategory = null, message = "Категория «${cat.name}» убрана из списка · траты сохранят название")
                    }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }
}
