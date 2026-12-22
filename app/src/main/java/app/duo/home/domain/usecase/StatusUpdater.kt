package app.duo.home.domain.usecase

import android.content.Context
import app.duo.home.core.util.BatteryReader
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.PartnerPush
import app.duo.home.sync.NotificationSync
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Единая точка смены «статуса заботы»: пишет статус в Firestore, прикладывает заряд батареи
 * (если включено «Делиться зарядом») и, когда указано ETA, будит телефон партнёра прямым push-ом.
 * Используется с экрана «Сегодня», из плитки шторки, виджета и аппаратной кнопки.
 *
 * v0.8.3: заряд и ETA- push уходят **строго с основного смартфона**
 * ([StatusPrimaryDevice], `isPrimaryForStatus == true`) — второе устройство не перетирает статус.
 */
@Singleton
class StatusUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dashboard: DashboardRepository,
    private val prefs: NotificationPreferences,
    private val localState: LocalStatePreferences,
    private val partnerPush: PartnerPush,
) {
    suspend fun set(me: Member, partner: Member?, emoji: String, text: String, etaMinutes: Int? = null): Result<Unit> {
        if (me.familyId.isBlank()) return Result.failure(IllegalStateException("Нет пары"))
        val isPrimary = StatusPrimaryDevice.isPrimary(me, localState.deviceId())
        val bat = if (isPrimary && prefs.current().shareBattery) BatteryReader.read(context) else null
        val eta = if (isPrimary) etaMinutes else null
        val device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        return dashboard.setMyStatus(me.familyId, me.uid, emoji, text, device, eta, bat?.level, bat?.charging).onSuccess {
            if (eta != null && partner != null) {
                val name = me.customNicknameByPartner.ifBlank { me.displayName }
                // Ключ = uid + updatedAt. updatedAt ставится при записи, поэтому читаем свежий статус и берём его метку —
                // получатель вычислит тот же ключ из Firestore, и уведомление не задвоится.
                val mine = runCatching { dashboard.fetchStatuses(me.familyId).getOrNull()?.firstOrNull { it.uid == me.uid } }.getOrNull()
                if (mine != null) {
                    partnerPush.send(
                        partner = partner,
                        key = NotificationSync.etaKey(me.uid, mine.updatedAt),
                        channelId = DuoNotificationChannels.ETA_HOME,
                        title = NotificationSync.etaTitle(name),
                        body = NotificationSync.etaText(mine),
                        deepLink = "today",
                    )
                }
            }
        }
    }
}
