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

    /**
     * Запланированная задача в календаре: событие на день срока (весь день) или на время [dueTime] (час, напоминание за 30 мин).
     * @param dueDate локальная полночь дня срока (epoch millis).
     * @return id события или null, если календаря/разрешения нет.
     */
    fun insertPlanned(context: Context, title: String, description: String, dueDate: Long, dueTime: String): Long? {
        val calendarId = primaryCalendarId(context) ?: return null
        val values = plannedValues(title, description, dueDate, dueTime).apply { put(CalendarContract.Events.CALENDAR_ID, calendarId) }
        return runCatching {
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return null
            val id = uri.lastPathSegment?.toLongOrNull() ?: return null
            if (dueTime.isNotBlank()) {
                val reminder = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, id)
                    put(CalendarContract.Reminders.MINUTES, 30)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminder)
            }
            id
        }.getOrNull()
    }

    /** Перенести/переименовать запланированное событие. @return false, если события уже нет. */
    fun updatePlanned(context: Context, eventId: Long, title: String, description: String, dueDate: Long, dueTime: String): Boolean {
        if (!hasPermission(context)) return false
        val values = plannedValues(title, description, dueDate, dueTime)
        return runCatching { context.contentResolver.update(eventUri(eventId), values, null, null) > 0 }.getOrDefault(false)
    }

    /** Пометить запланированное событие выполненным: «✅ Название» и описание с временем. */
    fun markDone(context: Context, eventId: Long, title: String, done: Boolean): Boolean {
        if (!hasPermission(context)) return false
        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, if (done) "✅ $title" else title)
            put(CalendarContract.Events.DESCRIPTION, if (done) "Выполнено в Duo" else "Запланировано в Duo")
        }
        return runCatching { context.contentResolver.update(eventUri(eventId), values, null, null) > 0 }.getOrDefault(false)
    }

    fun deleteEvent(context: Context, eventId: Long): Boolean {
        if (!hasPermission(context)) return false
        return runCatching { context.contentResolver.delete(eventUri(eventId), null, null) > 0 }.getOrDefault(false)
    }

    private fun eventUri(eventId: Long) = android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)

    private fun plannedValues(title: String, description: String, dueDate: Long, dueTime: String): ContentValues = ContentValues().apply {
        put(CalendarContract.Events.TITLE, title)
        put(CalendarContract.Events.DESCRIPTION, description)
        val (start, end, allDay) = plannedWindow(dueDate, dueTime)
        put(CalendarContract.Events.DTSTART, start)
        put(CalendarContract.Events.DTEND, end)
        put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
        put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else TimeZone.getDefault().id)
        put(CalendarContract.Events.HAS_ALARM, if (allDay) 0 else 1)
    }

    /**
     * Окно события: без времени — весь день (для all-day CalendarContract требует полночь в UTC),
     * со временем «HH:mm» — час начиная с этого времени в локальной зоне.
     */
    fun plannedWindow(dueDate: Long, dueTime: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Triple<Long, Long, Boolean> {
        val day = java.time.Instant.ofEpochMilli(dueDate).atZone(zone).toLocalDate()
        val time = runCatching { java.time.LocalTime.parse(dueTime) }.getOrNull()
        return if (time == null) {
            val start = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            Triple(start, start + 24 * 60 * 60_000L, true)
        } else {
            val start = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
            Triple(start, start + 60 * 60_000L, false)
        }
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
