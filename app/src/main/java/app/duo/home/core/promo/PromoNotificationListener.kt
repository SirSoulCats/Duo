package app.duo.home.core.promo

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Слушатель уведомлений: присылает тексты пушей других приложений в [PromoCollector].
 *
 * Доступ выдаётся пользователем в системных настройках («Слушатель уведомлений»);
 * без доступа сервис просто не запускается. Читается только текст уведомления,
 * обработка — локально, ничего не отправляется наружу.
 */
@AndroidEntryPoint
class PromoNotificationListener : NotificationListenerService() {

    @Inject lateinit var collector: PromoCollector
    @Inject lateinit var parcels: app.duo.home.core.parcel.ParcelCollector

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return // свои уведомления не разбираем (иначе цикл)
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        scope.launch {
            collector.ingestNotification(sbn.packageName, title, text)
            parcels.ingestNotification(sbn.packageName, title, text)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
