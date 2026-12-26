package app.duo.home.ui.finance

import app.duo.home.data.model.Expense
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FnsReceipt
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.MeterType
import app.duo.home.data.model.RecurringPayment
import app.duo.home.domain.usecase.FinanceMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class FinanceLogicTest {

    private fun millis(d: LocalDate) = FinanceMath.startOfDayMillis(d) + 12 * 60 * 60 * 1000

    // ---------------------------------------------------------------- У3: фильтр «кто платил»

    @Test
    fun `applyFilters by category and payer - exact match, nulls pass through`() {
        val d = millis(LocalDate.of(2026, 12, 5))
        val a = Expense(amount = 100.0, paidByUid = "me", category = "Продукты", date = d)
        val b = Expense(amount = 200.0, paidByUid = "partner", category = "Кафе", date = d)
        val c = Expense(amount = 300.0, paidByUid = "me", category = "", date = d) // пустая категория = «Другое»
        val list = listOf(a, b, c)
        assertEquals(list, FinanceMath.applyFilters(list, null, null))
        assertEquals(listOf(a), FinanceMath.applyFilters(list, "Продукты", null))
        assertEquals(listOf(c), FinanceMath.applyFilters(list, "Другое", null))
        assertEquals(listOf(a, c), FinanceMath.applyFilters(list, null, "me"))
        assertEquals(listOf(a), FinanceMath.applyFilters(list, "Продукты", "me"))
        assertTrue(FinanceMath.applyFilters(list, "Кафе", "me").isEmpty())
        assertTrue(FinanceMath.applyFilters(list, "Продукты", "nobody").isEmpty())
    }

    // ---------------------------------------------------------------- У2: произвольный период

    @Test
    fun `boundMonth keeps any past month and current, clamps the future`() {
        val current = YearMonth.of(2026, 12)
        assertEquals(YearMonth.of(2024, 5), FinanceMath.boundMonth(YearMonth.of(2024, 5), current))
        assertEquals(YearMonth.of(2026, 11), FinanceMath.boundMonth(YearMonth.of(2026, 11), current))
        assertEquals(current, FinanceMath.boundMonth(current, current))
        // Будущее (включая соседний год) не смотрим — как кнопка «След.» на текущем месяце.
        assertEquals(current, FinanceMath.boundMonth(YearMonth.of(2027, 1), current))
        assertEquals(current, FinanceMath.boundMonth(YearMonth.of(2030, 6), current))
    }

    @Test
    fun `fns receipt parses sum date and fiscal fields`() {
        val r = FnsReceipt.parse("t=20261209T1230&s=1234.56&fn=9960440300123456&i=12345&fp=1234567890&n=1")
        assertNotNull(r)
        assertEquals(1234.56, r!!.sum, 0.001)
        assertEquals(123456L, r.sumKopecks)
        assertEquals(LocalDateTime.of(2026, 12, 9, 12, 30), r.dateTime)
        assertEquals("9960440300123456", r.fn)
        assertEquals("12345", r.fd)
        assertEquals("1234567890", r.fp)
        assertEquals(1, r.n)
    }

    @Test
    fun `fns receipt accepts seconds comma and url form`() {
        val r = FnsReceipt.parse("https://check.example/?t=20260101T090000&s=99,90&fn=1&i=2&fp=3&n=2")
        assertNotNull(r)
        assertEquals(99.9, r!!.sum, 0.001)
        assertEquals(9990L, r.sumKopecks)
        assertEquals(LocalDateTime.of(2026, 1, 1, 9, 0), r.dateTime)
        assertEquals(2, r.n)
    }

    @Test
    fun `fns receipt rejects garbage`() {
        assertNull(FnsReceipt.parse(""))
        assertNull(FnsReceipt.parse("duo://invite/abc"))
        assertNull(FnsReceipt.parse("s=0&fn=1"))
        assertNull(FnsReceipt.parse("hello=world"))
    }

    @Test
    fun `month summary counts who paid without debts and groups categories`() {
        val month = YearMonth.of(2026, 12)
        val expenses = listOf(
            Expense(amount = 1000.0, paidByUid = "me", category = "Продукты", date = millis(LocalDate.of(2026, 12, 1))),
            Expense(amount = 500.0, paidByUid = "partner", category = "Продукты", date = millis(LocalDate.of(2026, 12, 5))),
            Expense(amount = 250.0, paidByUid = "me", category = "Кафе", date = millis(LocalDate.of(2026, 12, 7))),
            Expense(amount = 999.0, paidByUid = "me", category = "Продукты", date = millis(LocalDate.of(2026, 11, 30))), // прошлый месяц
            Expense(amount = 300.0, paidByUid = "partner", kind = Expense.KIND_SETTLE, date = millis(LocalDate.of(2026, 12, 8))), // устаревший перевод — не трата
        )
        val s = FinanceMath.summary(expenses, month, "me", "partner")
        assertEquals(175000L, s.total)
        assertEquals(3, s.count)
        assertEquals(125000L, s.paidByMe)
        assertEquals(50000L, s.paidByPartner)
        assertEquals(0L, FinanceMath.summary(expenses, month, "me", null).paidByPartner)
        assertEquals(listOf("Продукты", "Кафе"), s.byCategory.map { it.category })
        assertEquals(1500.0 / 1750.0, s.byCategory.first().share, 0.001)
    }

    @Test
    fun `recurring statuses mark overdue soon and paid`() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 9)
        val list = listOf(
            RecurringPayment(id = "rent", title = "Аренда", dayOfMonth = 5),
            RecurringPayment(id = "net", title = "Интернет", dayOfMonth = 11),
            RecurringPayment(id = "gym", title = "Зал", dayOfMonth = 25),
            RecurringPayment(id = "paid", title = "Квартплата", dayOfMonth = 1, lastPaidPeriod = "2026-12"),
            RecurringPayment(id = "old", title = "Старая", dayOfMonth = 1, lastPaidPeriod = "2026-11"),
            RecurringPayment(id = "off", title = "Выключен", dayOfMonth = 1, active = false),
            RecurringPayment(id = "31", title = "31-е", dayOfMonth = 31),
        )
        val statuses = FinanceMath.recurringStatuses(list, month, today)
        val byId = statuses.associateBy { it.payment.id }
        assertNull(byId["off"])
        assertTrue(byId.getValue("rent").overdue)
        assertEquals(-4, byId.getValue("rent").daysLeft)
        assertTrue(byId.getValue("net").soon)
        assertFalse(byId.getValue("gym").soon)
        assertTrue(byId.getValue("paid").paid)
        assertFalse(byId.getValue("old").paid)
        assertTrue(byId.getValue("old").overdue)
        assertEquals(LocalDate.of(2026, 12, 31), byId.getValue("31").dueDate)
        // Неоплаченные раньше оплаченных, внутри — по сроку.
        assertEquals("paid", statuses.last().payment.id)
        assertEquals(setOf("rent", "old"), statuses.take(2).map { it.payment.id }.toSet())
        // Февраль: 31-е число превращается в последний день месяца.
        val feb = FinanceMath.recurringStatuses(list, YearMonth.of(2027, 2), LocalDate.of(2027, 2, 1)).first { it.payment.id == "31" }
        assertEquals(LocalDate.of(2027, 2, 28), feb.dueDate)
    }

    @Test
    fun `payment reminders fire 5 3 2 1 and 0 days before due`() {
        val list = listOf(
            RecurringPayment(id = "rent", title = "Аренда", dayOfMonth = 10),
            RecurringPayment(id = "paid", title = "Квартплата", dayOfMonth = 10, lastPaidPeriod = "2026-12"),
            RecurringPayment(id = "off", title = "Выключен", dayOfMonth = 10, active = false),
            RecurringPayment(id = "jan", title = "Январский", dayOfMonth = 2, lastPaidPeriod = "2026-12"),
        )
        fun on(day: LocalDate) = FinanceMath.remindersFor(list, day).associateBy { it.payment.id }
        assertEquals(5, on(LocalDate.of(2026, 12, 5)).getValue("rent").daysLeft)
        assertNull(on(LocalDate.of(2026, 12, 6))["rent"]) // за 4 дня не напоминаем
        assertEquals(3, on(LocalDate.of(2026, 12, 7)).getValue("rent").daysLeft)
        assertEquals(2, on(LocalDate.of(2026, 12, 8)).getValue("rent").daysLeft)
        assertEquals(1, on(LocalDate.of(2026, 12, 9)).getValue("rent").daysLeft)
        assertEquals(0, on(LocalDate.of(2026, 12, 10)).getValue("rent").daysLeft)
        assertNull(on(LocalDate.of(2026, 12, 11))["rent"]) // просрочка — это уже не напоминание «до срока»
        assertNull(on(LocalDate.of(2026, 12, 8))["paid"])
        assertNull(on(LocalDate.of(2026, 12, 8))["off"])
        // Оплаченный за декабрь платёж 2-го числа напоминает о январе.
        val jan = on(LocalDate.of(2026, 12, 30)).getValue("jan")
        assertEquals("2027-01", jan.period)
        assertEquals(3, jan.daysLeft)
        assertEquals("jan:2027-01:3", jan.key)
    }

    @Test
    fun `meter rows compute delta and cost newest first`() {
        val readings = listOf(
            MeterReading(id = "a", type = "cold", value = 100.0, date = millis(LocalDate.of(2026, 10, 1))),
            MeterReading(id = "b", type = "cold", value = 104.5, date = millis(LocalDate.of(2026, 11, 1))),
            MeterReading(id = "c", type = "cold", value = 110.0, date = millis(LocalDate.of(2026, 12, 1))),
            MeterReading(id = "x", type = "hot", value = 50.0, date = millis(LocalDate.of(2026, 12, 1))),
        )
        val rows = FinanceMath.meterRows(readings, MeterType.COLD, tariffKopecks = 5_000)
        assertEquals(listOf("c", "b", "a"), rows.map { it.reading.id })
        assertEquals(5.5, rows[0].delta!!, 0.001)
        assertEquals(27500L, rows[0].cost)
        assertEquals(4.5, rows[1].delta!!, 0.001)
        assertNull(rows[2].delta)
        assertEquals("c", FinanceMath.lastReading(readings, MeterType.COLD)?.id)
        val text = FinanceMath.readingsText(readings, listOf(MeterType.COLD, MeterType.HOT, MeterType.GAS), YearMonth.of(2026, 12))
        assertTrue(text.contains("Холодная вода: 110 м³"))
        assertTrue(text.contains("Горячая вода: 50 м³"))
        assertFalse(text.contains("Газ"))
    }

    @Test
    fun `category guess and money formatting`() {
        assertEquals("Продукты", ExpenseCategories.guess("Пятёрочка"))
        assertEquals("Кафе", ExpenseCategories.guess("Кофе с собой"))
        assertEquals("ЖКХ", ExpenseCategories.guess("Квартплата декабрь"))
        assertEquals("Другое", ExpenseCategories.guess("что-то"))
        assertEquals("Другое", ExpenseCategories.guess(""))
        assertEquals("1 234 ₽", FinanceMath.money(1234.4))
        assertEquals("−500 ₽", FinanceMath.money(-500.0))
        assertEquals("1 234,50 ₽", FinanceMath.moneyExact(1234.5))
        assertEquals("1 234 ₽", FinanceMath.moneyExact(1234.0))
        assertEquals(1234.5, FinanceMath.parseAmount("1 234,50")!!, 0.001)
        assertNull(FinanceMath.parseAmount("abc"))
        assertNull(FinanceMath.parseAmount("0"))
        assertEquals("104.5", FinanceMath.formatReading(104.5))
        assertEquals("110", FinanceMath.formatReading(110.0))
    }

    @Test
    fun `calculator evaluates arithmetic expressions`() {
        assertEquals(180.0, FinanceMath.evalExpression("150+30")!!, 0.001)
        assertEquals(14.0, FinanceMath.evalExpression("2+3*4")!!, 0.001)
        assertEquals(3.0, FinanceMath.evalExpression("(10-4)/2")!!, 0.001)
        assertEquals(6.75, FinanceMath.evalExpression("13,5/2")!!, 0.001)
        assertEquals(-3.0, FinanceMath.evalExpression("5 - 8")!!, 0.001)
        assertEquals(7.0, FinanceMath.evalExpression("−8+15")!!, 0.001)
    }

    @Test
    fun `calculator rejects garbage and division by zero`() {
        assertNull(FinanceMath.evalExpression(""))
        assertNull(FinanceMath.evalExpression("abc"))
        assertNull(FinanceMath.evalExpression("2+"))
        assertNull(FinanceMath.evalExpression("(2+3"))
        assertNull(FinanceMath.evalExpression("10/0"))
        assertNull(FinanceMath.evalExpression("1.2.3"))
    }

    @Test
    fun `custom categories join built-ins without duplicates and pick emoji`() {
        val settings = FinanceSettings(
            customCategories = listOf(
                ExpenseCategories.CustomCategory("Котики", "🐱"),
                ExpenseCategories.CustomCategory("Кафе", "☕"), // дубль встроенной — не должен попасть в чипы
            ),
        )
        val all = ExpenseCategories.allWith(settings)
        assertEquals(ExpenseCategories.ALL.size + 1, all.size)
        assertTrue(all.any { it.name == "Котики" && it.emoji == "🐱" })
        assertEquals("🐱", ExpenseCategories.emojiFor("Котики", settings))
        assertEquals("🛒", ExpenseCategories.emojiFor("продукты", settings))
        assertEquals("💸", ExpenseCategories.emojiFor("Нет такого", settings))
    }

    @Test
    fun `builtin emoji override and hidden list apply to visible list and chips`() {
        val settings = FinanceSettings(
            hiddenCategories = listOf("Подписки"),
            builtinEmoji = mapOf("Кафе" to "🍵"),
        )
        val vis = ExpenseCategories.visibleBuiltins(settings)
        assertEquals(ExpenseCategories.ALL.size - 1, vis.size)
        assertTrue(vis.none { it.name == "Подписки" })
        assertEquals("🍵", vis.first { it.name == "Кафе" }.emoji)
        assertEquals("🛒", vis.first { it.name == "Продукты" }.emoji)
        // чипы редактора: убранной нет, правка эмодзи видна, эмодзи истории — тоже
        val chips = ExpenseCategories.allWith(settings)
        assertTrue(chips.none { it.name == "Подписки" })
        assertEquals("🍵", ExpenseCategories.emojiFor("Кафе", settings))
        // убранная из списка остаётся в истории с прежним эмодзи
        assertEquals("🔁", ExpenseCategories.emojiFor("Подписки", settings))
    }

    // ---------- У12 фаза 3: несохранённые правки ----------

    @Test
    fun `expense dirty detection notices field edits`() {
        val e = Expense(title = "Кофе", amount = 350.0, paidByUid = "me", category = "Кафе", date = 1000L)
        assertFalse(FinanceMath.expenseDirty(e, e.copy()))
        // Сумма из поля округляется — микроразница не правка.
        assertFalse(FinanceMath.expenseDirty(e, e.copy(amount = 350.0005)))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(amount = 400.0)))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(title = "Чай")))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(category = "Продукты")))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(paidByUid = "partner")))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(date = 2000L)))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(note = "с собой")))
    }

    @Test
    fun `recurring dirty detection notices field edits`() {
        val r = RecurringPayment(title = "Интернет", amount = 500.0, dayOfMonth = 1, category = "ЖКХ")
        assertFalse(FinanceMath.recurringDirty(r, r.copy()))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(amount = 0.0)))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(dayOfMonth = 5)))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(category = "Подписки")))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(active = false)))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(note = "лицевой счёт")))
        assertTrue(FinanceMath.recurringDirty(r, r.copy(title = "Интернет дома")))
    }

    // ---------- Ф1 «Разделить чек»: математика остатка ----------

    @Test
    fun `split amounts give the remainder to the last part`() {
        assertEquals(listOf(300.0, 200.0, 500.0), FinanceMath.splitAmounts(1000.0, listOf(300.0, 200.0)))
        assertEquals(listOf(100.0, 900.0), FinanceMath.splitAmounts(1000.0, listOf(100.0)))
        // Копейки сходятся точно: 33,33 + остаток 66,77 = 100,10.
        assertEquals(listOf(33.33, 66.77), FinanceMath.splitAmounts(100.10, listOf(33.33)))
    }

    @Test
    fun `split amounts reject invalid distributions`() {
        assertNull(FinanceMath.splitAmounts(1000.0, emptyList()))
        assertNull(FinanceMath.splitAmounts(0.0, listOf(100.0)))
        assertNull(FinanceMath.splitAmounts(1000.0, listOf(0.0)))
        assertNull(FinanceMath.splitAmounts(1000.0, listOf(-50.0)))
        // Ровно в итог или больше — остаток для последней части не положителен.
        assertNull(FinanceMath.splitAmounts(1000.0, listOf(1000.0)))
        assertNull(FinanceMath.splitAmounts(1000.0, listOf(600.0, 400.0)))
        assertNull(FinanceMath.splitAmounts(1000.0, listOf(1200.0)))
    }

    // ---------- Ф2 «Подкатегории» ----------

    @Test
    fun `summary breaks category into subcategories and rollup keeps parent total`() {
        val month = YearMonth.of(2026, 12)
        val d = millis(LocalDate.of(2026, 12, 3))
        val expenses = listOf(
            Expense(amount = 1000.0, paidByUid = "me", category = "Продукты", subcategory = "Супермаркет", date = d),
            Expense(amount = 500.0, paidByUid = "me", category = "Продукты", subcategory = "Рынок и ярмарка", date = d),
            Expense(amount = 250.0, paidByUid = "me", category = "Продукты", date = d), // старая трата без подкатегории
            Expense(amount = 250.0, paidByUid = "me", category = "Кафе", subcategory = "Кофейни", date = d),
        )
        val s = FinanceMath.summary(expenses, month, "me", null)
        val products = s.byCategory.first { it.category == "Продукты" }
        assertEquals(1750.0, products.total, 0.001)
        assertEquals(products.total, products.subs.sumOf { it.total }, 0.001)
        val market = products.subs.first { it.subcategory == "Супермаркет" }
        assertEquals(1000.0, market.total, 0.001)
        assertEquals(1000.0 / 1750.0, market.share, 0.001)
        assertEquals(250.0, products.subs.first { it.subcategory.isBlank() }.total, 0.001)
    }

    @Test
    fun `applyFilters narrows by subcategory pair`() {
        val d = millis(LocalDate.of(2026, 12, 5))
        val a = Expense(amount = 100.0, paidByUid = "me", category = "Продукты", subcategory = "Супермаркет", date = d)
        val b = Expense(amount = 200.0, paidByUid = "me", category = "Продукты", subcategory = "Пекарня", date = d)
        val c = Expense(amount = 300.0, paidByUid = "partner", category = "Кафе", subcategory = "Кофейни", date = d)
        val list = listOf(a, b, c)
        assertEquals(listOf(a), FinanceMath.applyFilters(list, "Продукты", null, "Супермаркет"))
        assertEquals(listOf(b), FinanceMath.applyFilters(list, null, null, "Пекарня"))
        assertEquals(listOf(a), FinanceMath.applyFilters(list, "Продукты", "me", "Супермаркет"))
        assertTrue(FinanceMath.applyFilters(list, "Продукты", null, "Кофейни").isEmpty())
        // Без параметра подкатегории поведение У3 не меняется.
        assertEquals(listOf(a, b), FinanceMath.applyFilters(list, "Продукты", null))
    }

    @Test
    fun `guessPair finds subcategory by keywords inside guessed parent`() {
        val st = FinanceSettings()
        assertEquals("Продукты" to "Супермаркет", ExpenseCategories.guessPair("Пятёрочка у дома", st))
        assertEquals("Связь" to "Мобильная связь", ExpenseCategories.guessPair("МТС интернет дома", st))
        assertEquals("Транспорт" to "Такси и каршеринг", ExpenseCategories.guessPair("Такси до офиса", st))
        assertEquals("Другое" to "", ExpenseCategories.guessPair("Что-то непонятное", st))
        assertEquals("Другое" to "", ExpenseCategories.guessPair("", st))
    }

    @Test
    fun `expenseDirty notices subcategory change`() {
        val e = Expense(title = "Пятёрочка", amount = 100.0, category = "Продукты", subcategory = "Супермаркет")
        assertFalse(FinanceMath.expenseDirty(e, e.copy()))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(subcategory = "Пекарня")))
        assertTrue(FinanceMath.expenseDirty(e, e.copy(subcategory = "")))
    }
}
