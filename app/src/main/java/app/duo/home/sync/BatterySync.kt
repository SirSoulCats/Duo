package app.duo.home.sync

import android.content.Context
import app.duo.home.core.util.BatteryReader
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.data.preferences.NotificationSettings
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.usecase.StatusPrimaryDevice
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.PartnerPush
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Делимся зарядом с партнёром: пишем уровень в свой статус, когда он заметно изменился,
 * и один раз в день предупреждаем партнёра, если телефон садится (≤ порога и не на зарядке).
 * Вызывается при открытии приложения, при смене статуса и из фоновой проверки раз в 15 минут.
 *
 * v0.8.3: отправка **строго с основного смартфона** (`isPrimaryForStatus == true`) —
 * домашние устройства не перетирают статус партнёра.
 */
@Singleton
class BatterySync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: NotificationPreferences,
    private val localState: LocalStatePreferences,
    private val dashboard: DashboardRepository,
    private val push: PartnerPush,
) {
    suspend fun sync(me: Member, partner: Member?) {
        if (me.familyId.isBlank()) return
        if (!StatusPrimaryDevice.isPrimary(me, localState.deviceId())) return
        val settings = prefs.current()
        if (!settings.shareBattery) return
        val state = BatteryReader.read(context) ?: return
        val last = prefs.lastBatterySent()
        val low = state.level <= NotificationSettings.LOW_BATTERY_THRESHOLD && !state.charging
        val today = LocalDate.now().toString()
        val alertNow = low && settings.lowBatteryAlerts && prefs.lastLowBatteryDay() != today
        val changed = last == null || abs(last - state.level) >= 3 || (low && last > NotificationSettings.LOW_BATTERY_THRESHOLD)
        if (!changed && !alertNow) return
        val lowAt = if (alertNow) Dates.now() else null
        dashboard.updateMyBattery(me.familyId, me.uid, state.level, state.charging, lowAt).onSuccess {
            prefs.markBatterySent(state.level)
            if (alertNow && lowAt != null) {
                prefs.markLowBatteryDay(today)
                if (partner != null) {
                    val name = me.customNicknameByPartner.ifBlank { me.displayName }
                    push.send(
                        partner = partner,
                        key = "lowbat:${me.uid}:$lowAt",
                        channelId = DuoNotificationChannels.GENERAL,
                        title = "🔋 У $name садится телефон",
                        body = "Осталось ${state.level}% — если что-то важное, лучше написать сейчас.",
                        deepLink = "today",
                    )
                }
            }
        }
    }

    fun current(): BatteryReader.State? = BatteryReader.read(context)
}
