package app.duo.home.ui.house

import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.WikiArticle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HouseLogicTest {

    private val today = LocalDate.of(2026, 12, 9)
    private fun millis(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ---------- вики ----------

    @Test
    fun `wiki filter searches title content and category, groups by category order`() {
        val all = listOf(
            WikiArticle(id = "1", title = "Wi-Fi дома", category = WikiCategories.HOME, content = "пароль на холодильнике", updatedAt = 10),
            WikiArticle(id = "2", title = "Размеры", category = WikiCategories.SIZES, content = "обувь 37", updatedAt = 5),
            WikiArticle(id = "3", title = "Без раздела", category = "", content = "пароль от домофона", updatedAt = 1),
        )
        // Разделы «Дом»/«Питомцы» из вики исключены (замечание 23.12) — статья «1» видна
        // только в своём отдельном экране, а не в списке вики.
        assertEquals(listOf("2", "3"), HouseViewModel.filterWiki(all, "", null).map { it.id })
        assertEquals(listOf("3"), HouseViewModel.filterWiki(all, "ПАРОЛЬ", null).map { it.id })
        assertEquals(listOf("2"), HouseViewModel.filterWiki(all, "обувь", null).map { it.id })
        assertEquals(listOf("3"), HouseViewModel.filterWiki(all, "", WikiCategories.OTHER).map { it.id })
        assertEquals(emptyList<String>(), HouseViewModel.filterWiki(all, "", WikiCategories.HOME).map { it.id })
    }

    @Test
    fun `wiki owner tabs split common mine and partner articles`() {
        val all = listOf(
            WikiArticle(id = "c", title = "Общая", ownerUid = ""),
            WikiArticle(id = "m", title = "Моя", ownerUid = "uid-me"),
            WikiArticle(id = "p", title = "Её", ownerUid = "uid-partner"),
        )
        fun ids(owner: WikiOwnerFilter) = HouseViewModel.filterWiki(all, "", null, owner, "uid-me", "uid-partner").map { it.id }
        assertEquals(listOf("c"), ids(WikiOwnerFilter.COMMON))
        assertEquals(listOf("m"), ids(WikiOwnerFilter.MINE))
        assertEquals(listOf("p"), ids(WikiOwnerFilter.PARTNER))
        assertEquals(listOf("c", "m", "p"), HouseViewModel.filterWiki(all, "", null, null, "uid-me", "uid-partner").map { it.id })
        // Без партнёра вкладка «Партнёра» пуста.
        assertEquals(emptyList<String>(), HouseViewModel.filterWiki(all, "", null, WikiOwnerFilter.PARTNER, "uid-me", null).map { it.id })
    }

    @Test
    fun `wiki categories have emoji and starters point to known categories`() {
        WikiCategories.all.forEach { assertTrue(it, WikiCategories.emoji(it).isNotBlank()) }
        WikiCategories.starters.forEach { (_, cat) -> assertTrue(cat, cat in WikiCategories.all) }
    }

    // ---------- ТО дома ----------

    @Test
    fun `maintenance rows overdue first then soonest then undated`() {
        val items = listOf(
            MaintenanceItem(id = "later", title = "Фильтр", intervalDays = 90, nextDueAt = millis(today.plusDays(30))),
            MaintenanceItem(id = "none", title = "Без даты", intervalDays = 30),
            MaintenanceItem(id = "overdue", title = "Цветы", intervalDays = 3, nextDueAt = millis(today.minusDays(2))),
            MaintenanceItem(id = "today", title = "Мусор", intervalDays = 7, nextDueAt = millis(today)),
        )
        val rows = HouseViewModel.maintenanceRows(items, today)
        assertEquals(listOf("overdue", "today", "later", "none"), rows.map { it.item.id })
        assertTrue(rows[0].overdue)
        assertTrue(rows[1].dueSoon && !rows[1].overdue)
        assertNull(rows[3].daysLeft)
    }

    @Test
    fun `interval labels`() {
        assertEquals("раз в неделю", HouseViewModel.intervalLabel(7))
        assertEquals("раз в 2 недели", HouseViewModel.intervalLabel(14))
        assertEquals("раз в месяц", HouseViewModel.intervalLabel(30))
        assertEquals("раз в 3 месяца", HouseViewModel.intervalLabel(90))
        assertEquals("раз в год", HouseViewModel.intervalLabel(365))
        assertEquals("раз в 10 дней", HouseViewModel.intervalLabel(10))
        assertEquals("раз в 1 день", HouseViewModel.intervalLabel(1))
    }

    @Test
    fun `presets are sane`() {
        assertTrue(MaintenancePresets.all.isNotEmpty())
        MaintenancePresets.all.forEach { (title, days) ->
            assertTrue(title, title.isNotBlank() && days >= 1)
        }
    }

    // ---------- радар дат ----------

    @Test
    fun `date rows compute next occurrence, days left and years`() {
        val dates = listOf(
            ImportantDate(id = "bday", title = "ДР партнёра B", date = "1999-03-08", kind = "birthday"),
            ImportantDate(id = "trip", title = "Отпуск", date = "2027-01-23", kind = "countdown", repeatYearly = false),
            ImportantDate(id = "past", title = "Прошло", date = "2026-12-01", repeatYearly = false),
            ImportantDate(id = "bad", title = "Кривая", date = "не дата"),
        )
        val rows = HouseViewModel.dateRows(dates, today)
        assertEquals(listOf("trip", "bday", "bad", "past"), rows.map { it.date.id })
        val bday = rows.first { it.date.id == "bday" }
        assertEquals(LocalDate.of(2027, 3, 8), bday.next)
        assertEquals(89L, bday.daysLeft)
        assertEquals(28, bday.years)
        assertEquals(DateKind.BIRTHDAY, bday.kind)
        val trip = rows.first { it.date.id == "trip" }
        assertEquals(45L, trip.daysLeft)
        assertNull(trip.years)
        assertNull(rows.first { it.date.id == "past" }.next)
    }

    @Test
    fun `date kind falls back to OTHER`() {
        assertEquals(DateKind.ANNIVERSARY, DateKind.of("anniversary"))
        assertEquals(DateKind.OTHER, DateKind.of("unknown"))
        assertEquals(DateKind.OTHER, DateKind.of(null))
        assertEquals(DateKind.entries.size, DateKind.entries.map { it.id }.distinct().size)
    }

    @Test
    fun `days labels and plural forms`() {
        assertEquals("без даты", HouseViewModel.daysLabel(null))
        assertEquals("сегодня", HouseViewModel.daysLabel(0))
        assertEquals("завтра", HouseViewModel.daysLabel(1))
        assertEquals("через 2 дня", HouseViewModel.daysLabel(2))
        assertEquals("через 5 дней", HouseViewModel.daysLabel(5))
        assertEquals("через 21 день", HouseViewModel.daysLabel(21))
        assertEquals("просрочено на 1 день", HouseViewModel.daysLabel(-1))
        assertEquals("просрочено на 3 дня", HouseViewModel.daysLabel(-3))
        assertEquals("просрочено на 12 дней", HouseViewModel.daysLabel(-12))
        assertEquals("год", HouseViewModel.plural(1, "год", "года", "лет"))
        assertEquals("лет", HouseViewModel.plural(11, "год", "года", "лет"))
        assertEquals("года", HouseViewModel.plural(22, "год", "года", "лет"))
    }

    // ---------- У12 фаза 4: несохранённые правки ----------

    @Test
    fun `maintenance dirty detection notices schedule and note edits`() {
        val m = MaintenanceItem(title = "Фильтр для воды", intervalDays = 90, lastDoneAt = 1000L, nextDueAt = 2000L, note = "")
        assertFalse(maintenanceDirty(m, m.copy()))
        assertTrue(maintenanceDirty(m, m.copy(title = "Фильтр для крана")))
        assertTrue(maintenanceDirty(m, m.copy(intervalDays = 30)))
        assertTrue(maintenanceDirty(m, m.copy(lastDoneAt = 3000L)))
        assertTrue(maintenanceDirty(m, m.copy(nextDueAt = 0L)))
        assertTrue(maintenanceDirty(m, m.copy(note = "модель BRITA")))
    }

    @Test
    fun `date dirty detection notices kind repeat remind and note edits`() {
        val d = ImportantDate(title = "Мама", date = "1990-05-01", remindDaysBefore = 7, repeatYearly = true, kind = "birthday")
        assertFalse(dateDirty(d, d.copy()))
        assertTrue(dateDirty(d, d.copy(date = "1990-05-02")))
        assertTrue(dateDirty(d, d.copy(kind = "other")))
        assertTrue(dateDirty(d, d.copy(repeatYearly = false)))
        assertTrue(dateDirty(d, d.copy(remindDaysBefore = 1)))
        assertTrue(dateDirty(d, d.copy(note = "тюльпаны")))
        assertTrue(dateDirty(d, d.copy(title = "Мама дома")))
    }
}
