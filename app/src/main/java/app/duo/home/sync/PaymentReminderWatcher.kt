package app.duo.home.sync

import app.duo.home.data.model.Member
import app.duo.home.data.model.RecurringPayment
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Напоминания о регулярных платежах (за 5/3/2/1 день и в день срока), пока процесс жив:
 * пересчитываем при каждом изменении платежей и раз в полчаса (смена даты, выход из «тихих часов»).
 * Фоновая страховка — [NotificationPollWorker].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PaymentReminderWatcher @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val finance: FinanceRepository,
    private val sync: NotificationSync,
) {
    private var started = false
    private val tick = MutableStateFlow(0L)

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            while (true) {
                delay(30 * 60_000L)
                tick.value = System.currentTimeMillis()
            }
        }
        scope.launch {
            userRepository.observeMe()
                .flatMapLatest { m ->
                    if (m == null || m.familyId.isBlank()) flowOf(emptyList<RecurringPayment>() to emptyList<Member>())
                    else combine(finance.observeRecurring(m.familyId), familyRepository.observeMembers(m.familyId), tick) { p, mem, _ -> p to mem }
                }
                .collect { (payments, members) ->
                    if (payments.isNotEmpty()) sync.handlePaymentReminders(payments, members)
                }
        }
    }
}
