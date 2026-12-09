package app.duo.home.sync

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.Task
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.DuoNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * «Подпихнуть»: пока приложение живо, слушаем задачи и показываем уведомление, если партнёр
 * напомнил о задаче, назначенной мне (или «вместе»). Доставка при закрытом приложении — через FCM в Фазе 6.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NudgeWatcher @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val tasks: TaskRepository,
    private val localState: LocalStatePreferences,
    private val notifier: DuoNotifier,
) {
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(emptyList<Task>() to emptyList<Member>())
                    else combine(tasks.observeTasks(m.familyId, doneWithinDays = 1), familyRepository.observeMembers(m.familyId)) { t, mem -> t to mem }
                }
                .collect { (list, members) ->
                    val me = userRepository.getMe() ?: return@collect
                    val fresh = list
                        .filter { !it.done && it.nudgedAt != null && it.nudgedByUid.isNotBlank() && it.nudgedByUid != me.uid }
                        .filter { it.assigneeUid == me.uid || it.assigneeUid.isBlank() }
                        .filter { Dates.now() - (it.nudgedAt ?: 0L) < 12 * 60 * 60_000L }
                        .maxByOrNull { it.nudgedAt ?: 0L } ?: return@collect
                    val key = "${fresh.id}:${fresh.nudgedAt}"
                    if (localState.lastNudgeSeen() == key) return@collect
                    localState.markNudgeSeen(key)
                    val sender = members.firstOrNull { it.uid == fresh.nudgedByUid }
                    val senderName = sender?.let { it.customNicknameByPartner.ifBlank { it.displayName } }
                    notifier.show(
                        id = (fresh.id.hashCode() and 0x7fffffff),
                        channelId = DuoNotificationChannels.NUDGE_URGENT,
                        title = if (senderName != null) "$senderName подпихивает 👉" else "Подпихнули 👉",
                        text = fresh.title + if (fresh.assigneeUid.isBlank()) " — это общая задача" else "",
                        deepLink = "tasks",
                    )
                }
        }
    }
}
