package app.duo.home.domain.repository

import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskTemplate
import kotlinx.coroutines.flow.Flow

/** Задачи дома. */
interface TaskRepository {
    /** Все открытые задачи + выполненные за последние [doneWithinDays] дней. */
    fun observeTasks(familyId: String, doneWithinDays: Int = 14): Flow<List<Task>>

    /** Разовая выборка открытых задач с сервера (фоновая проверка «подпихов»). */
    suspend fun fetchOpen(familyId: String): Result<List<Task>>

    suspend fun add(familyId: String, task: Task): Result<Task>
    suspend fun update(familyId: String, task: Task): Result<Unit>
    suspend fun delete(familyId: String, taskId: String): Result<Unit>

    /**
     * Закрыть/открыть задачу. При закрытии повторяющейся задачи создаётся следующая копия
     * (с учётом «чья очередь»); результат — созданная копия, если была.
     * @param assigneeOnDone кому назначить задачу при закрытии (null — не менять; «» — «вместе»).
     */
    suspend fun setDone(familyId: String, task: Task, done: Boolean, byUid: String, memberUids: List<String>, assigneeOnDone: String? = null): Result<Task?>

    /** Отметить один шаг; у циклического шага при закрытии проставляется ключ текущей эпохи цикла. */
    suspend fun setSubtaskDone(familyId: String, task: Task, index: Int, done: Boolean, byUid: String = ""): Result<Unit>

    /** Привязка к событию личного календаря (null — отвязать). */
    suspend fun setCalendarEvent(familyId: String, taskId: String, eventId: Long?, ownerUid: String): Result<Unit>

    /** «Подпихнуть» исполнителя. Возвращает записанную метку `nudgedAt` (нужна как ключ push-уведомления). */
    suspend fun nudge(familyId: String, taskId: String, byUid: String): Result<Long>

    // --- Шаблоны ---
    fun observeTemplates(familyId: String): Flow<List<TaskTemplate>>
    suspend fun saveTemplate(familyId: String, template: TaskTemplate): Result<TaskTemplate>
    suspend fun deleteTemplate(familyId: String, templateId: String): Result<Unit>
    /** Создать задачу из шаблона (и увеличить счётчик использований). */
    suspend fun applyTemplate(familyId: String, template: TaskTemplate, task: Task): Result<Task>

    /**
     * П.3: переименовать тег во всех задачах и шаблонах (по значению, case-insensitive).
     * @return количество обновлённых документов.
     */
    suspend fun renameTag(familyId: String, from: String, to: String): Result<Int>

    /** П.3: убрать тег из всех задач и шаблонов. @return количество обновлённых документов. */
    suspend fun removeTag(familyId: String, tag: String): Result<Int>
}
