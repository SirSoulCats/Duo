package app.duo.home.sync

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.Poke
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.PokeRepository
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
 * «Тык»: пока процесс жив, слушаем Firestore и показываем уведомление адресату мгновенно.
 * Запускается из [app.duo.home.DuoApp] в scope процесса (а не экрана), поэтому переживает закрытие
 * активити. Когда процесс убит — события подхватывает [NotificationPollWorker]. Логика показа — в [NotificationSync].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PokeWatcher @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val pokes: PokeRepository,
    private val sync: NotificationSync,
) {
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(Triple(null as Member?, emptyList<Poke>(), emptyList<Member>()))
                    else combine(pokes.observeRecent(m.familyId, Dates.now() - NotificationSync.POKE_TTL_MS), familyRepository.observeMembers(m.familyId)) { p, mem -> Triple(m, p, mem) }
                }
                .collect { (me, list, members) ->
                    if (me != null && list.isNotEmpty()) sync.handlePokes(me, list, members)
                }
        }
    }
}
