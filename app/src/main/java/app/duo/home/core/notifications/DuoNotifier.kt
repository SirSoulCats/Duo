package app.duo.home.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import app.duo.home.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Уведомления Duo в двух стилях:
 *  • Cozy Material 3 — стандартный вид с акцентным цветом;
 *  • Nothing OS — `DecoratedCustomViewStyle`, matte black, dot-matrix,
 *    красная точка статуса и короткий фирменный вибро-паттерн.
 */
@Singleton
class DuoNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun notify(
        channelId: String,
        notificationId: Int,
        title: String,
        text: String,
        nothingStyle: Boolean,
        ongoing: Boolean = false,
        progress: Pair<Int, Int>? = null,
        contentIntent: Intent? = null
    ) {
        DuoNotificationChannels.ensureCreated(context)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_duo)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (nothingStyle) {
            val custom = android.widget.RemoteViews(
                context.packageName,
                R.layout.notification_nothing
            ).apply {
                setTextViewText(R.id.duo_title, title)
                setTextViewText(R.id.duo_text, text)
            }
            builder
                .setColor(android.graphics.Color.BLACK)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(custom)
                .setCustomBigContentView(custom)
        } else {
            builder.setColor(
                context.getColor(R.color.duo_notification_accent_cozy)
            )
        }

        if (progress != null) {
            builder.setProgress(progress.second, progress.first, false)
        }
        contentIntent?.let {
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context,
                    notificationId,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        context.getSystemService(NotificationManager::class.java)
            ?.notify(notificationId, builder.build())

        if (nothingStyle) vibrateNothing()
    }

    /** Короткий двойной импульс — «фирменный» отклик Nothing. */
    fun vibrateNothing() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(VibratorManager::class.java))?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        } ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 18, 40, 18), -1)
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(longArrayOf(0, 18, 40, 18), -1)
        }
    }

    /** Live Update (Android 16): прогресс-уведомление с ETA / X из Y. */
    fun notifyProgress(
        channelId: String,
        notificationId: Int,
        title: String,
        text: String,
        current: Int,
        max: Int,
        nothingStyle: Boolean
    ) {
        notify(
            channelId = channelId,
            notificationId = notificationId,
            title = title,
            text = text,
            nothingStyle = nothingStyle,
            ongoing = true,
            progress = current to max
        )
    }
}
