package app.duo.home.core.nothing

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import com.nothing.ketchum.GlyphFrame
import com.nothing.ketchum.GlyphManager

/**
 * Glyph-подсветка Nothing Phone (3a) Pro на **официальном Glyph SDK**
 * (Glyph Developer Kit, `com.nothing.ketchum`, AAR в `app/libs/`).
 *
 * Lifecycle (по README GDK): [init] в начале работы приложения → асинхронный сервис,
 * `register()` — выдача разрешения, каждый показ — `openSession()` → действие → `closeSession()`.
 * На любых других устройствах и при любой ошибке SDK все вызовы молча пропускаются.
 *
 * Публичный API не менялся ([playHeartbeatGlyph], [setProgress], [clearProgress]) —
 * call-site'ы (обнимашки, ETA, таймеры, покупки) работают как раньше, но теперь реально светят.
 * Дополнительно: [playPattern] по [GlyphPattern] из настроек «Глифы».
 *
 * Для отладки на debug-сборке (ключ «test» в манифесте):
 * `adb shell settings put global nt_glyph_interface_debug_enable 1` (авто-сброс через 48 ч).
 * Для релиза нужен настоящий API-ключ Nothing (см. docs/SETUP.md, раздел «Глифы»).
 */
object DuoGlyphManager {

    private const val TAG = "DuoGlyph"

    /** Шкала прогресса — 24 «светодиода» (сохранена для существующих формул call-site). */
    const val LED_COUNT = GlyphPatterns.LED_COUNT

    private var manager: GlyphManager? = null

    @Volatile
    private var registered = false

    @Volatile
    private var serviceConnected = false

    /** Глифы включены пользователем (настройки «Глифы»); источник истины — NotificationSettings. */
    @Volatile
    var enabled: Boolean = false

    val isNothingDevice: Boolean =
        Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
            Build.BRAND.equals("Nothing", ignoreCase = true)

    /** SDK доступен: Nothing-устройство, сервис подключён, менеджер создан и `register()` прошёл. */
    fun isAvailable(): Boolean = isNothingDevice && registered && serviceConnected && manager != null

    /** `register()` прошёл (после включения adb-отладки или повторной попытки). */
    fun isRegistered(): Boolean = registered

    /** Сервис Glyph подключён (после `onServiceConnected`). */
    fun isServiceConnected(): Boolean = serviceConnected

    /**
     * Повторная регистрация в Glyph SDK. Нужна после включения adb-отладки
     * и после подключения сервиса (сразу после [init] сервис ещё не подключён —
     * первый `register()` в это момент почти всегда возвращает false).
     */
    fun tryRegister(): Boolean {
        val m = manager ?: return false
        val ok = runCatching { m.register() }.getOrDefault(false)
        registered = ok
        Log.i(TAG, "register retry: $ok (service=$serviceConnected)")
        return ok
    }

    /**
     * Инициализация менеджера. Идемпотентна; на не-Nothing-устройствах — no-op.
     * Вызывается из [app.duo.home.MainActivity] onCreate.
     */
    fun init(context: Context) {
        if (!isNothingDevice || manager != null) return
        runCatching {
            val m = GlyphManager.getInstance(context.applicationContext)
            manager = m
            m.init(object : GlyphManager.Callback {
                override fun onServiceConnected(componentName: ComponentName) {
                    serviceConnected = true
                    Log.d(TAG, "glyph service connected: $componentName")
                    // Сервис подключён — только теперь register() имеет смысл.
                    tryRegister()
                }

                override fun onServiceDisconnected(componentName: ComponentName) {
                    serviceConnected = false
                    Log.d(TAG, "glyph service disconnected")
                }
            })
            // Первая попытка (сервис может уже быть подключён); если нет — повтор в onServiceConnected.
            tryRegister()
            Log.d(TAG, "init done: registered=$registered service=$serviceConnected")
        }.onFailure { Log.w(TAG, "glyph init failed: ${it.message}") }
    }

    /** Открыть сессию, выполнить действие, закрыть сессию. Всё за runCatching. */
    private fun withSession(name: String, action: GlyphManager.() -> Unit) {
        if (!enabled) return
        val m = manager ?: return
        runCatching {
            m.openSession()
            m.action()
            m.closeSession()
        }.onFailure { Log.d(TAG, "$name skipped: ${it.message}") }
    }

    private fun GlyphManager.frame(block: GlyphFrame.Builder.() -> GlyphFrame.Builder): GlyphFrame =
        getGlyphFrameBuilder().block().build()

    /** Импульс «сердцебиения» при «❤️ Обнимашках» или новом рисунке от партнёра. */
    fun playHeartbeatGlyph() = playPattern(GlyphPattern.HEARTBEAT)

    /**
     * Прогресс-полоса 24 диода для ETA «Еду домой», кулинарных таймеров и покупок:
     * [leds] — сколько диодов из [LED_COUNT] залито (0…24). Кольцо C камеры (C1–C20).
     */
    fun setProgress(leds: Int) {
        val percent = (leds.coerceIn(0, LED_COUNT) * 100 / LED_COUNT)
        withSession("progress") {
            val f = frame { buildChannelC() }
            displayProgress(f, percent)
        }
    }

    fun clearProgress() {
        withSession("clear") { turnOff() }
    }

    /** Показать паттерн (настройки «Глифы», уведомления). */
    fun playPattern(pattern: GlyphPattern) {
        withSession("pattern:$pattern") {
            when (pattern) {
                GlyphPattern.PULSE -> animate(frame {
                    buildChannelC().buildPeriod(400).buildCycles(1).buildInterval(0)
                })
                GlyphPattern.HEARTBEAT -> animate(frame {
                    buildChannelC().buildPeriod(700).buildCycles(3).buildInterval(350)
                })
                GlyphPattern.TRIPLE -> animate(frame {
                    buildChannelC().buildPeriod(300).buildCycles(3).buildInterval(150)
                })
                GlyphPattern.FLASH_ALL -> animate(frame {
                    buildChannelA().buildChannelB().buildChannelC()
                        .buildPeriod(250).buildCycles(5).buildInterval(120)
                })
                GlyphPattern.DOUBLE -> animate(frame {
                    buildChannelA().buildChannelB().buildPeriod(500).buildCycles(2).buildInterval(300)
                })
            }
        }
    }

    /** Погасить все глифы (кнопка «Выключить» в настройках). */
    fun turnOffAll() {
        withSession("turnOff") { turnOff() }
    }
}
