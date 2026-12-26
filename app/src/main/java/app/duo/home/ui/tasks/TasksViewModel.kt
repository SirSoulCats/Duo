package app.duo.home.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskRepeats
import app.duo.home.data.model.TaskTags
import app.duo.home.data.model.TaskTemplate
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.data.preferences.OwnerAsk
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.domain.usecase.TaskCalendarSync
import app.duo.home.domain.usecase.TaskCompleter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

enum class TaskFilter(val title: String) {
    ALL("Все"), MINE("Мои"), PARTNER("Партнёра"), TOGETHER("Вместе"), TODAY("Сегодня"), OVERDUE("Просрочено"), DONE("Выполнено");

    companion object {
        /**
         * Чипы-вкладки списка (0.8.4): только чьи-то задачи. «Сегодня»/«Просрочено» — секции сверху,
         * «Выполнено» — свёрнутая секция внизу соответствующей вкладки (бывшие вкладки убраны).
         */
        val CHIPS: List<TaskFilter> = listOf(ALL, MINE, PARTNER, TOGETHER)
    }
}

/**
 * П.4 «Цвет партнёра»: единый маркер принадлежности (линия 3dp) для задач, чипов и бейджей.
 * Правило анти-коллизии: элемент показывает один цвет-владелец; «вместе» = сплит 50/50
 * (мой сверху, партнёра снизу), два цвета никогда не сливаются в одно пятно.
 */
object OwnerMarker {
    enum class Owner { MINE, PARTNER, TOGETHER }

    fun ownerOf(assigneeUid: String, myUid: String, partnerUid: String?): Owner = when {
        assigneeUid.isBlank() -> Owner.TOGETHER
        partnerUid != null && assigneeUid == partnerUid -> Owner.PARTNER
        assigneeUid == myUid -> Owner.MINE
        // Чужой uid (например, участник вышел из семьи) — нейтрально, как «вместе».
        else -> Owner.TOGETHER
    }

    /** hex-цвета маркера: [0] — верх/мой, [1] — низ/партнёр (солид = один цвет дважды). */
    fun markerHexes(owner: Owner, myHex: String, partnerHex: String?): List<String> = when (owner) {
        Owner.MINE -> listOf(myHex, myHex)
        Owner.PARTNER -> partnerHex?.let { listOf(it, it) } ?: listOf(myHex, myHex)
        Owner.TOGETHER -> listOf(myHex, partnerHex ?: myHex)
    }
}

data class TaskSection(val title: String, val tasks: List<Task>)

enum class TasksMode(val title: String) { LIST("📋 Список"), CALENDAR("📅 Календарь") }

