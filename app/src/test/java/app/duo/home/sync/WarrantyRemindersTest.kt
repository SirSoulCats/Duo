package app.duo.home.sync

import app.duo.home.data.model.DocumentCategories
import app.duo.home.data.model.FamilyDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WarrantyRemindersTest {
    private val today = LocalDate.of(2026, 12, 10)

    private fun doc(id: String, cat: String, expiry: String?) = FamilyDocument(id = id, title = id, category = cat, expiryDate = expiry.orEmpty())

    @Test
    fun `only warranty docs within 14 days are reminded, sorted by days left`() {
        val docs = listOf(
            doc("tv", DocumentCategories.WARRANTY, "2026-12-24"),      // ровно 14 дней
            doc("fridge", DocumentCategories.WARRANTY, "2026-12-10"),  // сегодня
            doc("phone", DocumentCategories.WARRANTY, "2027-01-15"),   // далеко
            doc("old", DocumentCategories.WARRANTY, "2026-12-01"),     // уже истекла
            doc("passport", DocumentCategories.PERSONAL, "2026-12-12"), // не гарантия
            doc("nodate", DocumentCategories.WARRANTY, null),
        )
        val r = NotificationSync.warrantyReminders(docs, today)
        assertEquals(listOf("fridge" to 0L, "tv" to 14L), r.map { it.first.id to it.second })
    }

    @Test
    fun `constant is two weeks`() {
        assertEquals(14L, NotificationSync.WARRANTY_REMIND_DAYS)
        assertTrue(NotificationSync.doodleKey("u1", 42L).startsWith("doodle:u1:42"))
        assertEquals("✏️ Маша оставил(а) вам рисунок", NotificationSync.doodleTitle("Маша"))
    }
}
