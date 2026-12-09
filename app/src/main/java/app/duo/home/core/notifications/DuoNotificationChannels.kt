package app.duo.home.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Раздельные каналы — чтобы на Nothing Phone 3a Pro к каждому
 * можно было привязать свой паттерн Glyph Interface (Essential Glyph).
 */
object DuoNotificationChannels {
    const val ETA_HOME = "duo_eta_home"
    const val NUDGE_URGENT = "duo_nudge_urgent"
    const val PARCEL_READY = "duo_parcel_ready"
    const val TIMERS = "duo_timers"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        fun channel(id: String, name: String, desc: String, importance: Int) =
            NotificationChannel(id, name, importance).apply {
                description = desc
                enableVibration(true)
                enableLights(true)
            }

        nm.createNotificationChannels(
            listOf(
                channel(ETA_HOME, "Еду домой", "Обратный отсчёт ETA партнёра", NotificationManager.IMPORTANCE_DEFAULT),
                channel(NUDGE_URGENT, "Подпихнуть", "Вежливые напоминания и срочные пуши", NotificationManager.IMPORTANCE_HIGH),
                channel(PARCEL_READY, "Посылка ждёт", "Посылка приехала в ПВЗ", NotificationManager.IMPORTANCE_HIGH),
                channel(TIMERS, "Таймеры", "Кулинарные таймеры и напоминания", NotificationManager.IMPORTANCE_HIGH)
            )
        )
    }
}
