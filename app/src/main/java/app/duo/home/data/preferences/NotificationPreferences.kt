package app.duo.home.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

private val Context.notificationDataStore: DataStore<Preferences> by preferencesDataStore(name = "notifications")

/** Настройки уведомлений и заботы: тихие часы, батарея, аппаратная кнопка. Локальные для устройства. */
data class NotificationSettings(
    /** Тихие часы: обычные уведомления приходят беззвучно (канал «Тихие часы»). */
    val quietEnabled: Boolean = true,
    /** Начало/конец тихих часов в минутах от полуночи. */
    val quietFromMinutes: Int = 23 * 60,
    val quietToMinutes: Int = 8 * 60,
    /** Срочные «подпихивания» и «тыки»-срочно пробиваются сквозь тихие часы. */
    val urgentBreaksThrough: Boolean = true,
    /** Делиться зарядом батареи с партнёром. */
    val shareBattery: Boolean = true,
    /** Сообщать партнёру, когда у меня садится батарея (≤ порога, не на зарядке). */
    val lowBatteryAlerts: Boolean = true,
    /** Уведомлять меня, когда партнёр меняет статус (не только «Еду домой»). */
    val statusChangeAlerts: Boolean = false,
    /** Код аппаратной клавиши для быстрого действия (0 — не назначена). */
    val hardwareKeyCode: Int = 0,
    /** Что делает аппаратная клавиша: status / add / capture (см. [app.duo.home.quick.QuickAction]). */
    val hardwareKeyAction: String = "status",
    /** Долгое зажатие кнопки громкости (≥ 600 мс) открывает быструю шторку Duo. */
    val volumeLongPressQuickAdd: Boolean = false,
    /** При закрытии задачи спрашивать «Кто выполнил?» (диалог Я / партнёр / вместе). false — владелец = отметивший. */
    val completionOwnerAsk: Boolean = false,
    /** Glyph-подсветка на уведомления и прогресс (Nothing Phone). */
    val glyphEnabled: Boolean = false,
) {
    fun isQuietNow(now: LocalTime = LocalTime.now()): Boolean {
        if (!quietEnabled) return false
        val m = now.hour * 60 + now.minute
        return if (quietFromMinutes <= quietToMinutes) m in quietFromMinutes until quietToMinutes
        else m >= quietFromMinutes || m < quietToMinutes
    }

    companion object {
        const val LOW_BATTERY_THRESHOLD = 15
        fun label(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
    }
}

@Singleton
class NotificationPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val QUIET = booleanPreferencesKey("quiet_enabled")
        val QUIET_FROM = intPreferencesKey("quiet_from")
        val QUIET_TO = intPreferencesKey("quiet_to")
        val URGENT = booleanPreferencesKey("urgent_breaks_through")
        val SHARE_BATTERY = booleanPreferencesKey("share_battery")
        val LOW_BATTERY = booleanPreferencesKey("low_battery_alerts")
        val STATUS_ALERTS = booleanPreferencesKey("status_change_alerts")
        val HW_KEY = intPreferencesKey("hardware_key_code")
        val HW_ACTION = stringPreferencesKey("hardware_key_action")
        val VOL_QUICK = booleanPreferencesKey("volume_long_press_quick_add")
        val OWNER_ASK = booleanPreferencesKey("completion_owner_ask")
        val GLYPH = booleanPreferencesKey("glyph_enabled")
        val LAST_BATTERY = intPreferencesKey("last_battery_sent")
        val LAST_LOW_BATTERY_DAY = stringPreferencesKey("last_low_battery_day")
    }

    val settings: Flow<NotificationSettings> = context.notificationDataStore.data.map { p ->
        val d = NotificationSettings()
        NotificationSettings(
            quietEnabled = p[Keys.QUIET] ?: d.quietEnabled,
            quietFromMinutes = p[Keys.QUIET_FROM] ?: d.quietFromMinutes,
            quietToMinutes = p[Keys.QUIET_TO] ?: d.quietToMinutes,
            urgentBreaksThrough = p[Keys.URGENT] ?: d.urgentBreaksThrough,
            shareBattery = p[Keys.SHARE_BATTERY] ?: d.shareBattery,
            lowBatteryAlerts = p[Keys.LOW_BATTERY] ?: d.lowBatteryAlerts,
            statusChangeAlerts = p[Keys.STATUS_ALERTS] ?: d.statusChangeAlerts,
            hardwareKeyCode = p[Keys.HW_KEY] ?: d.hardwareKeyCode,
            hardwareKeyAction = p[Keys.HW_ACTION] ?: d.hardwareKeyAction,
            volumeLongPressQuickAdd = p[Keys.VOL_QUICK] ?: d.volumeLongPressQuickAdd,
            completionOwnerAsk = p[Keys.OWNER_ASK] ?: d.completionOwnerAsk,
            glyphEnabled = p[Keys.GLYPH] ?: d.glyphEnabled,
        )
    }

    suspend fun current(): NotificationSettings = settings.first()

    suspend fun update(block: (NotificationSettings) -> NotificationSettings) {
        val next = block(current())
        context.notificationDataStore.edit { p ->
            p[Keys.QUIET] = next.quietEnabled
            p[Keys.QUIET_FROM] = next.quietFromMinutes
            p[Keys.QUIET_TO] = next.quietToMinutes
            p[Keys.URGENT] = next.urgentBreaksThrough
            p[Keys.SHARE_BATTERY] = next.shareBattery
            p[Keys.LOW_BATTERY] = next.lowBatteryAlerts
            p[Keys.STATUS_ALERTS] = next.statusChangeAlerts
            p[Keys.HW_KEY] = next.hardwareKeyCode
            p[Keys.HW_ACTION] = next.hardwareKeyAction
            p[Keys.VOL_QUICK] = next.volumeLongPressQuickAdd
            p[Keys.OWNER_ASK] = next.completionOwnerAsk
            p[Keys.GLYPH] = next.glyphEnabled
        }
    }

    /** Последний отправленный партнёру уровень заряда — чтобы не писать в Firestore каждые 15 минут без изменений. */
    suspend fun lastBatterySent(): Int? = context.notificationDataStore.data.map { it[Keys.LAST_BATTERY] }.first()
    suspend fun markBatterySent(level: Int) {
        context.notificationDataStore.edit { it[Keys.LAST_BATTERY] = level }
    }

    /** День (yyyy-MM-dd), когда партнёру уже сообщали о севшей батарее — одно предупреждение в день. */
    suspend fun lastLowBatteryDay(): String? = context.notificationDataStore.data.map { it[Keys.LAST_LOW_BATTERY_DAY] }.first()
    suspend fun markLowBatteryDay(day: String) {
        context.notificationDataStore.edit { it[Keys.LAST_LOW_BATTERY_DAY] = day }
    }
}
