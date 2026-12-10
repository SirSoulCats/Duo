package app.duo.home.core.input

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState

/**
 * Перехват физических кнопок громкости для экранов, где руки заняты (режим готовки).
 *
 * Пока зарегистрирован обработчик, `MainActivity.onKeyDown/onKeyUp` отдают нажатия сюда и не меняют
 * системную громкость. Без обработчика кнопки работают как обычно.
 */
object VolumeKeys {
    /** `true` — громкость вверх, `false` — вниз. */
    @Volatile
    private var handler: ((up: Boolean) -> Unit)? = null

    fun register(h: (up: Boolean) -> Unit) { handler = h }
    fun unregister(h: (up: Boolean) -> Unit) { if (handler === h) handler = null }

    fun consumes(keyCode: Int): Boolean =
        handler != null && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)

    /** Срабатываем на первое нажатие (без автоповтора при удержании). */
    fun onKeyDown(keyCode: Int, repeatCount: Int): Boolean {
        val h = handler ?: return false
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> { if (repeatCount == 0) h(true); true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { if (repeatCount == 0) h(false); true }
            else -> false
        }
    }
}

/** Пока composable в композиции — кнопки громкости вызывают [onKey] (`true` = вверх). */
@Composable
fun VolumeKeyHandler(onKey: (up: Boolean) -> Unit) {
    val latest = rememberUpdatedState(onKey)
    DisposableEffect(Unit) {
        val h: (Boolean) -> Unit = { up -> latest.value(up) }
        VolumeKeys.register(h)
        onDispose { VolumeKeys.unregister(h) }
    }
}
