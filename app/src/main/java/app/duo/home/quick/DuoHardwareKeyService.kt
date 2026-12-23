package app.duo.home.quick

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.duo.home.data.preferences.NotificationPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Аппаратная кнопка → быстрое действие Duo. Служба специальных возможностей перехватывает
 * нажатия физических клавиш (например, Essential Key на Nothing Phone (3a), если прошивка
 * отдаёт её приложениям, или кнопку громкости) и открывает [QuickActionActivity].
 *
 * Режим обучения: пользователь нажимает «Назначить» в настройках, затем любую клавишу — её код
 * сохраняется в [NotificationPreferences]. Служба не читает содержимое экрана: в конфигурации
 * нет флагов доступа к окнам, только фильтр клавиш.
 */
@AndroidEntryPoint
class DuoHardwareKeyService : AccessibilityService() {

    @Inject lateinit var prefs: NotificationPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var keyCode = 0
    @Volatile private var actionId = "status"
    private var lastFired = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        scope.launch { prefs.settings.collect { keyCode = it.hardwareKeyCode; actionId = it.hardwareKeyAction } }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_POWER || event.keyCode == KeyEvent.KEYCODE_HOME || event.keyCode == KeyEvent.KEYCODE_BACK) return false
        if (learning) {
            if (event.action == KeyEvent.ACTION_UP) {
                learning = false
                // Запись в DataStore асинхронно: onKeyEvent — главный поток, runBlocking здесь даёт джиттер.
                scope.launch { prefs.update { it.copy(hardwareKeyCode = event.keyCode) } }
            }
            return true
        }
        if (keyCode == 0 || event.keyCode != keyCode) return false
        if (event.action == KeyEvent.ACTION_UP) {
            val now = System.currentTimeMillis()
            if (now - lastFired > 600) {
                lastFired = now
                runCatching { startActivity(QuickAction.byId(actionId).intent(this)) }
            }
        }
        return true // клавиша назначена Duo — системе её не отдаём (иначе громкость тоже сработает)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /**
     * Плитка «QR посылки»: снимок экрана через [takeScreenshot] с задержкой 250 мс
     * (чтобы шторка/приложение успели отрисоваться), затем распознавание QR ML Kit-ом.
     * Требует Android 11+ (API 30) и включённой службы специальных возможностей Duo.
     */
    fun scheduleParcelQrCapture() {
        handler.postDelayed({
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                runCatching {
                    takeScreenshot(
                        android.view.Display.DEFAULT_DISPLAY,
                        java.util.concurrent.Executors.newSingleThreadExecutor(),
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                                scope.launch {
                                    // В API 30+ у ScreenshotResult нет getBitmap() — только HardwareBuffer.
                                    val bitmap = runCatching {
                                        val buffer = result.hardwareBuffer
                                        val bmp = android.graphics.Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                            ?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                                        runCatching { buffer.close() }
                                        bmp
                                    }.getOrNull()
                                    if (bitmap != null) {
                                        handleParcelScreenshot(bitmap)
                                    } else {
                                        showToast("Не удалось прочитать снимок экрана")
                                    }
                                }
                            }

                            override fun onFailure(errorCode: Int) {
                                showToast("Не удалось сделать снимок экрана ($errorCode)")
                            }
                        },
                    )
                }.onFailure { showToast("Снимок экрана недоступен: ${it.message}") }
            } else {
                showToast("QR-захват нужен Android 11+")
            }
        }, PARCEL_CAPTURE_DELAY_MS)
    }

    private suspend fun handleParcelScreenshot(bitmap: android.graphics.Bitmap) {
        val scan = ParcelQrScanner.scan(bitmap)
        runCatching { bitmap.recycle() }
        if (scan == null) {
            showToast("QR-код на экране не найден — откройте код посылки и повторите")
            return
        }
        // QR есть — либо на экране читаются цифры кода/срока (ML Kit Latin, кириллицы нет).
        val hasSignal = !scan.value.isNullOrBlank() ||
            (scan.ocrText?.let { app.duo.home.core.parcel.ParcelScreenDigits.extract(it) } != null)
        if (!hasSignal) {
            showToast("QR-код на экране не найден — откройте код посылки и повторите")
            return
        }
        ParcelQrBus.submit(scan)
        runCatching {
            startActivity(
                android.content.Intent(this, app.duo.home.MainActivity::class.java)
                    .setAction(android.content.Intent.ACTION_VIEW)
                    .setData(android.net.Uri.parse(app.duo.home.widget.WidgetNav.uri("house/parcels")))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun showToast(text: String) {
        runCatching { android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val PARCEL_CAPTURE_DELAY_MS = 250L

        /** Активный экземпляр службы (для плитки «QR посылки»). */
        @Volatile
        private var instance: DuoHardwareKeyService? = null

        /** Режим обучения: следующая нажатая клавиша станет «кнопкой Duo». Наблюдаемо из Compose. */
        var learning by mutableStateOf(false)

        /**
         * Запросить снимок экрана для QR посылки. false — служба не включена:
         * вызывающая плитка откроет приложение с подсказкой.
         */
        fun requestParcelQrCapture(): Boolean {
            val service = instance ?: return false
            service.scheduleParcelQrCapture()
            return true
        }

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = "${context.packageName}/${DuoHardwareKeyService::class.java.name}"
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }

        fun keyName(code: Int): String = when (code) {
            KeyEvent.KEYCODE_VOLUME_UP -> "Громкость +"
            KeyEvent.KEYCODE_VOLUME_DOWN -> "Громкость −"
            KeyEvent.KEYCODE_CAMERA -> "Камера"
            KeyEvent.KEYCODE_ASSIST -> "Ассистент"
            else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}
