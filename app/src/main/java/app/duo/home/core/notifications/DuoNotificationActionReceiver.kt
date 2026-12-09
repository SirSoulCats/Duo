package app.duo.home.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Кнопки в уведомлениях Duo (например, «Отменить» для таймера или
 * «Забрал посылку»). Логика действий добавляется в фазах 5–8;
 * приёмник зарегистрирован с фазы 0, чтобы манифест был стабильным.
 */
class DuoNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DISMISS) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (notificationId <= 0) return
        context.getSystemService(android.app.NotificationManager::class.java)
            ?.cancel(notificationId)
    }

    companion object {
        const val ACTION_DISMISS = "app.duo.home.action.DISMISS"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
