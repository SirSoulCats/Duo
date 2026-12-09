package app.duo.home.data.push

import android.util.Log
import app.duo.home.core.notifications.DuoNotificationChannels
import app.duo.home.core.notifications.DuoNotifier
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.firebase.FirebaseProvider
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/**
 * Приём пушей от партнёра (FCM HTTP v1).
 * Пуши приходят на ВСЕ устройства пользователя — канал и стиль выбираются по типу.
 */
@AndroidEntryPoint
class DuoMessagingService : FirebaseMessagingService() {

    @Inject lateinit var firebase: FirebaseProvider
    @Inject lateinit var familyRepository: FamilyRepository
    @Inject lateinit var preferencesRepository: app.duo.home.core.datastore.PreferencesRepository
    @Inject lateinit var notifier: DuoNotifier

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch {
            preferencesRepository.setFcmToken(token)
            val prefs = preferencesRepository.preferences.first()
            val familyId = prefs.familyId ?: return@launch
            val userId = firebase.auth?.currentUser?.uid ?: return@launch
            val deviceId = prefs.deviceId ?: return@launch
            runCatching {
                familyRepository.updateFcmToken(familyId, userId, deviceId, token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: "Duo"
        val body = data["body"] ?: message.notification?.body ?: ""
        val channel = when (data["type"]) {
            "eta" -> DuoNotificationChannels.ETA_HOME
            "parcel" -> DuoNotificationChannels.PARCEL_READY
            "timer" -> DuoNotificationChannels.TIMERS
            else -> DuoNotificationChannels.NUDGE_URGENT
        }

        scope.launch {
            val nothingStyle = preferencesRepository.preferences.first().nothingOsMode
            runCatching {
                notifier.notify(
                    channelId = channel,
                    notificationId = System.currentTimeMillis().toInt(),
                    title = title,
                    text = body,
                    nothingStyle = nothingStyle
                )
            }.onFailure { Log.w(TAG, "Не удалось показать уведомление", it) }
        }
    }

    private companion object {
        const val TAG = "DuoMessaging"
    }
}
