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
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.UserRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Периодически обновляет `lastActiveAt` и FCM-токен текущего устройства,
 * чтобы партнёр и «основной телефон» определялись корректно при нескольких смартфонах.
 */
@HiltWorker
class DeviceHeartbeatWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (auth.currentUid == null) {
            // Вышли (или не входили) — локально сбрасываем FCM-токен (план Q5):
            // при штатном выходе запись устройства уже удалена, здесь добиваем случай,
            // когда приложение было убито до завершения очистки.
            runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken() }
            return Result.success()
        }
        return userRepository.registerCurrentDevice().fold(
            onSuccess = { Result.success() },
            onFailure = { Result.retry() },
        )
    }

    companion object {
        private const val UNIQUE_NAME = "duo_device_heartbeat"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DeviceHeartbeatWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
