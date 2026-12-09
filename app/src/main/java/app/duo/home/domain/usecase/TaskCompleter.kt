package app.duo.home.domain.usecase

import android.content.Context
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.CalendarLogger
import app.duo.home.core.util.Dates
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
 * Единая точка закрытия задачи (дашборд и раздел «Задачи»): запись в Firestore, повтор/ротация,
 * вибро «успех» и автозапись «✅ {название}» в личный календарь, если включено в настройках.
 */
@Singleton
class TaskCompleter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tasks: TaskRepository,
    private val localState: LocalStatePreferences,
    private val haptics: DuoHaptics,
) {
    data class Outcome(val next: Task?, val loggedToCalendar: Boolean)

    suspend fun setDone(familyId: String, task: Task, done: Boolean, myUid: String, memberUids: List<String>): Result<Outcome> {
        val result = tasks.setDone(familyId, task, done, myUid, memberUids)
        return result.map { next ->
            var logged = false
            if (done) {
                haptics.success()
                if (localState.calendarLogEnabled.first() && CalendarLogger.hasPermission(context)) {
                    logged = withContext(Dispatchers.IO) { CalendarLogger.logCompletedTask(context, task.title, Dates.now()) }
                }
            } else {
                haptics.tap()
            }
            Outcome(next, logged)
        }
    }
}
