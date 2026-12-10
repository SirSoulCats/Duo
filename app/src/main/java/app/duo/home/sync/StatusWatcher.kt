package app.duo.home.sync

import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.Member
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Статусы партнёра: «Еду домой» (ETA) и «батарея села» → уведомление, пока процесс жив.
 * Запускается из [app.duo.home.DuoApp]; фоновая страховка — [NotificationPollWorker], мгновенная — FCM push.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class StatusWatcher @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val dashboard: DashboardRepository,
    private val prefs: NotificationPreferences,
    private val sync: NotificationSync,
) {
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(Triple(null as Member?, emptyList<PartnerStatus>(), emptyList<Member>()))
                    else combine(dashboard.observeStatuses(m.familyId), familyRepository.observeMembers(m.familyId)) { st, mem -> Triple(m, st, mem) }
                }
                .collect { (me, statuses, members) ->
                    if (me != null && statuses.isNotEmpty()) sync.handleStatuses(me, statuses, members, prefs.current().statusChangeAlerts)
                }
        }
        // ✏️ «Живая записка»: мгновенное уведомление, пока процесс жив (фон — NotificationPollWorker).
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(Triple(null as Member?, null as CoupleDoodle?, emptyList<Member>()))
                    else combine(dashboard.observeDoodle(m.familyId), familyRepository.observeMembers(m.familyId)) { d, mem -> Triple(m, d, mem) }
                }
                .distinctUntilChanged { a, b -> a.second?.createdAt == b.second?.createdAt && a.first?.uid == b.first?.uid }
                .collect { (me, doodle, members) ->
                    if (me != null) sync.handleDoodle(me, doodle, members)
                    // Виджет «Сводка» показывает рисунок — обновляем его сразу, не дожидаясь фоновой проверки.
                    runCatching { app.duo.home.widget.DuoWidget.refresh(context) }
                }
        }
    }
}
