package app.duo.home.core.effects

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Шина «световой волны»: события «❤️ Обнимашки» и новый рисунок от партнёра.
 * Источники — [app.duo.home.sync.NotificationSync] (показ уведомления),
 * потребитель — [DuoEdgeGlowOverlay] в MainActivity (свечение краёв + тактильный стук
 * сердца + Glyph-импульс на Nothing Phone).
 *
 * process-wide объект без DI: живёт, пока жив процесс, как и watcher-ы в DuoApp.
 */
object EdgeGlowBus {

    private val _events = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    /** Момент события (epoch millis). */
    val events: SharedFlow<Long> = _events.asSharedFlow()

    fun emit(at: Long = System.currentTimeMillis()) {
        _events.tryEmit(at)
    }
}
