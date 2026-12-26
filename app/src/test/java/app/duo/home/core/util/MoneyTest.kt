package app.duo.home.core.util

import app.duo.home.data.model.Expense
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.PinnedExpense
import app.duo.home.data.model.RecurringPayment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Пакет «Деньги в копейках» (M1): парс/формат и легаси-fallback моделей. */
class MoneyTest {

    @Test
    fun `parse rubles string to kopecks exactly`() {
        assertEquals(123456L, Money.parseRublesToKopecks("1234.56"))
        assertEquals(123456L, Money.parseRublesToKopecks("1 234,56"))
        assertEquals(10000L, Money.parseRublesToKopecks("100"))
        assertEquals(50L, Money.parseRublesToKopecks("0,5"))
        assertEquals(5L, Money.parseRublesToKopecks("0.05"))
        assertEquals(0L, Money.parseRublesToKopecks("0"))
        assertEquals(-250L, Money.parseRublesToKopecks("-2.5"))
        assertEquals(101L, Money.parseRublesToKopecks("1,005")) // half-up по третьей цифре
        assertEquals(100L, Money.parseRublesToKopecks("1,004"))
    }

    @Test
    fun `parse rejects non-numbers`() {
        assertNull(Money.parseRublesToKopecks(""))
        assertNull(Money.parseRublesToKopecks("abc"))
        assertNull(Money.parseRublesToKopecks("1.2.3"))
        assertNull(Money.parseRublesToKopecks("12a"))
        assertNull(Money.parseRublesToKopecks("-"))
    }

    @Test
    fun `format kopecks whole and exact`() {
        assertEquals("1 234 ₽", Money.formatKopecks(123400))
        assertEquals("1 235 ₽", Money.formatKopecks(123450)) // округление до рубля
        assertEquals("0 ₽", Money.formatKopecks(0))
        assertEquals("−500 ₽", Money.formatKopecks(-50000))
        assertEquals("1 234,56 ₽", Money.formatKopecksExact(123456))
        assertEquals("1 234,50 ₽", Money.formatKopecksExact(123450))
        assertEquals("1 234 ₽", Money.formatKopecksExact(123400))
        assertEquals("0,05 ₽", Money.formatKopecksExact(5))
        assertEquals("1234.56", Money.csvAmount(123456))
        assertEquals("0.05", Money.csvAmount(5))
        assertEquals("-2.50", Money.csvAmount(-250))
    }

    @Test
    fun `legacy fallback converts rubles half-up`() {
        assertEquals(12345L, Expense(amount = 123.45).amountK)
        assertEquals(10L, Expense(amount = 0.1).amountK)
        assertEquals(0L, Expense(amountKopecks = 0L).amountK) // явный ноль — не fallback
    }

    @Test
    fun `kopecks field wins over legacy`() {
        assertEquals(999L, Expense(amount = 123.45, amountKopecks = 999L).amountK)
        assertEquals(700L, RecurringPayment(amount = 1.0, amountKopecks = 700L).amountK)
        assertEquals(250L, PinnedExpense(amount = 2.5).amountK)
    }

    @Test
    fun `settings getters merge new and legacy`() {
        val legacy = FinanceSettings(
            tariffs = mapOf("cold" to 50.0),
            monthlyBudget = 30000.0,
            categoryLimits = mapOf("Кафе" to 5000.0),
            subcategoryLimits = mapOf("Кафе/Кофе" to 100.0),
        )
        assertEquals(5000L, legacy.tariffKopecks("cold"))
        assertEquals(3_000_000L, legacy.monthlyBudgetK)
        assertEquals(500000L, legacy.categoryLimitKopecks("Кафе"))
        assertEquals(10000L, legacy.subcategoryLimitKopecks("Кафе/Кофе"))
        assertNull(legacy.tariffKopecks("gas"))
        assertNull(legacy.categoryLimitKopecks("Прочее"))

        val migrated = legacy.copy(
            monthlyBudgetKopecks = 42L,
            tariffsKopecks = mapOf("cold" to 7L),
            categoryLimitsKopecks = mapOf("Кафе" to 8L),
        )
        assertEquals(42L, migrated.monthlyBudgetK)
        assertEquals(7L, migrated.tariffKopecks("cold"))
        assertEquals(8L, migrated.categoryLimitKopecks("Кафе"))
        // Подкатегория не мигрировала — fallback на легаси продолжает работать.
        assertEquals(10000L, migrated.subcategoryLimitKopecks("Кафе/Кофе"))
    }
}