data class TasksUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val family: Family? = null,
    val filter: TaskFilter = TaskFilter.ALL,
    val tag: String? = null,
    /** 0.8.1: режим «📋 Список | 📅 Календарь». */
    val mode: TasksMode = TasksMode.LIST,
    /** Месяц календаря (первое число) и выбранный день. */
    val month: LocalDate = LocalDate.now().withDayOfMonth(1),
    val selectedDay: LocalDate = LocalDate.now(),
    /** Открытые/недавно закрытые задачи по дням текущего месяца — для точек в сетке. */
    val tasksByDay: Map<LocalDate, List<Task>> = emptyMap(),
    /** Задачи выбранного дня (открытые первыми). */
    val dayTasks: List<Task> = emptyList(),
    val allTags: List<String> = emptyList(),
    val sections: List<TaskSection> = emptyList(),
    val counts: Map<TaskFilter, Int> = emptyMap(),
    /** Свёрнутая секция «Выполнено · N» внизу вкладки. */
    val showDone: Boolean = false,
    val doneCount: Int = 0,
    val doneSections: List<TaskSection> = emptyList(),
    /** Диалог «Кто выполнил?» при закрытии (настройка «Спрашивать, кто выполнил»). */
    val completingTask: Task? = null,
    /** null — редактор закрыт; Task() с пустым id — создание. */
    val editing: Task? = null,
    /** У12 фаза 2: карточка просмотра задачи (тап по строке → просмотр → «Редактировать»). */
    val viewing: Task? = null,
    /** Шаблон, из которого открыт редактор (для счётчика использований и подписи). */
    val editingFromTemplate: TaskTemplate? = null,
    val templates: List<TaskTemplate> = emptyList(),
    val showTemplates: Boolean = false,
    /** Подсказки тегов: базовые + уже использованные в доме. */
    val suggestedTags: List<String> = emptyList(),
    val message: String? = null,
    /** Undo-снекбар (P1-5): «Удалено · Отменить» — откат последнего удаления. */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
) {
    val memberUids: List<String> get() = listOfNotNull(me?.uid, partner?.uid)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TasksViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val tasks: TaskRepository,
    private val completer: TaskCompleter,
    private val calendarSync: TaskCalendarSync,
    private val haptics: DuoHaptics,
    private val partnerPush: app.duo.home.notifications.PartnerPush,
    private val notificationPrefs: NotificationPreferences,
    private val localState: app.duo.home.data.preferences.LocalStatePreferences,
) : ViewModel() {

    /** «Умный» голосовой ввод (Ф10): с ключом Gemini чистит заголовок и достаёт дату; без ключа — молча. */
    fun polishVoice(raw: String, onResult: (title: String, dueIso: String?) -> Unit) {
        viewModelScope.launch {
            val key = localState.geminiApiKey.first().trim()
            if (key.isEmpty()) return@launch
            val args = app.duo.home.core.ai.GeminiClient.callFunction(
                app.duo.home.core.ai.VoiceTaskParser.prompt(raw),
                app.duo.home.core.ai.VoiceTaskParser.decl(),
                key,
            )
            val parsed = app.duo.home.core.ai.VoiceTaskParser.parseArgs(args) ?: return@launch
            onResult(parsed.title, parsed.dueIso)
        }
    }

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private val family = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId) }
    private val members = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(m!!.familyId) }
    private val taskList = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else tasks.observeTasks(m!!.familyId) }
    private val templateList = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else tasks.observeTemplates(m!!.familyId) }
    private val ui = MutableStateFlow(TasksUiState())

    val state: StateFlow<TasksUiState> = combine(
        combine(me, family, members) { m, f, list -> Triple(m, f, list) },
        taskList,
        templateList,
        ui,
    ) { (m, f, list), all, tpls, u ->
        val partner = list.firstOrNull { it.uid != m?.uid }
        val myUid = m?.uid.orEmpty()
        val today = LocalDate.now()
        val byTag = if (u.tag != null) all.filter { u.tag in it.tags } else all
        // Ленивый сброс циклических подзадач — при каждой отрисовке, независимо от родителя.
        val tagFiltered = if (byTag.any { t -> t.subtasks.any { it.hasCycle } }) {
            byTag.map { t -> t.copy(subtasks = TaskRepeats.resetCycles(t.subtasks, today)) }
        } else {
            byTag
        }
        val filtered = tagFiltered.filter { t -> matches(t, u.filter, myUid, partner?.uid, today) }
        // Закрытые — по тому же правилу «чьи» (вкладки), независимо от срока.
        val doneScoped = tagFiltered.filter { t -> t.done && matchesScope(t, u.filter, myUid, partner?.uid) }
        u.copy(
            loading = m == null,
            me = m,
            partner = partner,
            family = f,
            allTags = all.flatMap { it.tags }.distinct().sorted(),
            templates = tpls,
            suggestedTags = run {
                // «Последние используемые» (замечание 22.12): теги задач — по дате последнего
                // изменения задач с ним (свежие впереди), затем теги шаблонов, затем база.
                val lastUsed = all.flatMap { t -> t.tags.map { tag -> tag to t.updatedAt } }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { (_, stamps) -> stamps.max() }
                val fromTasks = all.flatMap { it.tags }.distinct()
                    .sortedByDescending { lastUsed[it] ?: 0L }
                val fromTemplates = tpls.flatMap { it.tags }.distinct().filter { it !in fromTasks }
                // Словарь П.3: семейный порядок из Family.taskTags (null — базовый набор).
                val vocab = f?.taskTags ?: TaskTags.BASE
                fromTasks + fromTemplates + vocab.filter { it !in fromTasks && it !in fromTemplates }
            },
            sections = if (u.filter == TaskFilter.DONE) doneSections(filtered, today) else openSections(filtered, today),
            tasksByDay = byDay(tagFiltered, u.month),
            // Календарь фильтруется теми же чипами, что и список («свой / партнёра / все»).
            dayTasks = tasksOn(tagFiltered, u.selectedDay).filter { matchesScope(it, u.filter, myUid, partner?.uid) },
            counts = TaskFilter.entries.associateWith { f2 -> tagFiltered.count { matches(it, f2, myUid, partner?.uid, today) } },
            doneCount = doneScoped.size,
            doneSections = if (u.showDone) doneSections(doneScoped, today) else emptyList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun setFilter(f: TaskFilter) {
        haptics.tap()
        ui.update { it.copy(filter = f) }
    }
    fun toggleShowDone() = ui.update { it.copy(showDone = !it.showDone) }
    fun setTag(tag: String?) = ui.update { it.copy(tag = if (it.tag == tag) null else tag) }
    fun setMode(mode: TasksMode) {
        haptics.tap()
        ui.update { it.copy(mode = mode) }
    }
    fun shiftMonth(delta: Long) = ui.update { it.copy(month = it.month.plusMonths(delta).withDayOfMonth(1)) }
    fun selectDay(day: LocalDate) {
        haptics.tap()
        ui.update { it.copy(selectedDay = day, month = day.withDayOfMonth(1)) }
    }
    fun goToday() = selectDay(LocalDate.now())

    /** «+» в календаре: редактор с уже проставленной датой выбранного дня. */
    fun openEditorOn(day: LocalDate) = ui.update {
        it.copy(
            editing = Task(assigneeUid = me.value?.uid.orEmpty(), createdByUid = me.value?.uid.orEmpty(), dueDate = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()),
            editingFromTemplate = null,
        )
    }

    fun openEditor(task: Task?) = ui.update { it.copy(editing = task ?: Task(assigneeUid = me.value?.uid.orEmpty(), createdByUid = me.value?.uid.orEmpty()), editingFromTemplate = null) }
    fun closeEditor() = ui.update { it.copy(editing = null, editingFromTemplate = null) }

    /** У12 фаза 2: просмотр задачи; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openView(task: Task?) = ui.update { it.copy(viewing = task) }
    fun editFromView(task: Task) = ui.update { it.copy(viewing = null, editing = task, editingFromTemplate = null) }

    // ---- Шаблоны ----
    fun openTemplates() = ui.update { it.copy(showTemplates = true) }
    fun closeTemplates() = ui.update { it.copy(showTemplates = false) }

    /** Применить шаблон: открываем редактор с заполненной заготовкой — остаётся выбрать срок и исполнителя. */
    fun applyTemplate(template: TaskTemplate) {
        val myUid = me.value?.uid.orEmpty()
        val today = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val assignee = template.defaultAssigneeUid?.takeIf { it == myUid || it == state.value.partner?.uid } ?: myUid
        ui.update { it.copy(showTemplates = false, editing = template.toTask(assignee, today, myUid), editingFromTemplate = template) }
    }

    fun saveAsTemplate(task: Task) {
        val m = me.value ?: return
        if (task.title.isBlank()) return
        viewModelScope.launch {
            tasks.saveTemplate(m.familyId, TaskTemplate.from(task, m.uid)).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "Шаблон «${task.title.trim()}» сохранён") } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось сохранить шаблон: ${e.message}") } },
            )
        }
    }

    fun deleteTemplate(template: TaskTemplate) {
        val m = me.value ?: return
        viewModelScope.launch {
            tasks.deleteTemplate(m.familyId, template.id).fold(
                onSuccess = { ui.update { it.copy(message = "Шаблон удалён") } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось удалить шаблон: ${e.message}") } },
            )
        }
    }

    fun save(task: Task) {
        val m = me.value ?: return
        val template = state.value.editingFromTemplate
        viewModelScope.launch {
            val result: Result<Task> = when {
                task.id.isBlank() && template != null -> tasks.applyTemplate(m.familyId, template, task.copy(createdByUid = m.uid))
                task.id.isBlank() -> tasks.add(m.familyId, task.copy(createdByUid = m.uid))
                else -> tasks.update(m.familyId, task).map { task }
            }
            result.fold(
                onSuccess = { saved ->
                    haptics.tap()
                    ui.update { it.copy(editing = null, editingFromTemplate = null) }
                    // Срок → событие в личном календаре (если включено в «Разрешениях»).
                    val synced = calendarSync.afterSave(m.familyId, saved, m.uid)
                    val calNote = if (synced.calendarEventId != null && synced.calendarEventId != task.calendarEventId) " · 📅 в календаре" else ""
                    ui.update { it.copy(message = (if (task.id.isBlank()) "Задача добавлена" else "Сохранено") + calNote) }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось сохранить: ${e.message}") } },
            )
        }
    }

    fun delete(task: Task) {
        val m = me.value ?: return
        viewModelScope.launch {
            tasks.delete(m.familyId, task.id).fold(
                onSuccess = {
                    calendarSync.afterDelete(task, m.uid)
                    // Undo (P1-5): оптимистично удаляем, снекбар даёт откат без диалога.
                    ui.update {
                        it.copy(
                            editing = null,
                            editingFromTemplate = null,
                            undoMessage = "Задача удалена",
                            undoAction = { restoreTask(task) },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось удалить: ${e.message}") } },
            )
        }
    }

    /** Откат удаления задачи: вернуть документ и календарное событие. */
    private fun restoreTask(task: Task) {
        val m = me.value ?: return
        viewModelScope.launch {
            tasks.add(m.familyId, task).fold(
                onSuccess = { saved ->
                    calendarSync.afterSave(m.familyId, saved, m.uid)
                    ui.update { it.copy(undoMessage = null, undoAction = null, message = "Задача восстановлена") }
                },
                onFailure = { e -> ui.update { it.copy(undoMessage = null, undoAction = null, message = "Не восстановить: ${e.message}") } },
            )
        }
    }

    fun toggleDone(task: Task) {
        val m = me.value ?: return
        // Закрытие при включённом «Спрашивать, кто выполнил» — сначала диалог; открытие — сразу.
        // Б3: настройка читается в момент действия (OwnerAsk), не кэшем .value.
        viewModelScope.launch {
            if (!task.done && OwnerAsk.enabled(notificationPrefs.settings)) {
                ui.update { it.copy(completingTask = task) }
            } else {
                runComplete(task, ownerUid = if (!task.done) m.uid else null)
            }
        }
    }

    /** Выбор в диалоге «Кто выполнил?»: на отметившего / на партнёра / «вместе». */
    fun confirmComplete(task: Task, ownerUid: String) {
        ui.update { it.copy(completingTask = null) }
        runComplete(task, ownerUid = ownerUid)
    }

    fun cancelComplete() = ui.update { it.copy(completingTask = null) }

    /** Закрытие из редактора — по последней отмеченной подзадаче (замечание 23.12):
     *  черновик (шаги) уходит в облако, затем тот же поток «Кто выполнил?»/автозакрытие с циклом,
     *  что и в списке. */
    fun completeFromEditor(draft: Task) {
        val m = me.value ?: return
        if (draft.id.isBlank()) return
        viewModelScope.launch {
            tasks.update(m.familyId, draft)
            if (OwnerAsk.enabled(notificationPrefs.settings)) {
                ui.update { it.copy(completingTask = draft) }
            } else {
                runComplete(draft, ownerUid = m.uid)
            }
        }
    }

    private fun runComplete(task: Task, ownerUid: String?) {
        val m = me.value ?: return
        viewModelScope.launch {
            completer.setDone(m.familyId, task, !task.done, m.uid, state.value.memberUids, ownerUid).fold(
                onSuccess = { out ->
                    val msg = buildList {
                        if (out.next != null) add(if (task.rotate) "Повтор создан — теперь очередь ${assigneeName(out.next.assigneeUid)}" else "Повтор создан на ${Dates.human(out.next.dueDate?.let { Dates.toIso(Dates.epochMillisToLocalDate(it)) })}")
                        if (out.loggedToCalendar) add("✅ записано в календарь")
                    }.joinToString(" · ")
                    ui.update { s ->
                        // Закрыли задачу, открытую в редакторе — лист больше не нужен (замечание 23.12).
                        s.copy(message = msg.ifBlank { s.message }, editing = if (s.editing?.id == task.id) null else s.editing)
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Ошибка: ${e.message}") } },
            )
        }
    }

    /** Подзадача; когда отмечена последняя — задача закрывается сама (с повтором, календарём и вибро как при обычном «готово»). */
    fun toggleSubtask(task: Task, index: Int) {
        val m = me.value ?: return
        val done = !task.subtasks[index].done
        val updated = task.copy(subtasks = task.subtasks.mapIndexed { i, st -> if (i == index) st.copy(done = done) else st })
        viewModelScope.launch {
            tasks.setSubtaskDone(m.familyId, task, index, done, m.uid).onSuccess {
                if (updated.allSubtasksDone && !task.done) {
                    // Спрашивать «кто выполнил» — и на автозакрытии по подзадачам (замечание 22.12).
                    if (OwnerAsk.enabled(notificationPrefs.settings)) {
                        ui.update { it.copy(completingTask = updated) }
                    } else {
                        // Владелец закрытия — отметивший последний шаг.
                        completer.setDone(m.familyId, updated, true, m.uid, state.value.memberUids, m.uid).onSuccess { out ->
                            ui.update { it.copy(message = "Все подзадачи готовы — задача закрыта ✅" + if (out.next != null) " · повтор создан" else "") }
                        }
                    }
                } else {
                    haptics.tap()
                }
            }
        }
    }

    fun nudge(task: Task) {
        val m = me.value ?: return
        viewModelScope.launch {
            tasks.nudge(m.familyId, task.id, m.uid).fold(
                onSuccess = { at ->
                    haptics.nothingPulse()
                    ui.update { it.copy(message = "Подпихнули: ${assigneeName(task.assigneeUid)} получит напоминание 👉") }
                    val partner = state.value.partner
                    if (partner != null && (task.assigneeUid == partner.uid || task.assigneeUid.isBlank())) {
                        val myName = m.customNicknameByPartner.ifBlank { m.displayName }
                        partnerPush.send(
                            partner = partner,
                            key = app.duo.home.sync.NotificationSync.nudgeKey(task.id, at),
                            channelId = app.duo.home.notifications.DuoNotificationChannels.NUDGE_URGENT,
                            title = app.duo.home.sync.NotificationSync.nudgeTitle(myName),
                            body = app.duo.home.sync.NotificationSync.nudgeText(task.title, task.assigneeUid.isBlank()),
                            deepLink = "tasks",
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    fun consumeMessage() = ui.update { it.copy(message = null) }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }

    private fun assigneeName(uid: String): String {
        val s = state.value
        val partner = s.partner
        return when {
            uid == s.me?.uid -> "вас"
            partner != null && uid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
            else -> "обоих"
        }
    }

    companion object {
        /** Задачи месяца по дням: открытые + закрытые (точки в календаре). */
        fun byDay(list: List<Task>, month: LocalDate): Map<LocalDate, List<Task>> {
            val from = month.withDayOfMonth(1)
            val to = from.plusMonths(1)
            return list.asSequence()
                .mapNotNull { t -> t.dueDate?.let { Dates.epochMillisToLocalDate(it) }?.takeIf { !it.isBefore(from) && it.isBefore(to) }?.let { it to t } }
                .groupBy({ it.first }, { it.second })
        }

        /** Задачи конкретного дня: открытые первыми по приоритету, затем закрытые. */
        fun tasksOn(list: List<Task>, day: LocalDate): List<Task> =
            list.filter { t -> t.dueDate?.let { Dates.epochMillisToLocalDate(it) } == day }
                .sortedWith(compareBy<Task> { it.done }.thenByDescending { it.priority }.thenBy { it.dueTime }.thenBy { it.createdAt })

        /** 6 недель × 7 дней, начиная с понедельника недели первого числа; дни соседних месяцев — null. */
        fun monthGrid(month: LocalDate): List<LocalDate?> {
            val first = month.withDayOfMonth(1)
            val lead = first.dayOfWeek.value - 1
            val days = first.lengthOfMonth()
            val cells = ((lead + days + 6) / 7) * 7
            return (0 until cells).map { i -> val d = i - lead; if (d in 0 until days) first.plusDays(d.toLong()) else null }
        }

        /** Принадлежность с учётом подзадач (замечание 23.12): пока основная задача «вместе»,
         *  фильтры «моё/партнёра» смотрят и на шаги — чья очередь в подзадачах. */
        fun ownsTask(t: Task, uid: String): Boolean =
            t.assigneeUid == uid || (t.assigneeUid.isBlank() && t.subtasks.any { it.assigneeUid == uid })

        /** Правило «чьи задачи» для вкладки — действует и для закрытых задач (секция «Выполнено»). */
        fun matchesScope(t: Task, f: TaskFilter, myUid: String, partnerUid: String?): Boolean = when (f) {
            TaskFilter.ALL -> true
            TaskFilter.MINE -> ownsTask(t, myUid)
            TaskFilter.PARTNER -> partnerUid != null && ownsTask(t, partnerUid)
            TaskFilter.TOGETHER -> t.assigneeUid.isBlank()
            else -> true
        }

        fun matches(t: Task, f: TaskFilter, myUid: String, partnerUid: String?, today: LocalDate): Boolean {
            if (f == TaskFilter.DONE) return t.done
            if (t.done) return false
            val due = t.dueDate?.let { Dates.epochMillisToLocalDate(it) }
            return when (f) {
                TaskFilter.ALL -> true
                TaskFilter.MINE -> ownsTask(t, myUid)
                TaskFilter.PARTNER -> partnerUid != null && ownsTask(t, partnerUid)
                TaskFilter.TOGETHER -> t.assigneeUid.isBlank()
                TaskFilter.TODAY -> due != null && !due.isAfter(today)
                TaskFilter.OVERDUE -> due != null && due.isBefore(today)
                TaskFilter.DONE -> t.done
            }
        }

        fun openSections(list: List<Task>, today: LocalDate): List<TaskSection> {
            val endOfWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            val sorted = list.sortedWith(compareBy<Task> { it.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.priority }.thenBy { it.createdAt })
            val groups = linkedMapOf<String, MutableList<Task>>()
            sorted.forEach { t ->
                val due = t.dueDate?.let { Dates.epochMillisToLocalDate(it) }
                val key = when {
                    due == null -> "Без срока"
                    due.isBefore(today) -> "Просрочено"
                    due == today -> "Сегодня"
                    due == today.plusDays(1) -> "Завтра"
                    !due.isAfter(endOfWeek) -> "На этой неделе"
                    else -> "Позже"
                }
                groups.getOrPut(key) { mutableListOf() } += t
            }
            val order = listOf("Просрочено", "Сегодня", "Завтра", "На этой неделе", "Позже", "Без срока")
            return order.mapNotNull { k -> groups[k]?.let { TaskSection(k, it) } }
        }

        fun doneSections(list: List<Task>, today: LocalDate): List<TaskSection> {
            val sorted = list.sortedByDescending { it.doneAt ?: 0L }
            val groups = linkedMapOf<String, MutableList<Task>>()
            sorted.forEach { t ->
                val d = t.doneAt?.let { Dates.epochMillisToLocalDate(it) }
                val key = when (d) {
                    null -> "Ранее"
                    today -> "Сегодня"
                    today.minusDays(1) -> "Вчера"
                    else -> "Ранее"
                }
                groups.getOrPut(key) { mutableListOf() } += t
            }
            return groups.map { (k, v) -> TaskSection(k, v) }
        }
    }
}
