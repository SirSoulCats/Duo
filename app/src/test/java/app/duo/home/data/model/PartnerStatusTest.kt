package app.duo.home.data.model

import app.duo.home.sync.NotificationSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerStatusTest {

    @Test
    fun `без ETA обратного отсчёта нет`() {
        assertNull(PartnerStatus(uid = "a", statusText = "Дома").etaLeftMinutes)
    }

    @Test
    fun `обратный отсчёт считается от времени прибытия`() {
        val now = System.currentTimeMillis()
        val st = PartnerStatus(uid = "a", statusText = "Еду домой", etaMinutes = 30, etaArriveAt = now + 30 * 60_000L)
        val left = st.etaLeftMinutes!!
        assertTrue("ожидали ~29–30, получили $left", left in 28..30)
        val late = PartnerStatus(uid = "a", etaMinutes = 10, etaArriveAt = now - 5 * 60_000L)
        assertTrue(late.etaLeftMinutes!! <= 0)
    }

    @Test
    fun `тексты уведомления об ETA`() {
        val now = System.currentTimeMillis()
        assertEquals("Будет через 20 мин", NotificationSync.etaText(PartnerStatus(uid = "a", etaMinutes = 20, etaArriveAt = now + 20 * 60_000L + 59_000L)))
        assertEquals("Уже должен(на) быть дома", NotificationSync.etaText(PartnerStatus(uid = "a", etaMinutes = 5, etaArriveAt = now - 60_000L)))
        assertEquals("Будет через минуту", NotificationSync.etaText(PartnerStatus(uid = "a", etaMinutes = 1, etaArriveAt = now + 90_000L)))
    }

    @Test
    fun `ключи дедупликации совпадают у отправителя и получателя`() {
        assertEquals("eta:u1:123", NotificationSync.etaKey("u1", 123L))
        assertEquals("nudge:t1:5", NotificationSync.nudgeKey("t1", 5L))
        assertEquals("poke:p1", NotificationSync.pokeKey("p1"))
        assertEquals("Маша едет домой 🚗", NotificationSync.etaTitle("Маша"))
    }
}
