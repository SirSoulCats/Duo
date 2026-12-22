package app.duo.home.data.preferences

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Инструментальный тест (план R2/Q3): DataStore и Settings.Secure живут только на
 * устройстве — JVM-тест такое не проверит. Запуск в CI — job «Instrumented tests
 * (emulator)». Проверяет и стабильность deviceId, и правило Q6: при logout
 * чистятся ключи АККАУНТА, а настройки УСТРОЙСТВА остаются.
 */
@RunWith(AndroidJUnit4::class)
class LocalStatePreferencesInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = LocalStatePreferences(context)

    @Test
    fun deviceId_stableBetweenCalls() = runBlocking {
        val first = prefs.deviceId()
        val second = prefs.deviceId()
        assertTrue("deviceId не пустой", first.isNotBlank())
        assertEquals("deviceId стабилен между вызовами", first, second)
    }

    @Test
    fun clearAccountScopedState_clearsAccountKeepsDevice() = runBlocking {
        // --- состояние аккаунта (должно исчезнуть при logout)
        prefs.markCelebrated("fam-clear-test")
        prefs.markNewDeviceDialogShown("uid-clear-test")
        prefs.markClipboardHandled("hash-clear-test")
        prefs.markNotificationSeen("key-clear-test")
        // --- состояние устройства (должно остаться)
        val deviceIdBefore = prefs.deviceId()
        prefs.markIntroSeen()
        prefs.setCalendarLogEnabled(true)

        prefs.clearAccountScopedState()

        // аккаунтное — удалено (Q6)
        assertNull("celebrated_family_id очищен", prefs.celebratedFamilyId.first())
        assertNull("new_device_dialog_uid очищен", prefs.newDeviceDialogShownFor())
        assertNull("last_clipboard_hash очищен", prefs.lastClipboardHash())
        assertFalse("seen_notifications очищен", prefs.isNotificationSeen("key-clear-test"))
        // устройственное — осталось
        assertEquals("device_id не тронут", deviceIdBefore, prefs.deviceId())
        assertTrue("onboarding остался", prefs.introSeen.first())
        assertTrue("настройка календаря осталась", prefs.calendarLogEnabled.first())
    }
}
