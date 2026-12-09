package com.sirsoulcats.duo.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result as WorkResult
import androidx.work.WorkerParameters
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.repository.FcmTokenRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Периодически подтверждает актуальность FCM-токена; при ошибке сети WorkManager повторит попытку. */
@HiltWorker
class FcmTokenSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val fcmTokenRepository: FcmTokenRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): WorkResult = fcmTokenRepository.syncCurrentToken().fold(
        onSuccess = { WorkResult.success() },
        onFailure = { error ->
            val kind = (error as? DuoException)?.kind ?: DuoErrorKind.UNKNOWN
            val retriable = kind == DuoErrorKind.NETWORK || kind == DuoErrorKind.UNKNOWN
            if (retriable && runAttemptCount < MAX_ATTEMPTS) WorkResult.retry() else WorkResult.failure()
        },
    )

    companion object {
        const val UNIQUE_NAME = "fcm-token-sync"
        private const val MAX_ATTEMPTS = 4
    }
}
