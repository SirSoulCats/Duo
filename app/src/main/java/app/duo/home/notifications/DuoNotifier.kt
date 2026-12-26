package app.duo.home.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.duo.home.MainActivity
import app.duo.home.R
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.nothing.DuoGlyphManager
import app.duo.home.core.nothing.GlyphPatterns
import app.duo.home.data.preferences.AppearancePreferences
import app.duo.home.data.preferences.NotificationPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Показ уведомлений в стиле текущего «мира»:
 * - Cozy: стандартный Material-стиль;
 * - Nothing: капс-заголовок с красной точкой, красный акцент и короткое вибро (стандартный стиль — без RemoteViews).
 */
@Singleton
class DuoNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appearance: AppearancePreferences,
    private val notificationPrefs: NotificationPreferences,
    private val haptics: DuoHaptics,
) {

    /** Разрешение выдано и уведомления приложения не выключены в системных настройках. */
    fun canPost(): Boolean =
        (android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Канал не заблокирован пользователем (иначе система молча отбросит уведомление). */
    fun channelEnabled(channelId: String): Boolean {
        val ch = NotificationManagerCompat.from(context).getNotificationChannel(channelId) ?: return true
        return ch.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }

    /**
     * Показать уведомление. Возвращает true, если оно реально отправлено системе — вызывающие
     * помечают событие «показанным» только в этом случае, иначе оно дождётся разрешения.
     */
    // canPost() в начале функции проверяет POST_NOTIFICATIONS (API 33+) и areNotificationsEnabled().
    // suspend: чтение DataStore (nothingMode/тихие часы) — из корутины, без runBlocking на главном потоке (FCM приходит в main).
    @SuppressLint("MissingPermission")
    suspend fun show(id: Int, channelId: String, title: String, text: String, deepLink: String? = null): Boolean {
        if (!canPost()) return false
        val nothingMode = runCatching { appearance.current().nothingMode }.getOrDefault(false)
        // Тихие часы: обычные уведомления уходят в беззвучный канал; срочные (если разрешено) — как есть.
        val quiet = runCatching { notificationPrefs.current() }.getOrNull()
        val effectiveChannel = when {
            quiet == null || !quiet.isQuietNow() -> channelId
            channelId in DuoNotificationChannels.ALWAYS_LOUD -> channelId
            quiet.urgentBreaksThrough && channelId == DuoNotificationChannels.NUDGE_URGENT -> channelId
            else -> DuoNotificationChannels.QUIET
        }
        if (!channelEnabled(effectiveChannel)) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            deepLink?.let { putExtra(MainActivity.EXTRA_DEEP_LINK, it) }
        }
        val pending = PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, effectiveChannel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (effectiveChannel == DuoNotificationChannels.QUIET) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)

        if (nothingMode) {
            // Без кастомных RemoteViews: на части прошивок (в т.ч. Nothing OS) системе не удавалось их
            // раздуть, и уведомление молча отбрасывалось. Стиль задаём стандартными средствами:
            // капс + разрядка в заголовке, красная точка, красный акцент, короткое вибро.
            builder
                .setContentTitle(nothingTitle(title))
                .setSubText("DUO · ${nothingLine(channelId)}")
                .setStyle(NotificationCompat.BigTextStyle().bigText(text).setBigContentTitle(nothingTitle(title)))
                .setColor(0xFFD71921.toInt())
            if (effectiveChannel != DuoNotificationChannels.QUIET) {
                builder.setVibrate(longArrayOf(0, 30, 40, 30))
                runCatching { haptics.nothingPulse() }
            }
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(text))
        }

        return runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }.isSuccess
            .also { posted -> if (posted) fireGlyphPattern(effectiveChannel) }
    }

    /** Glyph-паттерн канала уведомления (настройки «Глифы»; тихие часы и живой прогресс — null). */
    private suspend fun fireGlyphPattern(channelId: String) {
        if (!glyphEnabledNow()) return
        val pattern = GlyphPatterns.patternForChannel(channelId) ?: return
        DuoGlyphManager.playPattern(pattern)
    }

    /**
     * Тумблер «Глифы» из DataStore — читаем напрямую, а не из кэша: пуш может прийти в
     * фоновый процесс, где MainActivity ещё не стартовал и кэш [DuoGlyphManager.enabled] пуст.
     */
    private suspend fun glyphEnabledNow(): Boolean =
        runCatching { notificationPrefs.current().glyphEnabled }.getOrDefault(false)

    /**
     * Постоянное уведомление с прогрессом (режим «В магазине»): тихое, не смахивается,
     * обновляется без повторного сигнала. На Android 16 показывается как Live Update, где поддерживается.
     */
    // canPost() в начале функции проверяет POST_NOTIFICATIONS (API 33+) и areNotificationsEnabled().
    @SuppressLint("MissingPermission")
    suspend fun showProgress(id: Int, channelId: String, title: String, text: String, progress: Int, max: Int) {
        if (!canPost()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DEEP_LINK, "shopping")
        }
        val pending = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(max.coerceAtLeast(1), progress.coerceIn(0, max.coerceAtLeast(1)), false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
        // Glyph-прогресс «В магазине» / ETA: живая полоса на кольце C (24-светодиодная шкала Duo).
        if (glyphEnabledNow() && max > 0) {
            DuoGlyphManager.setProgress(GlyphPatterns.progressLeds(progress, max))
        }
    }

    /**
     * Живая «капсула» в статус-баре (Android 15/16 Live Pill / Magic Capsule): постоянное
     * уведомление с обратным отсчётом хронометра — для статуса «Еду домой (ETA)»
     * (`CATEGORY_NAVIGATION`) и кулинарных таймеров (`CATEGORY_ALARM`).
     * `setShortCriticalText` появился в Android 16 — вызываем через рефлексию, на старых
     * версиях молча пропускаем.
     */
    @SuppressLint("MissingPermission")
    fun showLive(
        id: Int,
        channelId: String,
        title: String,
        text: String,
        whenMillis: Long,
        countdown: Boolean = true,
        category: String = NotificationCompat.CATEGORY_NAVIGATION,
        shortCritical: String? = null,
        deepLink: String? = null,
    ): Boolean {
        // canPost() в начале функции проверяет POST_NOTIFICATIONS (API 33+) и areNotificationsEnabled().
        if (!canPost()) return false
        if (!channelEnabled(channelId)) return false
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            deepLink?.let { putExtra(MainActivity.EXTRA_DEEP_LINK, it) }
        }
        val pending = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Framework-Builder (API 26+): у NotificationCompat нет setChronometerCountdown,
        // а живому отсчёту ETA/таймера он нужен.
        val builder = android.app.Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(whenMillis)
            .setUsesChronometer(true)
            .setChronometerCountDown(countdown)
            .setCategory(category)
            .setContentIntent(pending)
            .setPriority(android.app.Notification.PRIORITY_HIGH)
        shortCritical?.let { s ->
            runCatching {
                android.app.Notification.Builder::class.java
                    .getMethod("setShortCriticalText", String::class.java)
                    .invoke(builder, s)
            }
        }
        return runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }.isSuccess
    }

    /** Кикер Nothing-уведомления по каналу: «DUO · ПОСЫЛКА ЖДЁТ» и т.п. */
    private fun nothingLine(channelId: String): String = when (channelId) {
        DuoNotificationChannels.ETA_HOME -> "ЕДУ ДОМОЙ"
        DuoNotificationChannels.NUDGE_URGENT -> "СРОЧНО"
        DuoNotificationChannels.PARCEL_READY -> "ПОСЫЛКА ЖДЁТ"
        DuoNotificationChannels.TIMERS -> "ТАЙМЕР"
        DuoNotificationChannels.POKE -> "ТЫК"
        DuoNotificationChannels.POKE_LOVE -> "ТЫК · НЕЖНОСТИ"
        DuoNotificationChannels.PAYMENTS -> "ПЛАТЁЖ"
        DuoNotificationChannels.HOUSE -> "ДОМ"
        DuoNotificationChannels.SHOPPING_LIVE -> "В МАГАЗИНЕ"
        DuoNotificationChannels.QUIET -> "ТИХИЕ ЧАСЫ"
        else -> "НОВОСТИ ДОМА"
    }

    /** «● ЗАГОЛОВОК» — моно-капс в духе Nothing OS. */
    private fun nothingTitle(title: String): String = "● " + title.uppercase()

    fun cancel(id: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(id) }
    }
}
