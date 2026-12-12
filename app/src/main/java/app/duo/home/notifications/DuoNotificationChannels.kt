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
    const val POKE = "duo_poke"
    const val POKE_LOVE = "duo_poke_love"
    const val SHOPPING_LIVE = "duo_shopping_live"
    const val PAYMENTS = "duo_payments"
    const val HOUSE = "duo_house"
    const val QUIET = "duo_quiet"
    const val VPN = "duo_vpn"

    /** Каналы, которые не приглушаются тихими часами (постоянный прогресс и таймеры, которые человек сам запустил). */
    val ALWAYS_LOUD: Set<String> = setOf(SHOPPING_LIVE, TIMERS)

    data class Spec(val id: String, val name: String, val description: String, val importance: Int, val vibration: LongArray?)

    private val specs = listOf(
        Spec(GENERAL, "Общие уведомления Duo", "Новости дома: задачи, покупки, прочее", NotificationManager.IMPORTANCE_DEFAULT, null),
        Spec(ETA_HOME, "Еду домой (ETA)", "Партнёр в пути: обратный отсчёт до дома", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 40, 60, 40)),
        Spec(NUDGE_URGENT, "Срочные «подпихивания»", "Партнёр просит внимания прямо сейчас", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 60, 80, 60, 80, 60)),
        Spec(PARCEL_READY, "Посылка приехала", "Заказ ждёт в пункте выдачи", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 30, 40, 30)),
        Spec(TIMERS, "Кулинарные таймеры", "Таймеры из шагов рецепта", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 100, 100, 100)),
        Spec(POKE, "«Тык» от партнёра", "Короткое сообщение, чтобы привлечь внимание: «возьми телефон», «иди кушать»", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 50, 50, 50)),
        Spec(SHOPPING_LIVE, "Режим «В магазине»", "Тихий прогресс списка покупок, пока вы в магазине", NotificationManager.IMPORTANCE_LOW, null),
        Spec(PAYMENTS, "Регулярные платежи", "Напоминания за 5, 3, 2 дня и за день до срока: ЖКХ, аренда, подписки", NotificationManager.IMPORTANCE_DEFAULT, longArrayOf(0, 40, 60, 40)),
        Spec(HOUSE, "Дом: даты и ТО", "Радар дат (за N дней и в день) и дела по дому, которым пора", NotificationManager.IMPORTANCE_DEFAULT, longArrayOf(0, 40, 60, 40)),
        Spec(QUIET, "Тихие часы", "Сюда беззвучно попадают обычные уведомления ночью (настраивается в «Уведомления и забота»)", NotificationManager.IMPORTANCE_LOW, null),
        Spec(POKE_LOVE, "«Тык» — нежности", "«Скучаю», «обними меня», «спокойной ночи»", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 35, 120, 35, 120, 90)),
        Spec(VPN, "Duo VPN", "Системный сервис обхода: Telegram, YouTube, Instagram, Discord", NotificationManager.IMPORTANCE_LOW, null),
    )

    /** Канал для «тыка» по его виду: нежности, срочные и обычные — чтобы на Nothing Phone у каждого был свой Glyph-паттерн. */
    fun forPoke(kind: String): String = when (kind) {
        "love" -> POKE_LOVE
        "urgent" -> NUDGE_URGENT
        else -> POKE
    }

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
                lightColor = 0xFFD71921.toInt()
            }
            nm.createNotificationChannel(channel)
        }
    }
}
