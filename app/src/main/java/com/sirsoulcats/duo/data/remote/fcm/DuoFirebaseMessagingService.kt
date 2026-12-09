package com.sirsoulcats.duo.data.remote.fcm

import com.google.firebase.messaging.FirebaseMessagingService
import com.sirsoulcats.duo.domain.repository.FcmTokenRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Обновляет FCM-токен участника в Firestore. Пуши появятся в следующих фазах. */
@AndroidEntryPoint
class DuoFirebaseMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var fcmTokenRepository: FcmTokenRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        serviceScope.launch { fcmTokenRepository.saveTokenForCurrentUser(token) }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
