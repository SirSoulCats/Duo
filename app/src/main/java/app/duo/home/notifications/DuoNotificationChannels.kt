package app.duo.home.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/**
 * Строго разделённые каналы уведомлений.
 * На Nothing Phone (3a) Pro к каждому каналу можно привязать свой световой паттерн Essential Glyph.
 */
object DuoNotificationChannels {
    const val GENERAL = "duo_general"
    const val ETA_HOME = "duo_eta_home"
    const val NUDGE_URGENT = "duo_nudge_urgent"
    const val PARCEL_READY = "duo_parcel_ready"
    const val TIMERS = "duo_timers"

    data class Spec(val id: String, val name: String, val description: String, val importance: Int, val vibration: LongArray?)

    private val specs = listOf(
        Spec(GENERAL, "Общие уведомления Duo", "Новости дома: задачи, покупки, прочее", NotificationManager.IMPORTANCE_DEFAULT, null),
        Spec(ETA_HOME, "Еду домой (ETA)", "Партнёр в пути: обратный отсчёт до дома", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 40, 60, 40)),
        Spec(NUDGE_URGENT, "Срочные «подпихивания»", "Партнёр просит внимания прямо сейчас", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 60, 80, 60, 80, 60)),
        Spec(PARCEL_READY, "Посылка приехала", "Заказ ждёт в пункте выдачи", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 30, 40, 30)),
        Spec(TIMERS, "Кулинарные таймеры", "Таймеры из шагов рецепта", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 100, 100, 100)),
    )

    fun ensureCreated(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        specs.forEach { spec ->
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
                spec.vibration?.let {
                    enableVibration(true)
                    vibrationPattern = it
                }
                enableLights(true)
                lightColor = 0xFFFF0000.toInt()
            }
            nm.createNotificationChannel(channel)
        }
    }
}
