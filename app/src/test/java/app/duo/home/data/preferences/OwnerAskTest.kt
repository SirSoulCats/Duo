package app.duo.home.data.preferences

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Б3 (фидбек 24.12.2026): настройка «Спрашивать, кто выполнил?».
 *
 * Регрессия: VM читали значение кэшем осиротевшего `stateIn(WhileSubscribed)`
 * (`.value` без подписки на поток) — всегда `false`, переключатель в «Заботе»
 * не влиял на поведение. Тесты фиксируют обязательное поведение: значение
 * читается из настроек в момент действия и отражает их текущее состояние.
 */
class OwnerAskTest {

    @Test
    fun `default settings are off`() = runTest {
        assertFalse(OwnerAsk.enabled(flowOf(NotificationSettings())))
    }

    @Test
    fun `explicitly enabled setting is seen`() = runTest {
        assertTrue(OwnerAsk.enabled(flowOf(NotificationSettings(completionOwnerAsk = true))))
    }

    @Test
    fun `reads current value on every call - stale cache would stay false`() = runTest {
        val prefs = MutableStateFlow(NotificationSettings(completionOwnerAsk = false))
        assertFalse(OwnerAsk.enabled(prefs))
        prefs.value = NotificationSettings(completionOwnerAsk = true)
        // Старый паттерн (кэш `.value` осиротевшего stateIn) вернул бы false —
        // диалог «Кто выполнил?» не показался бы, хотя переключатель включён.
        assertTrue(OwnerAsk.enabled(prefs))
    }

    @Test
    fun `reads a cold flow that nobody collected before`() = runTest {
        var reads = 0
        val cold = flow {
            reads++
            emit(NotificationSettings(completionOwnerAsk = true))
        }
        assertTrue(OwnerAsk.enabled(cold))
        assertEquals(1, reads)
    }
}
