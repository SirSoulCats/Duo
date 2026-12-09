package app.duo.home.core.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/** Мягкий тактильный отклик для важных действий. */

class DuoHaptics(
    private val context: Context,
    private val haptic: HapticFeedback,
) {
    fun tap() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun confirm() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        vibrate(longArrayOf(0, 18, 60, 26), intArrayOf(0, 190, 0, 220))
    }

    /** Фирменный короткий вибро-паттерн Nothing (для уведомлений и «любимых» действий). */
    fun nothingPulse() {
        vibrate(longArrayOf(0, 12, 40, 12, 90, 18), intArrayOf(0, 255, 0, 200, 0, 160))
    }

    private fun vibrate(pattern: LongArray, amplitudes: IntArray) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(VibratorManager::class.java)
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, amplitudes, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, -1)
        }
    }
}

@Composable
fun rememberDuoHaptics(): DuoHaptics {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    return remember(context, haptic) { DuoHaptics(context, haptic) }
}
