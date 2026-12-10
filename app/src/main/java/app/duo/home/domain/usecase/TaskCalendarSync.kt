package app.duo.home.domain.usecase

import android.content.Context
import app.duo.home.core.util.CalendarLogger
import app.duo.home.data.model.Task
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.TaskRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Задачи со сроком ↔ личный календарь (Google Calendar через CalendarContract), если включено в «Разрешениях».
 *
 * - сохранили задачу со сроком → событие «Название» на день (или на время, с напоминанием за 30 мин);
 * - перенесли срок / переименовали → событие обновляется; убрали срок или удалили задачу → событие удаляется;
 * - закрыли задачу → событие становится «✅ Название» (а не второе событие); сняли галочку — обратно.
 *
 * События локальны для телефона, поэтому id события храним вместе с uid владельца календаря:
 * партнёр с другого телефона чужое событие не трогает (у него при включённой записи появится своё).
 */
@Singleton
class TaskCalendarSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tasks: TaskRepository,
    private val localState: LocalStatePreferences,
) {
    suspend fun enabled(): Boolean = localState.calendarLogEnabled.first() && CalendarLogger.hasPermission(context)

    private fun mine(task: Task, myUid: String): Long? = task.calendarEventId?.takeIf { task.calendarOwnerUid == myUid }

    /**
     * После сохранения задачи: создать / обновить / удалить запланированное событие и записать его id в задачу.
     * @return задача с актуальными полями календаря (или исходная, если ничего не менялось).
     */
    suspend fun afterSave(familyId: String, task: Task, myUid: String): Task {
        if (!enabled() || task.id.isBlank()) return task
        val existing = mine(task, myUid)
        val due = task.dueDate
        return withContext(Dispatchers.IO) {
            when {
                due == null && existing != null -> {
                    CalendarLogger.deleteEvent(context, existing)
                    persist(familyId, task, null, "")
                }
                due == null || task.done -> task
                existing != null -> {
                    val ok = CalendarLogger.updatePlanned(context, existing, task.title, description(task), due, task.dueTime)
                    if (ok) task else insert(familyId, task, due, myUid)
                }
                else -> insert(familyId, task, due, myUid)
            }
        }
    }

    /** Удалили задачу — убрать её событие (если оно моё). */
    suspend fun afterDelete(task: Task, myUid: String) {
        val id = mine(task, myUid) ?: return
        if (!CalendarLogger.hasPermission(context)) return
        withContext(Dispatchers.IO) { CalendarLogger.deleteEvent(context, id) }
    }

    /**
     * Закрыли / переоткрыли задачу. Если есть моё запланированное событие — помечаем его «✅»,
     * иначе (как раньше) пишем отдельное событие «✅ Название» о факте выполнения.
     * @return true, если в календаре что-то записано.
     */
    suspend fun afterDone(task: Task, done: Boolean, myUid: String, doneAt: Long): Boolean {
        if (!enabled()) return false
        val id = mine(task, myUid)
        return withContext(Dispatchers.IO) {
            when {
                id != null && CalendarLogger.markDone(context, id, task.title, done) -> true
                done -> CalendarLogger.logCompletedTask(context, task.title, doneAt)
                else -> false
            }
        }
    }

    private suspend fun insert(familyId: String, task: Task, due: Long, myUid: String): Task {
        val id = CalendarLogger.insertPlanned(context, task.title, description(task), due, task.dueTime) ?: return task
        return persist(familyId, task, id, myUid)
    }

    private suspend fun persist(familyId: String, task: Task, eventId: Long?, ownerUid: String): Task {
        val updated = task.copy(calendarEventId = eventId, calendarOwnerUid = ownerUid)
        tasks.setCalendarEvent(familyId, task.id, eventId, ownerUid)
        return updated
    }

    private fun description(task: Task): String = buildString {
        append("Запланировано в Duo")
        if (task.notes.isNotBlank()) append("\n\n").append(task.notes)
    }
}
