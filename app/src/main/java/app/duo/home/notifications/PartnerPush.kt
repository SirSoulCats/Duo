package app.duo.home.notifications

import app.duo.home.data.dev.DevFakePartner
import app.duo.home.data.model.Member
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Исходящие push-сигналы партнёру: «тык», «подпихнуть», «еду домой», «батарея села».
 * Данные дублируются в Firestore (источник правды), а push лишь будит телефон партнёра —
 * приёмник [DuoMessagingService] показывает уведомление через [app.duo.home.sync.NotificationSync.showOnce],
 * поэтому дубликатов с foreground-слушателями и фоновой проверкой не бывает: один ключ — один показ.
 */
@Singleton
class PartnerPush @Inject constructor(
    private val sender: FcmDirectSender,
) {
    val isConfigured: Boolean get() = sender.isConfigured

    /**
     * @param key ключ дедупликации — тот же, что вычислит получатель из данных Firestore
     *            (`poke:{id}`, `nudge:{taskId}:{nudgedAt}`, `eta:{uid}:{updatedAt}`, `lowbat:{uid}:{lowBatteryAt}`).
     */
    suspend fun send(partner: Member, key: String, channelId: String, title: String, body: String, deepLink: String?): Int {
        if (DevFakePartner.isFake(partner.uid)) return 0
        val tokens = partner.devices.map { it.fcmToken }.filter { it.isNotBlank() }
        if (tokens.isEmpty()) return 0
        val data = buildMap {
            put("key", key)
            put("channel", channelId)
            put("title", title)
            put("body", body)
            put("notificationId", (key.hashCode() and 0x7fffffff).toString())
            deepLink?.let { put("deepLink", it) }
        }
        return sender.send(tokens, data)
    }
}
