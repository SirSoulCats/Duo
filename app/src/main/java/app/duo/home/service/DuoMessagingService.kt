package app.duo.home.service

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.duo.home.MainActivity
import app.duo.home.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Пуш от партнёра: «подпихнуть» задачу, «посылка приехала», «я дома».
 *
 * Тон уведомлений — тёплый и короткий. Никаких «ВНИМАНИЕ!»: Duo не пугает,
 * а передаёт заботу. Показываем только понятные действия и ровно один тап до раздела.
 *
 * Примечание: пушей может не быть вовсе (Firebase не настроен или пользователь
 * отключил уведомления) — сервис обязан молча завершиться, ничего не ломая.
 */
class DuoMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Сохраняем токен локально, чтобы при следующем запуске приложения
        // привязать его к «семье» без лишней сети здесь, в сервисе.
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_TOKEN, token).apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val channel = data["channel"] ?: DuoNotificationChannels.NUDGE_URGENT
        val title = data["title"] ?: message.notification?.title ?: "Duo"
        val body = data["body"] ?: message.notification?.body ?: ""
        if (body.isBlank()) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data["deeplink"]?.let { putExtra(EXTRA_DEEPLINK, it) }
        }
        val pending = PendingIntent.getActivity(
            this,
            data["id"]?.hashCode() ?: 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification_duo)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(
                data["id"]?.hashCode() ?: System.currentTimeMillis().toInt(),
                notification,
            )
        }
    }

    companion object {
        const val EXTRA_DEEPLINK = "duo_deeplink"
        private const val PREFS = "duo_fcm"
        private const val KEY_TOKEN = "pending_token"

        /** Токен, полученный до входа в аккаунт. Забираем при привязке устройства. */
        fun pendingToken(context: android.content.Context): String? =
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, null)

        fun clearPendingToken(context: android.content.Context) {
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .edit().remove(KEY_TOKEN).apply()
        }
    }
}
