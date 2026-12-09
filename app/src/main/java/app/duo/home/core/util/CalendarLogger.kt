package app.duo.home.core.util

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.util.TimeZone

/**
 * Автозапись «✅ {название}» в личный календарь пользователя (Google Calendar) через CalendarContract.
 * Ничего не синхронизируем сами — событие попадает в аккаунт, который синхронизирует сам Android.
 */
object CalendarLogger {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Первичный календарь владельца (Google), иначе любой доступный для записи. */
    fun primaryCalendarId(context: Context): Long? {
        if (!hasPermission(context)) return null
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
        val candidates = mutableListOf<Triple<Long, Boolean, Boolean>>() // id, primary, google
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val access = c.getInt(3)
                if (access < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                val id = c.getLong(0)
                val primary = c.getInt(1) == 1
                val google = c.getString(2) == "com.google"
                candidates += Triple(id, primary, google)
            }
        }
        return candidates.firstOrNull { it.second && it.third }?.first
            ?: candidates.firstOrNull { it.third }?.first
            ?: candidates.firstOrNull { it.second }?.first
            ?: candidates.firstOrNull()?.first
    }

    /** @return true, если событие записано. */
    fun logCompletedTask(context: Context, title: String, doneAt: Long, durationMinutes: Int = 30): Boolean {
        val calendarId = primaryCalendarId(context) ?: return false
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, "✅ $title")
            put(CalendarContract.Events.DESCRIPTION, "Выполнено в Duo")
            put(CalendarContract.Events.DTSTART, doneAt - durationMinutes * 60_000L)
            put(CalendarContract.Events.DTEND, doneAt)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        return runCatching { context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null }.getOrDefault(false)
    }
}
