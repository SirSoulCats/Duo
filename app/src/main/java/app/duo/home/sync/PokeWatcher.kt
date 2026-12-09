package app.duo.home.sync

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.Poke
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.PokeRepository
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
 * «Тык»: показываем уведомление адресату, пока приложение живо
 * (доставка при закрытом приложении — через FCM в Фазе 6). Канал зависит от вида тыка.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PokeWatcher @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val pokes: PokeRepository,
    private val localState: LocalStatePreferences,
    private val notifier: DuoNotifier,
) {
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        val since = Dates.now() - 6 * 60 * 60_000L
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(emptyList<Poke>() to emptyList<Member>())
                    else combine(pokes.observeRecent(m.familyId, since), familyRepository.observeMembers(m.familyId)) { p, mem -> p to mem }
                }
                .collect { (list, members) ->
                    val me = userRepository.getMe() ?: return@collect
                    val fresh = list
                        .filter { it.toUid == me.uid && it.fromUid != me.uid }
                        .filter { Dates.now() - it.createdAt < 6 * 60 * 60_000L }
                        .maxByOrNull { it.createdAt } ?: return@collect
                    if (localState.lastPokeSeen() == fresh.id) return@collect
                    localState.markPokeSeen(fresh.id)
                    val sender = members.firstOrNull { it.uid == fresh.fromUid }
                    val senderName = sender?.let { it.customNicknameByPartner.ifBlank { it.displayName } } ?: "Партнёр"
                    notifier.show(
                        id = (fresh.id.hashCode() and 0x7fffffff),
                        channelId = DuoNotificationChannels.forPoke(fresh.kind),
                        title = "$senderName ${fresh.emoji}",
                        text = fresh.text,
                    )
                }
        }
    }
}
