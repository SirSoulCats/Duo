package app.duo.home.domain.usecase

import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Task
import app.duo.home.domain.repository.TaskRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Единая точка закрытия задачи (дашборд и раздел «Задачи»): запись в Firestore, повтор/ротация,
 * вибро «успех» и отметка в личном календаре (см. [TaskCalendarSync]), если включено в настройках.
 */
@Singleton
class TaskCompleter @Inject constructor(
    private val tasks: TaskRepository,
    private val calendar: TaskCalendarSync,
    private val haptics: DuoHaptics,
) {
    data class Outcome(val next: Task?, val loggedToCalendar: Boolean)

    /**
     * @param assigneeOnDone владелец выполнения при закрытии (null — не менять): по умолчанию —
     * отметивший; в «Заботе» можно включить уточняющий диалог (Я / партнёр / вместе).
     */
    suspend fun setDone(familyId: String, task: Task, done: Boolean, myUid: String, memberUids: List<String>, assigneeOnDone: String? = null): Result<Outcome> {
        val result = tasks.setDone(familyId, task, done, myUid, memberUids, assigneeOnDone)
        return result.map { next ->
            if (done) haptics.success() else haptics.tap()
            val logged = calendar.afterDone(task, done, myUid, Dates.now())
            // Повтор со сроком — сразу в календарь как запланированное.
            if (next != null) calendar.afterSave(familyId, next, myUid)
            Outcome(next, logged && done)
        }
    }
}
