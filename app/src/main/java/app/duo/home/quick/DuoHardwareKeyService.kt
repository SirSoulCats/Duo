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
import kotlinx.coroutines.runBlocking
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

    override fun onServiceConnected() {
        super.onServiceConnected()
        scope.launch { prefs.settings.collect { keyCode = it.hardwareKeyCode; actionId = it.hardwareKeyAction } }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_POWER || event.keyCode == KeyEvent.KEYCODE_HOME || event.keyCode == KeyEvent.KEYCODE_BACK) return false
        if (learning) {
            if (event.action == KeyEvent.ACTION_UP) {
                learning = false
                runBlocking { prefs.update { it.copy(hardwareKeyCode = event.keyCode) } }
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

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Режим обучения: следующая нажатая клавиша станет «кнопкой Duo». Наблюдаемо из Compose. */
        var learning by mutableStateOf(false)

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
