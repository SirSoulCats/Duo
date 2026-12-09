package app.duo.home.core.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Тактильный отклик Duo.
 * - [tap] — лёгкий отклик при важных действиях;
 * - [nothingPulse] — фирменный короткий паттерн для Nothing-стиля уведомлений;
 * - [heartbeat] — двойное «сердцебиение» в момент объединения пары.
 */
@Singleton
class DuoHaptics @Inject constructor(@ApplicationContext private val context: Context) {

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun tap() = play(longArrayOf(0, 18), intArrayOf(0, 120))

    fun success() = play(longArrayOf(0, 20, 60, 35), intArrayOf(0, 110, 0, 180))

    fun nothingPulse() = play(longArrayOf(0, 30, 40, 30), intArrayOf(0, 200, 0, 200))

    fun heartbeat() = play(
        longArrayOf(0, 60, 90, 120, 320, 60, 90, 120),
        intArrayOf(0, 160, 0, 255, 0, 160, 0, 255),
    )

    private fun play(timings: LongArray, amplitudes: IntArray) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                v.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        }
    }
}
