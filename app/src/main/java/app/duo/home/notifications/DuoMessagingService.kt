package app.duo.home.notifications

import app.duo.home.domain.repository.UserRepository
import app.duo.home.sync.NotificationSync
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Приём FCM: обновление токена устройства и показ уведомления от партнёра. */
@AndroidEntryPoint
class DuoMessagingService : FirebaseMessagingService() {

    @Inject lateinit var userRepository: UserRepository
    @Inject lateinit var notifier: DuoNotifier
    @Inject lateinit var sync: NotificationSync

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { userRepository.updateFcmToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: "Duo"
        val body = data["body"] ?: message.notification?.body ?: ""
        val channel = data["channel"]?.takeIf { it.startsWith("duo_") } ?: DuoNotificationChannels.GENERAL
        val id = data["notificationId"]?.toIntOrNull() ?: (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val key = data["key"]
        if (key.isNullOrBlank()) {
            // onMessageReceived приходит в главный поток — показ уводим в корутину (notifier читает DataStore).
            scope.launch { notifier.show(id = id, channelId = channel, title = title, text = body, deepLink = data["deepLink"]) }
        } else {
            // Ключ общий с Firestore-слушателями: кто первый показал — тот и показал, второго раза не будет.
            scope.launch { sync.showOnce(key = key, id = id, channelId = channel, title = title, text = body, deepLink = data["deepLink"]) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
