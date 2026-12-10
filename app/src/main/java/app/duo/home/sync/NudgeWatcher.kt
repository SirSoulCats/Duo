package app.duo.home.sync

import app.duo.home.data.model.Member
import app.duo.home.data.model.Task
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * «Подпихнуть»: пока процесс жив, слушаем задачи и уведомляем, если партнёр напомнил о задаче,
 * назначенной мне (или «вместе»). Запускается из [app.duo.home.DuoApp]; фоновая страховка — [NotificationPollWorker].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NudgeWatcher @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val tasks: TaskRepository,
    private val sync: NotificationSync,
) {
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(Triple(null as Member?, emptyList<Task>(), emptyList<Member>()))
                    else combine(tasks.observeTasks(m.familyId, doneWithinDays = 1), familyRepository.observeMembers(m.familyId)) { t, mem -> Triple(m, t, mem) }
                }
                .collect { (me, list, members) ->
                    if (me != null && list.isNotEmpty()) sync.handleNudges(me, list, members)
                }
        }
    }
}
