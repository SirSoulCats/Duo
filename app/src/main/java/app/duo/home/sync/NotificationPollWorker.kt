package app.duo.home.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.duo.home.core.util.Dates
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.PokeRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Фоновая проверка уведомлений, когда процесс приложения убит и snapshot-слушатели не работают:
 * раз в ~15 минут (минимум WorkManager) читаем с сервера свежие «тыки», «подпихи» и регулярные платежи
 * и показываем то, что ещё не показывали ([NotificationSync] дедуплицирует по ключам).
 *
 * Это клиентская страховка до серверных push-ей (Cloud Functions, Фаза 6): задержка до 15 минут,
 * в Doze — дольше. Пока процесс жив, уведомления приходят мгновенно через watcher-ы.
 */
@HiltWorker
class NotificationPollWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val pokes: PokeRepository,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val sync: NotificationSync,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (auth.currentUid == null) return Result.success()
        val me = userRepository.getMe() ?: return Result.success()
        if (me.familyId.isBlank()) return Result.success()
        val fid = me.familyId
        val members = withTimeoutOrNull(15_000L) { familyRepository.observeMembers(fid).first() }.orEmpty()

        var failed = false
        pokes.fetchRecent(fid, Dates.now() - NotificationSync.POKE_TTL_MS)
            .onSuccess { sync.handlePokes(me, it, members) }
            .onFailure { failed = true }
        tasks.fetchOpen(fid)
            .onSuccess { sync.handleNudges(me, it, members) }
            .onFailure { failed = true }
        finance.fetchRecurring(fid)
            .onSuccess { sync.handlePaymentReminders(it, members) }
            .onFailure { failed = true }
        return if (failed && runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "duo_notification_poll"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<NotificationPollWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
