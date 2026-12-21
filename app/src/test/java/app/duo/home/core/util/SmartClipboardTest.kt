package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Умный буфер обмена: ссылки, категории, промокоды.
 * Фаза 7 — авто-парсер: промо-ссылки, скидка, срок, магазин.
 */
class SmartClipboardTest {

    private val today = LocalDate.of(2026, 12, 12)

    // ---- Ссылки (были до Фазы 7) ----------------------------------------------

    @Test
    fun `detects link with category`() {
        val insight = SmartClipboard.analyze("Смотри какой рецепт https://eda.ru/recepty/pasta-123 очень вкусно")
        assertTrue(insight is SmartClipboard.Insight.Link)
        insight as SmartClipboard.Insight.Link
        assertEquals("https://eda.ru/recepty/pasta-123", insight.url)
        assertEquals("eda.ru", insight.host)
        assertEquals("рецепт", insight.category)
    }

    @Test
    fun `www link gets https and shop category`() {
        val insight = SmartClipboard.analyze("www.ozon.ru/product/123") as SmartClipboard.Insight.Link
        assertEquals("https://www.ozon.ru/product/123", insight.url)
        assertEquals("покупка", insight.category)
    }

    // ---- Промокоды (были до Фазы 7) -------------------------------------------

    @Test
    fun `detects promo by keyword`() {
        val insight = SmartClipboard.analyze("Ваш промокод: SALE2025 действует до конца недели")
        assertEquals("SALE2025", (insight as SmartClipboard.Insight.Promo).code)
    }

    @Test
    fun `bare code with letters and digits is promo`() {
        assertEquals("WELCOME15", (SmartClipboard.analyze("WELCOME15") as SmartClipboard.Insight.Promo).code)
    }

    @Test
    fun `plain numbers, words and empty are ignored`() {
        assertNull(SmartClipboard.analyze("5243"))
        assertNull(SmartClipboard.analyze("Привет, как дела?"))
        assertNull(SmartClipboard.analyze(""))
        assertNull(SmartClipboard.analyze(null))
    }

    // ---- Фаза 7: промо-ссылки, скидка, срок, магазин ---------------------------

    @Test
    fun `promo url beats plain link and fills shop`() {
        val i = SmartClipboard.analyze("https://www.ozon.ru/promocode/SUMMER26/", today)
        assertTrue("ожидали Promo, получили $i", i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        assertEquals("SUMMER26", i.code)
        assertEquals("Ozon", i.shop)
    }

    @Test
    fun `promo query param with lowercase code`() {
        val i = SmartClipboard.analyze("https://www.wildberries.ru/goods?promo=newyear26", today)
        assertTrue("ожидали Promo, получили $i", i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        assertEquals("NEWYEAR26", i.code)
        assertEquals("Wildberries", i.shop)
    }

    @Test
    fun `numeric code param is not a promo`() {
        val i = SmartClipboard.analyze("https://site.ru/page?code=12345", today)
        assertTrue("числовой ?code= — не промокод: $i", i is SmartClipboard.Insight.Link)
    }

    @Test
    fun `keyword promo carries discount and expiry`() {
        val i = SmartClipboard.analyze("Промокод SALE26 действует до 31.12.2026, скидка 20%", today)
        assertTrue(i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        assertEquals("SALE26", i.code)
        assertEquals("−20 %", i.discount)
        val expected = LocalDate.of(2026, 12, 31).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, i.expiresAt)
    }

    @Test
    fun `expiry without year rolls forward to the future`() {
        val i = SmartClipboard.analyze("промокод: NY2027 до 31 декабря", LocalDate.of(2027, 1, 5))
        assertTrue(i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        val expected = LocalDate.of(2027, 12, 31).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, i.expiresAt)
    }

    @Test
    fun `past explicit date is ignored`() {
        val i = SmartClipboard.analyze("промокод: OLD2026 до 01.01.2026", today)
        assertTrue(i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        assertNull("истёкший срок не сохраняем", i.expiresAt)
    }

    @Test
    fun `ruble discount`() {
        val i = SmartClipboard.analyze("Промокод XTRA50 скидка 500 ₽", today)
        assertTrue(i is SmartClipboard.Insight.Promo)
        i as SmartClipboard.Insight.Promo
        assertEquals("500 ₽", i.discount)
    }

    @Test
    fun `grocery chains and yandex services are recognized as shops`() {
        assertEquals("Магнит", SmartClipboard.guessShop("magnit.ru"))
        assertEquals("Перекрёсток", SmartClipboard.guessShop("perekrestok.ru"))
        assertEquals("Пятёрочка", SmartClipboard.guessShop("5ka.ru"))
        assertEquals("Лента", SmartClipboard.guessShop("lenta.com"))
        assertEquals("новости, не магазин", "", SmartClipboard.guessShop("lenta.ru"))
        assertEquals("Метро", SmartClipboard.guessShop("metro-cc.ru"))
        assertEquals("Самокат", SmartClipboard.guessShop("samokat.ru"))
        assertEquals("Купер", SmartClipboard.guessShop("kuper.ru"))
        assertEquals("Ашан", SmartClipboard.guessShop("auchan.ru"))
        assertEquals("ВкусВилл", SmartClipboard.guessShop("vkusvill.ru"))
        assertEquals("Яндекс Маркет", SmartClipboard.guessShop("market.yandex.ru"))
        assertEquals("Яндекс Лавка", SmartClipboard.guessShop("lavka.yandex.ru"))
        assertEquals("Яндекс Го", SmartClipboard.guessShop("go.yandex.ru"))
        assertEquals("Яндекс Доставка", SmartClipboard.guessShop("delivery.yandex.ru"))
        assertEquals("Яндекс Еда", SmartClipboard.guessShop("eda.yandex.ru"))
    }

    @Test
    fun `plain numbers are not promos from urls and categories survive`() {
        assertNull(SmartClipboard.analyze("123456", today))
        val link = SmartClipboard.analyze("https://eda.ru/recipe/123", today)
        assertTrue(link is SmartClipboard.Insight.Link)
        link as SmartClipboard.Insight.Link
        assertEquals("рецепт", link.category)
    }
}
