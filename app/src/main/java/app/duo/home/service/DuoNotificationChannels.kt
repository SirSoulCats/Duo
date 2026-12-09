package app.duo.home.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import app.duo.home.R

/**
 * Отдельные каналы уведомлений — не «для порядка», а ради Glyph Interface.
 *
 * На Nothing Phone 3a Pro Essential Glyph привязывается к каналу: разные каналы можно
 * подсветить разными световыми паттернами (полоски Glyph на задней крышке). Плюс так
 * пользователь может точечно отключить звук для «Еду домой», но оставить «подпих».
 *
 * Live Updates (Android 16) требуют отдельный канал с IMPORTANCE_HIGH и без блокировки:
 * прогресс-бар на локскрине показывается только для «живых» уведомлений.
 */
object DuoNotificationChannels {

    const val ETA_HOME = "duo_eta_home"
    const val NUDGE_URGENT = "duo_nudge_urgent"
    const val PARCEL_READY = "duo_parcel_ready"
    const val TIMERS = "duo_timers"
    const val COZY = "duo_cozy"
    const val LIVE_UPDATE = "duo_live_updates"

    fun createAll(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        manager.createNotificationChannel(
            channel(
                context, LIVE_UPDATE, "Живые обновления",
                "Прогресс в пути домой, в магазине и на кухне — на экране блокировки.",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )

        manager.createNotificationChannel(
            channel(
                context, ETA_HOME, context.getString(R.string.channel_eta_home_name),
                context.getString(R.string.channel_eta_home_desc),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 40, 60, 40)
                setSound(null, null)
            }
        )

        manager.createNotificationChannel(
            channel(
                context, NUDGE_URGENT, context.getString(R.string.channel_nudge_urgent_name),
                context.getString(R.string.channel_nudge_urgent_desc),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                enableVibration(true)
                // Фирменный короткий паттерн Duo: два касания — «я тут, рядом».
                vibrationPattern = longArrayOf(0, 30, 40, 30)
                enableLights(true)
                lightColor = 0xFFFF0000.toInt()
            }
        )

        manager.createNotificationChannel(
            channel(
                context, PARCEL_READY, context.getString(R.string.channel_parcel_ready_name),
                context.getString(R.string.channel_parcel_ready_desc),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 25, 45, 25, 45, 25)
            }
        )

        manager.createNotificationChannel(
            channel(
                context, TIMERS, context.getString(R.string.channel_timers_name),
                context.getString(R.string.channel_timers_desc),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 20, 30, 20)
                enableLights(true)
                lightColor = 0xFFFF0000.toInt()
            }
        )

        manager.createNotificationChannel(
            channel(
                context, COZY, context.getString(R.string.channel_cozy_name),
                context.getString(R.string.channel_cozy_desc),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                enableVibration(false)
                setSound(
                    android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .build(),
                )
            }
        )
    }

    private fun channel(
        context: Context,
        id: String,
        name: String,
        description: String,
        importance: Int,
    ) = NotificationChannel(id, name, importance).apply {
        this.description = description
        setShowBadge(true)
    }
}
