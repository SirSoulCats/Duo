package app.duo.home.core.nothing

import android.os.Build
import android.util.Log

/**
 * Контроллер Glyph-подсветки Nothing Phone (3a Pro) — без Glyph SDK в зависимостях.
 *
 * Модуль пытается найти системный менеджер Glyph (`com.nothing.glyph.*`) через рефлексию.
 * На любых других устройствах (Honor, Infinix, Samsung, Xiaomi, Pixel…) и на Nothing без
 * доступного менеджера он **безопасно спит**: все вызовы обёрнуты в `runCatching`,
 * наружу не вылетает ни одного исключения.
 */
object DuoGlyphManager {

    private const val TAG = "DuoGlyph"
    const val LED_COUNT = 24

    private val isNothingDevice: Boolean =
        Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
            Build.BRAND.equals("Nothing", ignoreCase = true)

    private val manager: Any? by lazy {
        if (!isNothingDevice) null else findManager()
    }

    private fun findManager(): Any? = runCatching {
        val candidates = listOf("com.nothing.glyph.GlyphManager", "com.nothing.glyph.GlyphController")
        for (name in candidates) {
            val cls = runCatching { Class.forName(name) }.getOrNull() ?: continue
            val instance = cls.methods
                .firstOrNull { it.parameterCount == 0 && it.name in setOf("getInstance", "obtain", "get") && java.lang.reflect.Modifier.isStatic(it.modifiers) }
                ?.invoke(null)
                ?: runCatching { cls.getDeclaredConstructor().newInstance() }.getOrNull()
            if (instance != null) {
                Log.d(TAG, "Glyph manager найден: $name")
                return instance
            }
        }
        null
    }.getOrNull()

    private fun call(names: List<String>, vararg args: Any?) {
        val m = manager ?: return
        runCatching {
            val method = names.firstNotNullOfOrNull { n ->
                m.javaClass.methods.firstOrNull { it.name == n && it.parameterCount == args.size }
            } ?: return
            method.invoke(m, *args)
        }.onFailure { Log.d(TAG, "Glyph call skipped: ${it.message}") }
    }

    /** Импульс «сердцебиения» при «❤️ Обнимашках» или новом рисунке от партнёра. */
    fun playHeartbeatGlyph() {
        call(listOf("playHeartbeat", "heartbeat", "pulseHeartbeat"))
    }

    /**
     * Прогресс-полоса 24 диода для ETA «Еду домой», кулинарных таймеров и покупок:
     * [leds] — сколько диодов из [LED_COUNT] залито (0…24).
     */
    fun setProgress(leds: Int) {
        val value = leds.coerceIn(0, LED_COUNT)
        call(listOf("setProgress", "setLedProgress", "setGlyphProgress"), value)
    }

    fun clearProgress() = setProgress(0)
}
