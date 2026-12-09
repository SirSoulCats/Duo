package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartClipboardTest {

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
}
