package app.duo.home.core.effects

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * P3-14 «Убрать анимации» (Reduce motion): системный ANIMATOR_DURATION_SCALE = 0.
 *
 * При активном режиме каскады карточек «Сегодня», конфетти сопряжения и
 * световая волна глифа не должны двигаться — их нужно свернуть в мгновенное
 * появление (fade 0 мс).
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f) == 0f
    }
}
