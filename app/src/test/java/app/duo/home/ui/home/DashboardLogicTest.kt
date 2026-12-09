package app.duo.home.ui.home

import app.duo.home.data.model.Expense
import app.duo.home.data.model.Family
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.Member
import app.duo.home.data.model.Promocode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DashboardLogicTest {

    private val today = LocalDate.of(2026, 12, 9)

    @Test
    fun `next occurrence rolls to next year`() {
        assertEquals(LocalDate.of(2027, 3, 8), DashboardViewModel.nextOccurrence(today, LocalDate.of(1999, 3, 8), yearly = true))
        assertEquals(LocalDate.of(2026, 12, 9), DashboardViewModel.nextOccurrence(today, LocalDate.of(2000, 12, 9), yearly = true))
        assertEquals(null, DashboardViewModel.nextOccurrence(today, LocalDate.of(2026, 1, 1), yearly = false))
    }

    @Test
    fun `upcoming events sorted and limited to 90 days`() {
        val me = Member(uid = "a", displayName = "Вася", birthDate = "1995-12-20")
        val partner = Member(uid = "b", displayName = "Алиса", birthDate = "1999-04-08", customNicknameByPartner = "Зая")
        val family = Family(relationshipStartDate = "2024-12-31")
        val dates = listOf(ImportantDate(title = "Новый год", date = "2020-01-01", repeatYearly = true))
        val events = DashboardViewModel.upcomingEvents(today, me, partner, family, dates)
        assertEquals(listOf("Ваш день рождения", "Годовщина: 2 года вместе", "Новый год"), events.map { it.title })
        assertEquals(11L, events[0].daysLeft)
        assertTrue(events.none { it.title.startsWith("День рождения: Зая") })
    }

    @Test
    fun `balance sign follows who paid`() {
        val expenses = listOf(
            Expense(amount = 1000.0, paidByUid = "me", splitRatio = 0.5),
            Expense(amount = 400.0, paidByUid = "partner", splitRatio = 0.5),
        )
        assertEquals(300.0, DashboardViewModel.balance(expenses, "me", "partner"), 0.001)
        assertEquals(-300.0, DashboardViewModel.balance(expenses, "partner", "me"), 0.001)
    }

    @Test
    fun `promocode hash is stable and case insensitive`() {
        assertEquals(Promocode.hashId("Ozon", "sale15"), Promocode.hashId("ozon ", "SALE15"))
        assertEquals(40, Promocode.hashId("x", "y").length)
    }

    @Test
    fun `plural years`() {
        assertEquals("год", DashboardViewModel.pluralYears(1))
        assertEquals("года", DashboardViewModel.pluralYears(3))
        assertEquals("лет", DashboardViewModel.pluralYears(11))
        assertEquals("лет", DashboardViewModel.pluralYears(5))
    }
}
